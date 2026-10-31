package com.jeevantech.payroll.service.salary;

import com.jeevantech.payroll.dto.response.salary.SalaryAbstractResponse;
import com.jeevantech.payroll.exception.ValidationException;
import com.jeevantech.payroll.repository.master.MasterCompanyRepository;
import com.jeevantech.payroll.repository.salary.EmpPayslipRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * <h1>Builds the salary abstract: the month's wage bill, grouped</h1>
 *
 * <p>Reads PUBLISHED payslip snapshots and aggregates them. It performs no salary arithmetic beyond
 * adding the numbers the salary engine already computed and the payroll run already froze, so the
 * abstract cannot disagree with the payslips.</p>
 *
 * <h2>How it works</h2>
 *
 * <ol>
 *   <li>One aggregate query for the payslip-header columns (counts, net, statutory) grouped by the
 *       requested dimension (division, designation or salary category).</li>
 *   <li>One aggregate query for the component lines, grouped by variable name as well.</li>
 *   <li>Each line is bucketed into one of the abstract's FIXED columns by name; anything unrecognised
 *       falls into Other Incentive (earnings) or Other Dedn (deductions), so no paid amount is ever
 *       dropped from the report.</li>
 * </ol>
 *
 * <p>Both queries run GROUP BY in the database, so the cost is flat in the number of groups, not
 * employees.</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SalaryAbstractService {

    private final EmpPayslipRepository payslipRepository;
    private final MasterCompanyRepository companyRepository;

    /** Grouping dimensions. A closed set; the value never reaches JPQL as text. */
    public enum GroupBy { DIVISION, DESIGNATION, CATEGORY }

    private enum Bucket {
        BASIC, DA, HRA, WA, SI, ATTENDANCE_INCENTIVE, OTHER_INCENTIVE,
        MESS, BUS, ADVANCE, OTHER_DEDN
    }

    /** Earning lines that are salary components or the attendance incentive, by normalised name. */
    private static final Map<String, Bucket> EARNING_BUCKETS = Map.ofEntries(
            Map.entry("basic", Bucket.BASIC), Map.entry("basicpay", Bucket.BASIC),
            Map.entry("da", Bucket.DA), Map.entry("dearnessallowance", Bucket.DA),
            Map.entry("hra", Bucket.HRA), Map.entry("houserentallowance", Bucket.HRA),
            Map.entry("wa", Bucket.WA), Map.entry("washingallowance", Bucket.WA),
            Map.entry("washallowance", Bucket.WA),
            Map.entry("si", Bucket.SI), Map.entry("specialinc", Bucket.SI),
            Map.entry("specialincentive", Bucket.SI), Map.entry("specialincentives", Bucket.SI),
            Map.entry("attendanceincentive", Bucket.ATTENDANCE_INCENTIVE));

    /**
     * Deduction lines with their own column. "Food" and "Travel" are the engine's automatic mess and
     * bus deductions; it already treats them as the same concept (a manual Mess/Bus row suppresses the
     * automatic one), so they share the column.
     */
    private static final Map<String, Bucket> DEDUCTION_BUCKETS = Map.ofEntries(
            Map.entry("mess", Bucket.MESS), Map.entry("messfee", Bucket.MESS),
            Map.entry("food", Bucket.MESS), Map.entry("fooddeduction", Bucket.MESS),
            Map.entry("bus", Bucket.BUS), Map.entry("busfee", Bucket.BUS),
            Map.entry("travel", Bucket.BUS), Map.entry("traveldeduction", Bucket.BUS),
            Map.entry("advance", Bucket.ADVANCE));

    /** PF and ESI deductions have their own columns, from the payslip header. */
    private static final Set<String> STATUTORY_DEDUCTIONS = Set.of(
            "pf", "epf", "providentfund", "esi", "employeestateinsurance");

    private static final DateTimeFormatter MONTH_LABEL =
            DateTimeFormatter.ofPattern("MMMM-yyyy", Locale.ENGLISH);

    /** Per-employee tolerance for component-vs-gross drift: 5 paise. */
    private static final BigDecimal PAISE_PER_EMPLOYEE = new BigDecimal("0.05");

    @Transactional(readOnly = true)
    public SalaryAbstractResponse build(String payMonth, GroupBy groupBy) {
        return build(payMonth, groupBy, null, null, null, null);
    }

    /**
     * Same report restricted to one branch / division / designation / salary category. Every
     * filter is optional (null = no restriction) and is applied inside the aggregate queries.
     */
    @Transactional(readOnly = true)
    public SalaryAbstractResponse build(String payMonth, GroupBy groupBy, Integer branchId,
                                        Integer divisionId, Integer designationId,
                                        Integer salaryCategoryId) {
        YearMonth ym = parseMonth(payMonth);
        GroupBy dim = groupBy == null ? GroupBy.DIVISION : groupBy;

        List<Object[]> headers = switch (dim) {
            case DIVISION    -> payslipRepository.abstractHeaderByDivision(payMonth, branchId, divisionId, designationId, salaryCategoryId);
            case DESIGNATION -> payslipRepository.abstractHeaderByDesignation(payMonth, branchId, divisionId, designationId, salaryCategoryId);
            case CATEGORY    -> payslipRepository.abstractHeaderByCategory(payMonth, branchId, divisionId, designationId, salaryCategoryId);
        };
        List<Object[]> lines = switch (dim) {
            case DIVISION    -> payslipRepository.abstractLinesByDivision(payMonth, branchId, divisionId, designationId, salaryCategoryId);
            case DESIGNATION -> payslipRepository.abstractLinesByDesignation(payMonth, branchId, divisionId, designationId, salaryCategoryId);
            case CATEGORY    -> payslipRepository.abstractLinesByCategory(payMonth, branchId, divisionId, designationId, salaryCategoryId);
        };

        // group -> bucket -> amount
        Map<String, Map<Bucket, BigDecimal>> byGroup = new TreeMap<>();
        for (Object[] r : lines) {
            String group    = str(r[0]);
            String lineType = str(r[1]);
            String key      = normalise(str(r[2]));
            BigDecimal amt  = dec(r[3]);
            boolean earning = "EARNING".equalsIgnoreCase(lineType)
                    || "ALLOWANCE".equalsIgnoreCase(lineType)
                    || "INCENTIVE".equalsIgnoreCase(lineType);

            Bucket bucket;
            if (earning) {
                bucket = EARNING_BUCKETS.getOrDefault(key, Bucket.OTHER_INCENTIVE);
            } else if (STATUTORY_DEDUCTIONS.contains(key)) {
                continue;
            } else {
                bucket = DEDUCTION_BUCKETS.getOrDefault(key, Bucket.OTHER_DEDN);
            }
            byGroup.computeIfAbsent(group, k -> new HashMap<>()).merge(bucket, amt, BigDecimal::add);
        }

        List<SalaryAbstractResponse.Row> rows = new ArrayList<>();
        for (Object[] h : headers) {
            String group = str(h[0]);
            Map<Bucket, BigDecimal> b = byGroup.getOrDefault(group, Map.of());

            BigDecimal pfEmployer = employerPf(dec(h[11]), dec(h[12]), dec(h[7]), dec(h[9]), dec(h[10]));

            SalaryAbstractResponse.Row row = SalaryAbstractResponse.Row.builder()
                    .groupName(group)
                    .employeeCount(((Number) h[1]).longValue())
                    .payslipGross(dec(h[2]))
                    .netPaid(dec(h[4]))
                    .pfEmployee(dec(h[5]))
                    .esiEmployee(dec(h[6]))
                    .esiEmployer(dec(h[8]))
                    .pfEmployer(pfEmployer)
                    .basic(get(b, Bucket.BASIC))
                    .da(get(b, Bucket.DA))
                    .hra(get(b, Bucket.HRA))
                    .wa(get(b, Bucket.WA))
                    .si(get(b, Bucket.SI))
                    .attendanceIncentive(get(b, Bucket.ATTENDANCE_INCENTIVE))
                    .otherIncentive(get(b, Bucket.OTHER_INCENTIVE))
                    .mess(get(b, Bucket.MESS))
                    .bus(get(b, Bucket.BUS))
                    .advance(get(b, Bucket.ADVANCE))
                    .otherDedn(get(b, Bucket.OTHER_DEDN))
                    .build();
            finish(row);
            rows.add(row);
        }

        SalaryAbstractResponse.Row total = grandTotal(rows);

        boolean mismatch = rows.stream().anyMatch(this::exceedsRoundingDrift);
        if (mismatch) {
            log.warn("Salary abstract {} / {}: payslip gross differs from the sum of payslip lines "
                     + "by more than rounding explains, in at least one group. Reporting both.",
                    payMonth, dim);
        }

        String companyName = companyRepository.findAll().stream()
                .findFirst().map(c -> c.getCompanyName()).orElse("");

        return SalaryAbstractResponse.builder()
                .payMonth(payMonth)
                .payMonthLabel(ym.format(MONTH_LABEL))
                .groupBy(dim.name())
                .companyName(companyName)
                .rows(rows)
                .grandTotal(total)
                .hasLineTotalMismatch(mismatch)
                .build();
    }

    /**
     * The employer's PF share the abstract shows: the bare 12% (EPF + EPS).
     *
     * <p>{@code emp_payslip.pf_employer} is NOT that figure. It stores the engine's employer COST,
     * which is 12% + EDLI + admin (about 13%). EPF and EPS are persisted separately and add up to
     * exactly the 12%. Payslips written before those columns existed have both at zero; for those the
     * 12% is recovered as {@code pf_employer - edli - admin}.</p>
     */
    private BigDecimal employerPf(BigDecimal epf, BigDecimal eps, BigDecimal pfEmployerCost,
                                  BigDecimal edli, BigDecimal admin) {
        BigDecimal split = epf.add(eps);
        if (split.signum() != 0) return split;
        BigDecimal fallback = pfEmployerCost.subtract(edli).subtract(admin);
        return fallback.signum() < 0 ? BigDecimal.ZERO : fallback;
    }

    /** Derives Gross Salary and Cost To Company from the row's own columns. */
    private void finish(SalaryAbstractResponse.Row r) {
        r.setGrossSalary(r.getBasic().add(r.getDa()).add(r.getHra()).add(r.getWa()).add(r.getSi()));
        // Cost to company = gross salary + every incentive + employer PF (12%) + employer ESI.
        // Employee PF/ESI are not added (already inside gross). EDLI and admin are not part of this
        // report's cost, by the business's definition.
        r.setCostToCompany(r.getGrossSalary()
                .add(r.getAttendanceIncentive())
                .add(r.getOtherIncentive())
                .add(r.getPfEmployer())
                .add(r.getEsiEmployer()));
    }

    /**
     * Is a row's payslip gross vs the sum of its earning columns bigger than storage rounding can
     * account for? The allowance scales with headcount: a fixed epsilon would either cry wolf on
     * large groups or miss a real gap on small ones.
     */
    private boolean exceedsRoundingDrift(SalaryAbstractResponse.Row r) {
        BigDecimal earned = r.getGrossSalary().add(r.getAttendanceIncentive()).add(r.getOtherIncentive());
        BigDecimal gap = r.getPayslipGross().subtract(earned).abs();
        BigDecimal allowance = PAISE_PER_EMPLOYEE
                .multiply(BigDecimal.valueOf(Math.max(1, r.getEmployeeCount())));
        return gap.compareTo(allowance) > 0;
    }

    // ── helpers ───────────────────────────────────────────────────────────────────────────────────

    private SalaryAbstractResponse.Row grandTotal(List<SalaryAbstractResponse.Row> rows) {
        SalaryAbstractResponse.Row t = SalaryAbstractResponse.Row.builder()
                .groupName("Total")
                .employeeCount(0)
                .payslipGross(BigDecimal.ZERO).netPaid(BigDecimal.ZERO)
                .pfEmployee(BigDecimal.ZERO).esiEmployee(BigDecimal.ZERO)
                .esiEmployer(BigDecimal.ZERO).pfEmployer(BigDecimal.ZERO)
                .basic(BigDecimal.ZERO).da(BigDecimal.ZERO).hra(BigDecimal.ZERO)
                .wa(BigDecimal.ZERO).si(BigDecimal.ZERO)
                .attendanceIncentive(BigDecimal.ZERO).otherIncentive(BigDecimal.ZERO)
                .mess(BigDecimal.ZERO).bus(BigDecimal.ZERO).advance(BigDecimal.ZERO)
                .otherDedn(BigDecimal.ZERO)
                .build();

        for (SalaryAbstractResponse.Row r : rows) {
            t.setEmployeeCount(t.getEmployeeCount() + r.getEmployeeCount());
            t.setPayslipGross(t.getPayslipGross().add(r.getPayslipGross()));
            t.setNetPaid(t.getNetPaid().add(r.getNetPaid()));
            t.setPfEmployee(t.getPfEmployee().add(r.getPfEmployee()));
            t.setEsiEmployee(t.getEsiEmployee().add(r.getEsiEmployee()));
            t.setEsiEmployer(t.getEsiEmployer().add(r.getEsiEmployer()));
            t.setPfEmployer(t.getPfEmployer().add(r.getPfEmployer()));
            t.setBasic(t.getBasic().add(r.getBasic()));
            t.setDa(t.getDa().add(r.getDa()));
            t.setHra(t.getHra().add(r.getHra()));
            t.setWa(t.getWa().add(r.getWa()));
            t.setSi(t.getSi().add(r.getSi()));
            t.setAttendanceIncentive(t.getAttendanceIncentive().add(r.getAttendanceIncentive()));
            t.setOtherIncentive(t.getOtherIncentive().add(r.getOtherIncentive()));
            t.setMess(t.getMess().add(r.getMess()));
            t.setBus(t.getBus().add(r.getBus()));
            t.setAdvance(t.getAdvance().add(r.getAdvance()));
            t.setOtherDedn(t.getOtherDedn().add(r.getOtherDedn()));
        }
        finish(t);
        return t;
    }

    private BigDecimal get(Map<Bucket, BigDecimal> m, Bucket b) {
        return m.getOrDefault(b, BigDecimal.ZERO);
    }

    private String normalise(String s) {
        return s == null ? "" : s.toLowerCase(Locale.ENGLISH).replaceAll("[^a-z]", "");
    }

    private YearMonth parseMonth(String payMonth) {
        try {
            return YearMonth.parse(payMonth);
        } catch (Exception e) {
            throw new ValidationException("payMonth must be in yyyy-MM format, e.g. 2026-08");
        }
    }

    private String str(Object o) { return o == null ? "Unassigned" : String.valueOf(o); }

    private BigDecimal dec(Object o) {
        return o == null ? BigDecimal.ZERO
                         : (o instanceof BigDecimal b ? b : new BigDecimal(o.toString()));
    }
}
