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
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * <h1>Builds the salary abstract: the month's wage bill, grouped</h1>
 *
 * <p>Reads PUBLISHED payslip snapshots and aggregates them. It performs no salary arithmetic
 * whatsoever — every number here is a SUM of numbers the salary engine already computed and the
 * payroll run already froze. That separation is the point: the abstract can never disagree with the
 * payslips, because it has no independent opinion about what anyone should be paid.</p>
 *
 * <h2>How it works</h2>
 *
 * <ol>
 *   <li>One aggregate query for the payslip-header columns (counts, gross, deductions, net, and the
 *       statutory columns) grouped by the requested dimension.</li>
 *   <li>One aggregate query for the component columns, which live on {@code emp_payslip_line} and
 *       so must be grouped by variable name as well.</li>
 *   <li>Stitch the two by group name, and sum a grand total.</li>
 * </ol>
 *
 * <p>Both are GROUP BY queries executed in the database. Nothing is loaded per employee, so the
 * cost is flat in the number of GROUPS rather than the number of employees — the report costs the
 * same for 5,000 employees as for 50.</p>
 *
 * <h2>Column ordering</h2>
 *
 * <p>Component columns are configuration, so their order is not fixed in code. The well-known
 * statutory-form components are listed first in the order the business's own abstract uses, and
 * anything else the company has configured follows alphabetically. A newly configured allowance
 * therefore APPEARS in the report automatically instead of being silently dropped.</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SalaryAbstractService {

    private final EmpPayslipRepository payslipRepository;
    private final MasterCompanyRepository companyRepository;

    /** Grouping dimensions. A closed set — the value never reaches JPQL as text. */
    public enum GroupBy { DEPARTMENT, DIVISION, BRANCH, CATEGORY }

    /**
     * Components that appear on the statutory abstract, in the order the business uses them.
     * Matching is case-insensitive and ignores punctuation so "Basic", "BASIC" and "Basic Pay" all
     * land in the same slot.
     */
    private static final List<String> PREFERRED_ORDER = List.of(
            "basic", "da", "dearnessallowance", "hra", "houserentallowance",
            "wa", "washingallowance", "incentive", "performanceincentive",
            "productionincentive", "attendanceincentive", "otherallowance");

    private static final DateTimeFormatter MONTH_LABEL =
            DateTimeFormatter.ofPattern("MMMM-yyyy", Locale.ENGLISH);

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
        GroupBy dim = groupBy == null ? GroupBy.DEPARTMENT : groupBy;

        List<Object[]> headers = switch (dim) {
            case DEPARTMENT -> payslipRepository.abstractHeaderByDepartment(payMonth, branchId, divisionId, designationId, salaryCategoryId);
            case DIVISION   -> payslipRepository.abstractHeaderByDivision(payMonth, branchId, divisionId, designationId, salaryCategoryId);
            case BRANCH     -> payslipRepository.abstractHeaderByBranch(payMonth, branchId, divisionId, designationId, salaryCategoryId);
            case CATEGORY   -> payslipRepository.abstractHeaderByCategory(payMonth, branchId, divisionId, designationId, salaryCategoryId);
        };
        List<Object[]> lines = switch (dim) {
            case DEPARTMENT -> payslipRepository.abstractLinesByDepartment(payMonth, branchId, divisionId, designationId, salaryCategoryId);
            case DIVISION   -> payslipRepository.abstractLinesByDivision(payMonth, branchId, divisionId, designationId, salaryCategoryId);
            case BRANCH     -> payslipRepository.abstractLinesByBranch(payMonth, branchId, divisionId, designationId, salaryCategoryId);
            case CATEGORY   -> payslipRepository.abstractLinesByCategory(payMonth, branchId, divisionId, designationId, salaryCategoryId);
        };

        // group -> component -> amount, split by line type.
        Map<String, Map<String, BigDecimal>> earnByGroup = new TreeMap<>();
        Map<String, Map<String, BigDecimal>> dedByGroup  = new TreeMap<>();
        Set<String> earnCols = new LinkedHashSet<>();
        Set<String> dedCols  = new LinkedHashSet<>();

        for (Object[] r : lines) {
            String group    = str(r[0]);
            String lineType = str(r[1]);
            String variable = str(r[2]);
            BigDecimal amt  = dec(r[3]);
            boolean earning = "EARNING".equalsIgnoreCase(lineType) || "ALLOWANCE".equalsIgnoreCase(lineType);
            (earning ? earnByGroup : dedByGroup)
                    .computeIfAbsent(group, k -> new LinkedHashMap<>())
                    .merge(variable, amt, BigDecimal::add);
            (earning ? earnCols : dedCols).add(variable);
        }

        List<String> earningColumns   = order(earnCols);
        List<String> deductionColumns = order(dedCols);

        List<SalaryAbstractResponse.Row> rows = new ArrayList<>();
        for (Object[] h : headers) {
            String group = str(h[0]);
            SalaryAbstractResponse.Row row = SalaryAbstractResponse.Row.builder()
                    .groupName(group)
                    .employeeCount(((Number) h[1]).longValue())
                    .gross(dec(h[2]))
                    .totalDeductions(dec(h[3]))
                    .netPaid(dec(h[4]))
                    .pfEmployee(dec(h[5]))
                    .esiEmployee(dec(h[6]))
                    .pfEmployer(dec(h[7]))
                    .esiEmployer(dec(h[8]))
                    .pfEdli(dec(h[9]))
                    .pfAdmin(dec(h[10]))
                    .earnings(fill(earningColumns, earnByGroup.get(group)))
                    .deductions(fill(deductionColumns, dedByGroup.get(group)))
                    .build();

            row.setEarningsLineTotal(sum(row.getEarnings().values()));

            // Cost to company = gross + employer PF cost + employer ESI. Nothing else.
            //
            // DO NOT add pfEdli and pfAdmin here. The emp_payslip.pf_employer column does NOT hold
            // the bare statutory 12% — SalaryCalculationService persists the engine's
            // pfEmployerCost, which is ALREADY total12 + EDLI + admin (13.00% with the reference
            // percentages). Adding EDLI and admin again double-counts them.
            //
            // This was a live defect. For employee 10063 / Aug 2026 it reported a cost of 9,334.16
            // against a true 9,280.08 — overstated by 54.08, exactly twice the 27.04 EDLI plus
            // 27.04 admin. The two columns are still exposed on the row for reporting, but they are
            // a BREAKDOWN of pfEmployer, not additions to it.
            //
            // The engine agrees: SalaryComputationResult.ctcForMonth is
            // totalEarnings + pfEmployerCost + esiEmployer, with no separate EDLI/admin term.
            row.setCostToCompany(row.getGross()
                    .add(row.getPfEmployer())
                    .add(row.getEsiEmployer()));
            rows.add(row);
        }

        SalaryAbstractResponse.Row total = grandTotal(rows, earningColumns, deductionColumns);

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
                .earningColumns(earningColumns)
                .deductionColumns(deductionColumns)
                .rows(rows)
                .grandTotal(total)
                .hasLineTotalMismatch(mismatch)
                .build();
    }

    /**
     * Is a row's line-sum vs gross gap bigger than storage rounding can account for?
     *
     * <p>Each component is stored rounded to 2dp while gross was computed from unrounded values, so
     * summing components drifts by up to half a paise per component per employee. A few paise on a
     * group of 300 employees is arithmetic; a few hundred rupees is a missing line. The allowance
     * scales with headcount for exactly that reason — a fixed epsilon would either cry wolf on large
     * groups or miss a real gap on small ones.</p>
     */
    private boolean exceedsRoundingDrift(SalaryAbstractResponse.Row r) {
        BigDecimal gap = r.getGross().subtract(r.getEarningsLineTotal()).abs();
        BigDecimal allowance = PAISE_PER_EMPLOYEE
                .multiply(BigDecimal.valueOf(Math.max(1, r.getEmployeeCount())));
        return gap.compareTo(allowance) > 0;
    }

    /**
     * Per-employee tolerance for component-vs-gross drift: 5 paise. Comfortably above the ~2.5
     * paise that rounding a handful of components to 2dp can produce, and far below any real error.
     */
    private static final BigDecimal PAISE_PER_EMPLOYEE = new BigDecimal("0.05");

    // ── helpers ───────────────────────────────────────────────────────────────────────────────────

    private SalaryAbstractResponse.Row grandTotal(List<SalaryAbstractResponse.Row> rows,
                                                  List<String> earnCols, List<String> dedCols) {
        Map<String, BigDecimal> earn = new LinkedHashMap<>();
        Map<String, BigDecimal> ded  = new LinkedHashMap<>();
        earnCols.forEach(c -> earn.put(c, BigDecimal.ZERO));
        dedCols.forEach(c -> ded.put(c, BigDecimal.ZERO));

        SalaryAbstractResponse.Row t = SalaryAbstractResponse.Row.builder()
                .groupName("Total")
                .employeeCount(0)
                .earnings(earn).deductions(ded)
                .gross(BigDecimal.ZERO).earningsLineTotal(BigDecimal.ZERO)
                .totalDeductions(BigDecimal.ZERO).netPaid(BigDecimal.ZERO)
                .pfEmployee(BigDecimal.ZERO).esiEmployee(BigDecimal.ZERO)
                .pfEmployer(BigDecimal.ZERO).esiEmployer(BigDecimal.ZERO)
                .pfEdli(BigDecimal.ZERO).pfAdmin(BigDecimal.ZERO)
                .costToCompany(BigDecimal.ZERO)
                .build();

        for (SalaryAbstractResponse.Row r : rows) {
            t.setEmployeeCount(t.getEmployeeCount() + r.getEmployeeCount());
            t.setGross(t.getGross().add(r.getGross()));
            t.setEarningsLineTotal(t.getEarningsLineTotal().add(r.getEarningsLineTotal()));
            t.setTotalDeductions(t.getTotalDeductions().add(r.getTotalDeductions()));
            t.setNetPaid(t.getNetPaid().add(r.getNetPaid()));
            t.setPfEmployee(t.getPfEmployee().add(r.getPfEmployee()));
            t.setEsiEmployee(t.getEsiEmployee().add(r.getEsiEmployee()));
            t.setPfEmployer(t.getPfEmployer().add(r.getPfEmployer()));
            t.setEsiEmployer(t.getEsiEmployer().add(r.getEsiEmployer()));
            t.setPfEdli(t.getPfEdli().add(r.getPfEdli()));
            t.setPfAdmin(t.getPfAdmin().add(r.getPfAdmin()));
            t.setCostToCompany(t.getCostToCompany().add(r.getCostToCompany()));
            r.getEarnings().forEach((k, v) -> t.getEarnings().merge(k, v, BigDecimal::add));
            r.getDeductions().forEach((k, v) -> t.getDeductions().merge(k, v, BigDecimal::add));
        }
        return t;
    }

    /** Every column present for every row, so the renderer never has to handle a missing key. */
    private Map<String, BigDecimal> fill(List<String> columns, Map<String, BigDecimal> actual) {
        Map<String, BigDecimal> out = new LinkedHashMap<>();
        for (String c : columns) {
            out.put(c, actual == null ? BigDecimal.ZERO
                                      : actual.getOrDefault(c, BigDecimal.ZERO));
        }
        return out;
    }

    /** Statutory-form components first in business order, then anything else alphabetically. */
    private List<String> order(Set<String> cols) {
        return cols.stream()
                .sorted(Comparator
                        .comparingInt((String c) -> {
                            int i = PREFERRED_ORDER.indexOf(normalise(c));
                            return i < 0 ? Integer.MAX_VALUE : i;
                        })
                        .thenComparing(Comparator.naturalOrder()))
                .toList();
    }

    private String normalise(String s) {
        return s == null ? "" : s.toLowerCase(Locale.ENGLISH).replaceAll("[^a-z]", "");
    }

    private BigDecimal sum(Iterable<BigDecimal> vals) {
        BigDecimal t = BigDecimal.ZERO;
        for (BigDecimal v : vals) t = t.add(v == null ? BigDecimal.ZERO : v);
        return t;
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
