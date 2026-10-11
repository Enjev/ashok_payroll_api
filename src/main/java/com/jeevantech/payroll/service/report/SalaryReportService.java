package com.jeevantech.payroll.service.report;

import com.jeevantech.payroll.dto.response.report.SalaryReportResponse;
import com.jeevantech.payroll.exception.ValidationException;
import com.jeevantech.payroll.repository.master.MasterCompanyRepository;
import com.jeevantech.payroll.entity.salary.EmpSalaryAssignment;
import com.jeevantech.payroll.repository.salary.EmpPayslipRepository;
import com.jeevantech.payroll.repository.salary.EmpSalaryAssignmentRepository;
import com.jeevantech.payroll.repository.salary.PayrollRunEntryRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * <h1>Per-employee salary report for a month</h1>
 *
 * <p>One row per employee, with the five salary components (Basic, DA, HRA, Special Inc, WA) in their
 * own columns, everything else earned folded into Other Inc, and every deduction other than PF and ESI
 * folded into Dedn. It performs no salary arithmetic: each figure is read from the payslip (or payroll
 * run entry) the salary engine already produced, so the report cannot disagree with the payslip.</p>
 *
 * <h2>Where the rows come from</h2>
 * <ol>
 *   <li>Published payslips for the month.</li>
 *   <li>Employees with NO payslip that month who are in an unpublished payroll run (draft, computed,
 *       approved or publishing). Those rows are flagged {@code draft} and the response's
 *       {@code hasDraft} tells every renderer to present the report as a sample.</li>
 * </ol>
 *
 * <p>Lines are matched to columns by NAME, because payslip lines do not carry the variable id.</p>
 */
@Service
@RequiredArgsConstructor
public class SalaryReportService {

    private final EmpPayslipRepository payslipRepository;
    private final PayrollRunEntryRepository entryRepository;
    private final MasterCompanyRepository companyRepository;
    private final EmpSalaryAssignmentRepository assignmentRepository;

    private static final DateTimeFormatter MONTH_LABEL =
            DateTimeFormatter.ofPattern("MMMM-yyyy", Locale.ENGLISH);

    private enum Slot { BASIC, DA, HRA, SI, WA }

    /** Normalised (letters only, lower-case) variable names for each salary column. */
    private static final Map<String, Slot> SLOT_BY_NAME = Map.ofEntries(
            Map.entry("basic", Slot.BASIC), Map.entry("basicpay", Slot.BASIC),
            Map.entry("da", Slot.DA), Map.entry("dearnessallowance", Slot.DA),
            Map.entry("hra", Slot.HRA), Map.entry("houserentallowance", Slot.HRA),
            Map.entry("si", Slot.SI), Map.entry("specialinc", Slot.SI),
            Map.entry("specialincentive", Slot.SI), Map.entry("specialincentives", Slot.SI),
            Map.entry("wa", Slot.WA), Map.entry("washingallowance", Slot.WA),
            Map.entry("washallowance", Slot.WA));

    /** Deduction lines shown in their own PF / ESI columns, so excluded from Dedn. */
    private static final Set<String> STATUTORY_DEDUCTIONS = Set.of(
            "pf", "epf", "providentfund", "esi", "employeestateinsurance");

    @Transactional(readOnly = true)
    public SalaryReportResponse build(String payMonth, Integer branchId, Integer divisionId,
                                      Integer departmentId, Integer designationId,
                                      Integer salaryCategoryId, String searchTerm) {
        YearMonth ym = parseMonth(payMonth);
        String search = (searchTerm == null || searchTerm.isBlank())
                ? "" : "%" + searchTerm.trim().toLowerCase(Locale.ENGLISH) + "%";

        List<Object[]> headers = payslipRepository.salaryReportHeaders(payMonth, branchId, divisionId,
                departmentId, designationId, salaryCategoryId, search);
        List<Object[]> lines = payslipRepository.salaryReportLines(payMonth, branchId, divisionId,
                departmentId, designationId, salaryCategoryId, search);

        List<SalaryReportResponse.Row> rows = new ArrayList<>(toRows(headers, lines, false));
        Set<String> published = new HashSet<>();
        rows.forEach(r -> published.add(r.getEmpNo()));

        List<Object[]> draftHeaders = entryRepository.salaryReportDraftHeaders(payMonth, branchId,
                divisionId, departmentId, designationId, salaryCategoryId, search);
        if (!draftHeaders.isEmpty()) {
            List<Object[]> draftLines = entryRepository.salaryReportDraftLines(payMonth, branchId,
                    divisionId, departmentId, designationId, salaryCategoryId, search);
            for (SalaryReportResponse.Row r : toRows(draftHeaders, draftLines, true)) {
                if (!published.contains(r.getEmpNo())) rows.add(r);
            }
        }

        rows.sort((a, b) -> a.getEmpNo().compareToIgnoreCase(b.getEmpNo()));
        attachWages(rows, ym);

        String companyName = companyRepository.findAll().stream()
                .findFirst().map(c -> c.getCompanyName()).orElse("");

        return SalaryReportResponse.builder()
                .payMonth(payMonth)
                .payMonthLabel(ym.format(MONTH_LABEL))
                .companyName(companyName)
                .hasDraft(rows.stream().anyMatch(SalaryReportResponse.Row::isDraft))
                .rows(rows)
                .total(total(rows))
                .build();
    }

    /**
     * Fills each row's contracted wage from the ACTIVE salary assignment in force for the month
     * (the latest one when an increment starts mid-month): the sum of its earning components, which is
     * a per-day rate for workers and a monthly figure for staff. One query for all employees.
     */
    private void attachWages(List<SalaryReportResponse.Row> rows, YearMonth ym) {
        if (rows.isEmpty()) return;
        List<String> empNos = rows.stream().map(SalaryReportResponse.Row::getEmpNo).distinct().toList();
        Map<String, EmpSalaryAssignment> latest = new HashMap<>();
        // Oldest first, so the last one put for an employee is the assignment in force at month end.
        for (EmpSalaryAssignment a : assignmentRepository.findActiveOverlappingPeriod(
                empNos, "ACTIVE", ym.atDay(1), ym.atEndOfMonth())) {
            latest.put(a.getEmployee().getEmpNo(), a);
        }
        for (SalaryReportResponse.Row r : rows) {
            EmpSalaryAssignment a = latest.get(r.getEmpNo());
            if (a == null || a.getVariables() == null) continue;
            BigDecimal wage = BigDecimal.ZERO;
            for (var v : a.getVariables()) {
                boolean deduction = v.getVariable() != null && Integer.valueOf(2).equals(v.getVariable().getType());
                if (!deduction && v.getCalculatedAmount() != null) wage = wage.add(v.getCalculatedAmount());
            }
            String categoryName = a.getSalaryCategory() != null ? a.getSalaryCategory().getCategoryName() : r.getCategory();
            boolean worker = categoryName != null && categoryName.toLowerCase(Locale.ENGLISH).contains("worker");
            r.setWages(wage);
            r.setWageBasis(worker ? "day" : "month");
        }
    }

    /** Stitches header rows and component lines (both keyed by the header's first column). */
    private List<SalaryReportResponse.Row> toRows(List<Object[]> headers, List<Object[]> lines,
                                                  boolean draft) {
        Map<Long, EnumAmounts> byId = new HashMap<>();
        for (Object[] l : lines) {
            Long id = ((Number) l[0]).longValue();
            byId.computeIfAbsent(id, k -> new EnumAmounts()).add(str(l[1]), str(l[2]), dec(l[3]));
        }

        List<SalaryReportResponse.Row> out = new ArrayList<>();
        for (Object[] h : headers) {
            EnumAmounts a = byId.getOrDefault(((Number) h[0]).longValue(), new EnumAmounts());
            out.add(SalaryReportResponse.Row.builder()
                    .empNo(str(h[1]))
                    .empName(str(h[2]))
                    .category(str(h[3]))
                    .days(dec(h[4]))
                    .holidayWorked(dec(h[5]))
                    .lop(dec(h[6]))
                    .holiday(dec(h[11]))
                    .basic(a.slot(Slot.BASIC))
                    .da(a.slot(Slot.DA))
                    .hra(a.slot(Slot.HRA))
                    .specialInc(a.slot(Slot.SI))
                    .wa(a.slot(Slot.WA))
                    .grossPay(dec(h[7]))
                    .otherInc(a.otherInc)
                    .dedn(a.dedn)
                    .pf(dec(h[8]))
                    .esi(dec(h[9]))
                    .netPay(dec(h[10]))
                    .draft(draft)
                    .build());
        }
        return out;
    }

    /** Running buckets for one payslip's lines. */
    private static final class EnumAmounts {
        private final Map<Slot, BigDecimal> slots = new HashMap<>();
        private BigDecimal otherInc = BigDecimal.ZERO;
        private BigDecimal dedn = BigDecimal.ZERO;

        void add(String lineType, String name, BigDecimal amount) {
            String key = normalise(name);
            boolean earning = "EARNING".equalsIgnoreCase(lineType) || "ALLOWANCE".equalsIgnoreCase(lineType)
                    || "INCENTIVE".equalsIgnoreCase(lineType);
            if (earning) {
                Slot slot = SLOT_BY_NAME.get(key);
                if (slot != null) slots.merge(slot, amount, BigDecimal::add);
                else otherInc = otherInc.add(amount);
            } else if (!STATUTORY_DEDUCTIONS.contains(key)) {
                dedn = dedn.add(amount);
            }
        }

        BigDecimal slot(Slot s) { return slots.getOrDefault(s, BigDecimal.ZERO); }
    }

    private SalaryReportResponse.Row total(List<SalaryReportResponse.Row> rows) {
        SalaryReportResponse.Row t = SalaryReportResponse.Row.builder()
                .empName("Total")
                .days(BigDecimal.ZERO).holidayWorked(BigDecimal.ZERO).lop(BigDecimal.ZERO)
                .holiday(BigDecimal.ZERO)
                .basic(BigDecimal.ZERO).da(BigDecimal.ZERO).hra(BigDecimal.ZERO)
                .specialInc(BigDecimal.ZERO).wa(BigDecimal.ZERO).grossPay(BigDecimal.ZERO)
                .otherInc(BigDecimal.ZERO).dedn(BigDecimal.ZERO).pf(BigDecimal.ZERO)
                .esi(BigDecimal.ZERO).netPay(BigDecimal.ZERO)
                .build();
        for (SalaryReportResponse.Row r : rows) {
            t.setDays(t.getDays().add(r.getDays()));
            t.setHolidayWorked(t.getHolidayWorked().add(r.getHolidayWorked()));
            t.setLop(t.getLop().add(r.getLop()));
            t.setHoliday(t.getHoliday().add(r.getHoliday()));
            t.setBasic(t.getBasic().add(r.getBasic()));
            t.setDa(t.getDa().add(r.getDa()));
            t.setHra(t.getHra().add(r.getHra()));
            t.setSpecialInc(t.getSpecialInc().add(r.getSpecialInc()));
            t.setWa(t.getWa().add(r.getWa()));
            t.setGrossPay(t.getGrossPay().add(r.getGrossPay()));
            t.setOtherInc(t.getOtherInc().add(r.getOtherInc()));
            t.setDedn(t.getDedn().add(r.getDedn()));
            t.setPf(t.getPf().add(r.getPf()));
            t.setEsi(t.getEsi().add(r.getEsi()));
            t.setNetPay(t.getNetPay().add(r.getNetPay()));
        }
        return t;
    }

    private YearMonth parseMonth(String payMonth) {
        try {
            return YearMonth.parse(payMonth);
        } catch (Exception e) {
            throw new ValidationException("payMonth must be in yyyy-MM format, e.g. 2026-08");
        }
    }

    private static String normalise(String s) {
        return s == null ? "" : s.toLowerCase(Locale.ENGLISH).replaceAll("[^a-z]", "");
    }

    private static String str(Object o) { return o == null ? "" : String.valueOf(o); }

    private static BigDecimal dec(Object o) {
        return o == null ? BigDecimal.ZERO
                         : (o instanceof BigDecimal b ? b : new BigDecimal(o.toString()));
    }
}
