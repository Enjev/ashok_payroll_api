package com.jeevantech.payroll.service.salary;

import com.jeevantech.payroll.entity.employee.EmpBankDetail;
import com.jeevantech.payroll.entity.employee.EmpBenefitDetail;
import com.jeevantech.payroll.entity.employee.EmpFamilyDetail;
import com.jeevantech.payroll.entity.employee.EmpKycDetail;
import com.jeevantech.payroll.entity.employee.EmpMaster;
import com.jeevantech.payroll.entity.salary.EmpPayslip;
import com.jeevantech.payroll.entity.salary.EmpPayslipLine;
import com.jeevantech.payroll.exception.ResourceNotFoundException;
import com.jeevantech.payroll.repository.employee.EmpMasterRepository;
import com.jeevantech.payroll.repository.master.MasterCompanyRepository;
import com.jeevantech.payroll.repository.salary.EmpPayslipRepository;
import com.jeevantech.payroll.service.report.ReportRenderer;
import com.jeevantech.payroll.service.report.RupeesInWords;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.thymeleaf.context.Context;
import org.thymeleaf.spring6.SpringTemplateEngine;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * <h1>Renders the statutory wage slip as a PDF</h1>
 *
 * <p>Produces the document the business supplied as reference: a Tamil Nadu <b>Wage Slip with
 * Form 25-B</b>, doubling as <b>Form No. VI (Rule 7(1))</b> and <b>Form No. 15 (Rules 87 &amp;
 * 88)</b>. Thymeleaf renders {@code templates/reports/payslip.html}, and the existing Gotenberg
 * sidecar converts it to PDF — the same pipeline the personal-file report already uses.</p>
 *
 * <h2>A payslip is a historical record, not a live view</h2>
 * <p>Every figure comes from the {@code emp_payslip} snapshot taken at publish, including the input
 * provenance (day buckets, statutory bases, the employer split). That is deliberate: the slip must
 * render identically years later even if the employee's salary structure, the benefit norms or the
 * attendance have since changed. Only genuinely static identity data — PAN, Aadhaar, bank account —
 * is read live, because those are not part of the pay calculation.</p>
 *
 * <h2>Grouping matches the reference, not the internal component list</h2>
 * <p>The reference slip prints four earnings rows — Bascic+DA, HRA, WA &amp; Incentive, Attendance
 * Incentive — rather than one row per configured component. {@link #buildEarnings} does that
 * grouping. The underlying per-component detail is still on the payslip lines and in the salary
 * breakdown screen; this is a presentation choice for a printed statutory form.</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PayslipReportService {

    private static final String TEMPLATE = "reports/payslip";
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd-MM-yyyy");
    private static final DateTimeFormatter MONTH_LABEL = DateTimeFormatter.ofPattern("MMMM-yyyy");

    private final EmpPayslipRepository payslipRepository;
    private final EmpMasterRepository empMasterRepository;
    private final com.jeevantech.payroll.repository.employee.EmpBenefitDetailRepository benefitDetailRepository;
    private final MasterCompanyRepository companyRepository;
    private final SpringTemplateEngine templateEngine;
    private final ReportRenderer reportRenderer;

    /**
     * Render one employee's wage slip for a pay month.
     *
     * @throws ResourceNotFoundException when no ACTIVE payslip exists. A payslip is only created at
     *         publish, so this is the honest answer for a month that has not been published — better
     *         than inventing a slip from a preview, which would look official but be unpayable.
     */
    @Transactional(readOnly = true)
    public byte[] renderPayslipPdf(String empNo, String payMonth) {
        EmpPayslip slip = payslipRepository.findActiveByPayMonth(payMonth).stream()
                .filter(s -> s.getEmployee() != null && empNo.equals(s.getEmployee().getEmpNo()))
                .findFirst()
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Payslip", "empNo/payMonth", empNo + "/" + payMonth));
        return renderPayslipPdf(slip);
    }

    /** Render a specific payslip by its id. */
    @Transactional(readOnly = true)
    public byte[] renderPayslipPdfById(Long payslipId) {
        EmpPayslip slip = payslipRepository.findById(payslipId)
                .orElseThrow(() -> new ResourceNotFoundException("Payslip", "id", payslipId));
        
        org.springframework.security.core.Authentication auth = org.springframework.security.core.context.SecurityContextHolder.getContext().getAuthentication();
        if (auth != null) {
            boolean hasGlobalView = auth.getAuthorities().stream().anyMatch(a -> a.getAuthority().equals("PAYSLIP:VIEW_ALL") || a.getAuthority().equals("PAYSLIP:EXPORT"));
            if (!hasGlobalView && !slip.getEmployee().getEmpNo().equals(auth.getName())) {
                throw new org.springframework.security.access.AccessDeniedException("Cannot view payslip of another employee");
            }
        }
        
        return renderPayslipPdf(slip);
    }

    private byte[] renderPayslipPdf(EmpPayslip slip) {
        PayslipReportData data = buildData(slip);
        Context ctx = new Context();
        ctx.setVariable("p", data);
        String html = templateEngine.process(TEMPLATE, ctx);
        // No external assets: the slip is pure text and hard rules, so nothing needs inlining.
        return reportRenderer.renderToPdf(html, List.of());
    }

    // ═════════════════════════════════════════════════════════════════════════
    //  Bulk printing: two slips on one A4 sheet, to be cut in half
    // ═════════════════════════════════════════════════════════════════════════

    private static final String SHEETS_TEMPLATE = "reports/payslip-sheets";

    /** One A4 sheet: the payslip ids for its top and bottom half (bottom is null on a group's odd last sheet). */
    public record SheetPlan(String groupLabel, int sheetNo, int sheetCount, Long topPayslipId, Long bottomPayslipId) {
    }

    /** One printed half-sheet: the slip and how far to shrink it so it fits the half. */
    @lombok.Getter
    @lombok.AllArgsConstructor
    public static class SheetHalf {
        private final PayslipReportData slip;
        private final String zoom;
    }

    @lombok.Getter
    @lombok.AllArgsConstructor
    public static class PayslipSheet {
        private final String caption;
        private final SheetHalf top;
        private final SheetHalf bottom;
    }

    /**
     * Render sheets of two slips each as one PDF. A group never shares a sheet with another, and
     * the caller keeps each sheet's slips in employee-number order.
     *
     * @throws ResourceNotFoundException when a payslip in the plan no longer exists
     */
    @Transactional(readOnly = true)
    public byte[] renderSheetsPdf(List<SheetPlan> sheets) {
        return reportRenderer.renderToPdf(renderSheetsHtml(sheets), List.of());
    }

    String renderSheetsHtml(List<SheetPlan> plans) {
        List<Long> ids = new ArrayList<>();
        for (SheetPlan s : plans) {
            ids.add(s.topPayslipId());
            if (s.bottomPayslipId() != null) ids.add(s.bottomPayslipId());
        }
        java.util.Map<Long, EmpPayslip> byId = new java.util.HashMap<>();
        payslipRepository.findAllById(ids).forEach(p -> byId.put(p.getId(), p));

        String company = companyName();
        List<PayslipSheet> sheets = new ArrayList<>();
        for (SheetPlan s : plans) {
            sheets.add(new PayslipSheet(
                    s.groupLabel() + "  ·  Sheet " + s.sheetNo() + " of " + s.sheetCount(),
                    half(byId, s.topPayslipId(), company),
                    s.bottomPayslipId() == null ? null : half(byId, s.bottomPayslipId(), company)));
        }
        Context ctx = new Context();
        ctx.setVariable("sheets", sheets);
        return templateEngine.process(SHEETS_TEMPLATE, ctx);
    }

    private SheetHalf half(java.util.Map<Long, EmpPayslip> byId, Long id, String company) {
        EmpPayslip slip = byId.get(id);
        if (slip == null) throw new ResourceNotFoundException("Payslip", "id", id);
        PayslipReportData data = buildData(slip, company);
        return new SheetHalf(data, zoomFor(Math.max(data.getEarnings().size(), data.getDeductions().size())));
    }

    /**
     * How much to shrink a slip so it stays inside its half of the sheet. A normal slip (up to five
     * earning or deduction lines) fits at 0.94; a longer one, for example with several loan or
     * allowance lines, shrinks further rather than running into the other slip.
     */
    static String zoomFor(int lines) {
        if (lines <= 5) return "0.94";
        if (lines <= 8) return "0.86";
        if (lines <= 11) return "0.76";
        if (lines <= 14) return "0.66";
        return "0.58";
    }

    /** A suggested download filename, e.g. {@code Wage-Slip_10063_2026-08.pdf}. */
    public String filenameFor(String empNo, String payMonth) {
        return "Wage-Slip_" + empNo + "_" + payMonth + ".pdf";
    }

    // ═════════════════════════════════════════════════════════════════════════
    //  Data assembly
    // ═════════════════════════════════════════════════════════════════════════

    PayslipReportData buildData(EmpPayslip slip) {
        return buildData(slip, companyName());
    }

    private String companyName() {
        return companyRepository.findAll().stream()
                .findFirst()
                .map(c -> c.getCompanyName())
                .orElse("");
    }

    PayslipReportData buildData(EmpPayslip slip, String companyName) {
        EmpMaster emp = slip.getEmployee();
        // Re-read with the graph so the identity lookups below do not each cost a lazy load.
        EmpMaster full = empMasterRepository.findByEmpNoWithJobDetail(emp.getEmpNo()).orElse(emp);
        EmpBenefitDetail benefitRow = benefitDetailRepository.findByEmployee_EmpNo(emp.getEmpNo()).orElse(null);

        List<PayslipReportData.Line> earnings   = buildEarnings(slip);
        List<PayslipReportData.Line> deductions = buildDeductions(slip);

        BigDecimal totalEarnings = slip.getGrossEarnings() == null ? BigDecimal.ZERO : slip.getGrossEarnings();
        BigDecimal totalDeduct   = slip.getTotalDeductions() == null ? BigDecimal.ZERO : slip.getTotalDeductions();
        BigDecimal netPay        = slip.getNetPay() == null ? BigDecimal.ZERO : slip.getNetPay();

        return PayslipReportData.builder()
                .companyName(companyName)
                .employeeCode(full.getEmpNo())
                .payMonthLabel(monthLabel(slip.getPayMonth()))

                .employeeName(nameOf(full))
                .employeeNo(full.getEmpNo())
                .fatherOrHusbandName(fatherOrHusbandName(full))
                .designation(full.getJobDetail() != null && full.getJobDetail().getDesignation() != null
                        ? full.getJobDetail().getDesignation().getLookupValue() : "")
                .dateOfJoining(full.getJobDetail() != null && full.getJobDetail().getDateOfJoining() != null
                        ? full.getJobDetail().getDateOfJoining().format(DATE) : "")
                .dateOfBirth(full.getDob() != null ? full.getDob().format(DATE) : "")

                .pan(kyc(full, "PAN"))
                .aadharNo(kyc(full, "AADHAR"))
                .uanNo(benefit(benefitRow, EmpBenefitDetail::getUanNo))
                .pfNo(benefit(benefitRow, EmpBenefitDetail::getPfNo))
                .esiNo(benefit(benefitRow, EmpBenefitDetail::getEsiNo))
                .bankAccountNo(salaryAccountNo(full))

                // "Present Days" is the days the employee actually attended: no paid leave, no holidays,
                // no week-offs (those are paid but not "present"; holidays have their own boxes, N.H. Days
                // and HW, next to it). The figure is the one payroll worked out inside the employee's
                // own period, so a mid-month joiner's days before joining are never part of it.
                // Slips published before the worked-days snapshot existed have none, and keep showing
                // the paid figure they always showed.
                .presentDays(num(slip.getWorkedDays() != null ? slip.getWorkedDays()
                        : slip.getPaidWeight() != null ? slip.getPaidWeight() : slip.getPaidDays()))
                .holidayWorkedDays(num(slip.getHolidayWorkedDays()))
                .nationalHolidayDays(num(slip.getHolidayDays()))
                // Earned Leave comes from the EL ledger snapshot taken at publish, not the leave-balance
                // module. Until the employee reaches 240 worked days there is no EL to show: "Nil".
                .elAvailed(Boolean.TRUE.equals(slip.getElEligible()) ? num(slip.getElEncashedDays()) : "Nil")
                .elBalance(Boolean.TRUE.equals(slip.getElEligible()) ? num(slip.getElBalanceDays()) : "Nil")

                .earnings(earnings)
                .deductions(deductions)
                .totalScale(scaleTotal(slip))
                .totalEarnings(money0(totalEarnings))
                .totalDeductions(money0(totalDeduct))

                .netPayInWords(rupeesInWordsForSlip(netPay))
                .netPay(money0(netPay))
                // The slip prints a PROVISIONAL banner when this is true. A payslip published from
                // draft attendance must not look identical to a payable one.
                .draftAttendance(slip.getComputationNotes() != null
                        && slip.getComputationNotes().contains("DRAFT"))
                .build();
    }

    /**
     * Earnings grouped as the reference slip prints them.
     *
     * <p>The "Scale" column is the per-day contracted rate. It is derived from the earned amount and
     * the paid days rather than stored, because the payslip snapshot keeps earned values — and for a
     * daily worker earned/paid-days IS the rate.</p>
     */
    List<PayslipReportData.Line> buildEarnings(EmpPayslip slip) {
        BigDecimal paidDays = scaleDivisor(slip);
        List<PayslipReportData.Line> out = new ArrayList<>();

        for (EmpPayslipLine l : slip.getLines()) {
            if (("EARNING".equalsIgnoreCase(l.getLineType()) || "ALLOWANCE".equalsIgnoreCase(l.getLineType())) && nz(l.getAmount()).signum() > 0) {
                String name = l.getVariableName() == null ? "Earning" : l.getVariableName().trim();
                // Scale is the per-day rate of a salary component only; incentives and the
                // attendance reward have no contracted rate, so they print blank.
                String scale = isSalaryComponent(name) ? scale(l.getAmount(), paidDays) : "";
                out.add(line(name, scale, l.getAmount()));
            }
        }
        return out;
    }

    List<PayslipReportData.Line> buildDeductions(EmpPayslip slip) {
        List<PayslipReportData.Line> out = new ArrayList<>();

        // Statutory lines first, then everything else by name, so the same slip always reads the
        // same way regardless of the order lines happen to be stored in.
        if (nz(slip.getEsiEmployee()).signum() != 0) out.add(line("ESI", "", slip.getEsiEmployee()));
        if (nz(slip.getPfEmployee()).signum() != 0)  out.add(line("PF",  "", slip.getPfEmployee()));

        for (EmpPayslipLine l : slip.getLines()) {
            boolean isDeduction = "DEDUCTION".equalsIgnoreCase(l.getLineType());
            if (!isDeduction) continue;
            String n = l.getVariableName() == null ? "" : l.getVariableName().trim();
            if ("PF".equalsIgnoreCase(n) || "ESI".equalsIgnoreCase(n)) continue;  // already printed
            if (nz(l.getAmount()).signum() == 0) continue;
            out.add(line(n, "", l.getAmount()));
        }
        return out;
    }

    // ── small helpers ────────────────────────────────────────────────────────

    private PayslipReportData.Line line(String particulars, String scale, BigDecimal amount) {
        return PayslipReportData.Line.builder()
                .particulars(particulars)
                .scale(scale)
                .amount(money1(nz(amount)))
                .build();
    }

    /** Per-day rate implied by an earned amount, blank when there are no paid days. */
    String scale(BigDecimal earned, BigDecimal paidDays) {
        if (paidDays == null || paidDays.signum() <= 0 || nz(earned).signum() <= 0) return "";
        return earned.divide(paidDays, 2, RoundingMode.HALF_UP).toPlainString();
    }

    /**
     * What an earned amount is divided by to get its Scale. A DAILY worker's scale is the per-day
     * rate (earned / paid days). A MONTHLY employee's scale is the full monthly amount, so the
     * earned figure is un-prorated: earned / (paid / denominator).
     */
    BigDecimal scaleDivisor(EmpPayslip slip) {
        BigDecimal paid = slip.getPaidWeight() != null ? slip.getPaidWeight() : slip.getPaidDays();
        if ("MONTHLY".equalsIgnoreCase(slip.getSalaryType()) && paid != null && paid.signum() > 0
                && slip.getDenominatorDays() != null && slip.getDenominatorDays() > 0) {
            return paid.divide(BigDecimal.valueOf(slip.getDenominatorDays()), 10, RoundingMode.HALF_UP);
        }
        return paid;
    }

    /** Sum of the scale of the salary components only (incentives carry no scale). */
    String scaleTotal(EmpPayslip slip) {
        BigDecimal paidDays = scaleDivisor(slip);
        BigDecimal total = BigDecimal.ZERO;
        boolean any = false;
        for (EmpPayslipLine l : slip.getLines()) {
            boolean earning = "EARNING".equalsIgnoreCase(l.getLineType()) || "ALLOWANCE".equalsIgnoreCase(l.getLineType());
            if (!earning || nz(l.getAmount()).signum() <= 0 || !isSalaryComponent(l.getVariableName())) continue;
            String sc = scale(l.getAmount(), paidDays);
            if (sc.isEmpty()) continue;
            total = total.add(new BigDecimal(sc));
            any = true;
        }
        return any ? total.toPlainString() : "";
    }

    /** Salary components, by normalised name — the only earnings that have a per-day scale. */
    private static final java.util.Set<String> SALARY_COMPONENTS = java.util.Set.of(
            "basic", "basicpay", "da", "dearnessallowance", "hra", "houserentallowance",
            "wa", "washingallowance", "washallowance",
            "si", "specialinc", "specialincentive", "specialincentives");

    private static boolean isSalaryComponent(String name) {
        return name != null && SALARY_COMPONENTS.contains(
                name.toLowerCase(java.util.Locale.ENGLISH).replaceAll("[^a-z]", ""));
    }

    private BigDecimal earningsTotal(EmpPayslip slip, String... names) {
        BigDecimal total = BigDecimal.ZERO;
        for (EmpPayslipLine l : slip.getLines()) {
            if (!"EARNING".equals(l.getLineType())) continue;
            for (String n : names) {
                if (n.equalsIgnoreCase(l.getVariableName())) {
                    total = total.add(nz(l.getAmount()));
                    break;
                }
            }
        }
        return total;
    }

    /** Ad-hoc allowance lines — the monthly incentive. */
    private BigDecimal allowanceTotal(EmpPayslip slip) {
        return slip.getLines().stream()
                .filter(l -> "ALLOWANCE".equalsIgnoreCase(l.getLineType()))
                .map(l -> nz(l.getAmount()))
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private String nameOf(EmpMaster e) {
        if (e.getEmpName() != null && !e.getEmpName().isBlank()) return e.getEmpName();
        return ((e.getFirstName() == null ? "" : e.getFirstName()) + " "
                + (e.getLastName() == null ? "" : e.getLastName())).trim();
    }

    /**
     * Father's or husband's name, as the statutory form requires.
     * Prefers a FATHER family record, then HUSBAND, then any recorded relation.
     */
    private String fatherOrHusbandName(EmpMaster e) {
        if (e.getFamilyDetails() == null) return "";
        return preferredRelation(e, "FATHER")
                .or(() -> preferredRelation(e, "HUSBAND"))
                .orElse("");
    }

    private Optional<String> preferredRelation(EmpMaster e, String relation) {
        return e.getFamilyDetails().stream()
                .filter(f -> f.getRelationType() != null
                        && f.getRelationType().getLookupValue() != null
                        && f.getRelationType().getLookupValue().trim().equalsIgnoreCase(relation))
                .map(EmpFamilyDetail::getRelationName)
                .filter(n -> n != null && !n.isBlank())
                .findFirst();
    }

    /** A KYC number by its type label, e.g. PAN or AADHAR. */
    private String kyc(EmpMaster e, String type) {
        if (e.getKycDetails() == null) return "";
        return e.getKycDetails().stream()
                .filter(k -> k.getKycType() != null && k.getKycType().getLookupValue() != null
                        && k.getKycType().getLookupValue().trim().toUpperCase().contains(type))
                .map(EmpKycDetail::getKycNo)
                .filter(n -> n != null && !n.isBlank())
                .findFirst()
                .orElse("");
    }

    private String benefit(EmpBenefitDetail b, java.util.function.Function<EmpBenefitDetail, String> get) {
        if (b == null) return "";
        String v = get.apply(b);
        return v == null ? "" : v;
    }

    /** The salary account, falling back to any recorded account. */
    private String salaryAccountNo(EmpMaster e) {
        if (e.getBankDetails() == null || e.getBankDetails().isEmpty()) return "";
        return e.getBankDetails().stream()
                .map(EmpBankDetail::getAcNo)
                .filter(a -> a != null && !a.isBlank())
                .findFirst()
                .orElse("");
    }

    private String monthLabel(String payMonth) {
        try {
            return YearMonth.parse(payMonth).format(MONTH_LABEL);
        } catch (Exception ex) {
            return payMonth == null ? "" : payMonth;
        }
    }

    /**
     * Net pay in words, in the order the reference slip prints it: "Rupees ... Only".
     *
     * <p>{@code RupeesInWords} produces "Seven Thousand Six Hundred and Eleven Rupees Only" — correct
     * English, but the statutory slip leads with "Rupees". Reordered here rather than in the shared
     * utility, which the personal-file pack also uses and whose wording should not change.</p>
     */
    private String rupeesInWordsForSlip(BigDecimal netPay) {
        String words = RupeesInWords.forAmount(netPay, "en");
        if (words == null || words.isBlank()) return "";
        // Strip the trailing "Rupees Only" and re-lead with "Rupees".
        String core = words
                .replaceAll("(?i)\\s*Rupees\\s+Only\\s*$", "")
                .replaceAll("(?i)\\s*Only\\s*$", "")
                .trim();
        return "Rupees " + core + " Only";
    }

    /** Whole rupees — statutory figures and the net are always whole. */
    private String money0(BigDecimal v) {
        return nz(v).setScale(0, RoundingMode.HALF_UP).toPlainString();
    }

    /** One decimal, matching how the reference prints earnings (e.g. 11830.0). */
    private String money1(BigDecimal v) {
        return nz(v).setScale(1, RoundingMode.HALF_UP).toPlainString();
    }

    private String num(BigDecimal v) {
        if (v == null) return "0";
        return v.stripTrailingZeros().toPlainString();
    }

    private static BigDecimal nz(BigDecimal v) { return v == null ? BigDecimal.ZERO : v; }
}
