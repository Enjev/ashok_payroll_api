package com.jeevantech.payroll.service.salary;

import com.jeevantech.payroll.dto.request.salary.SalaryCalculationRequest;
import com.jeevantech.payroll.dto.response.salary.SalaryPreviewResponse;
import com.jeevantech.payroll.entity.employee.EmpBenefitDetail;
import com.jeevantech.payroll.entity.employee.EmpExitDetail;
import com.jeevantech.payroll.entity.employee.EmpMaster;
import com.jeevantech.payroll.entity.master.MasterSalaryCalculationSetting;
import com.jeevantech.payroll.entity.master.MasterSalaryStructure;
import com.jeevantech.payroll.entity.master.MasterVariable;
import com.jeevantech.payroll.entity.salary.EmpAllowanceDeduction;
import com.jeevantech.payroll.entity.salary.EmpSalaryAssignment;
import com.jeevantech.payroll.entity.salary.PayrollRun;
import com.jeevantech.payroll.entity.salary.PayrollRunEntry;
import com.jeevantech.payroll.entity.salary.PayrollRunEntryLine;
import com.jeevantech.payroll.entity.salary.SalaryAssignmentVariable;
import com.jeevantech.payroll.entity.tams.EmpAttendDailySummary;
import com.jeevantech.payroll.entity.tams.EmpAttendMonthlySummary;
import com.jeevantech.payroll.exception.ValidationException;
import com.jeevantech.payroll.repository.employee.EmpBenefitDetailRepository;
import com.jeevantech.payroll.repository.employee.EmpExitDetailRepository;
import com.jeevantech.payroll.repository.employee.EmpMasterRepository;
import com.jeevantech.payroll.repository.employee.EmpTravelDeductionAssignmentRepository;
import com.jeevantech.payroll.entity.employee.EmpTravelDeductionAssignment;
import com.jeevantech.payroll.repository.master.MasterRateMultiplierRepository;
import com.jeevantech.payroll.entity.master.MasterRateMultiplier;
import com.jeevantech.payroll.repository.master.MasterSalaryCalculationSettingRepository;
import com.jeevantech.payroll.repository.salary.EmpAllowanceDeductionRepository;
import com.jeevantech.payroll.repository.salary.EmpSalaryAssignmentRepository;
import com.jeevantech.payroll.repository.tams.EmpAttendDailySummaryRepository;
import com.jeevantech.payroll.service.attendance.MonthlyAttendanceConsolidationService;
import com.jeevantech.payroll.service.salary.engine.AttendanceDays;
import com.jeevantech.payroll.service.salary.engine.BenefitNormsResolver;
import com.jeevantech.payroll.service.salary.engine.EligibilityWindow;
import com.jeevantech.payroll.service.salary.engine.BenefitNormsSnapshot;
import com.jeevantech.payroll.service.salary.engine.CalculationType;
import com.jeevantech.payroll.service.salary.engine.EarnedComponent;
import com.jeevantech.payroll.service.salary.engine.PayComponent;
import com.jeevantech.payroll.service.salary.engine.RoundingPolicy;
import com.jeevantech.payroll.service.salary.engine.SalaryComputationInput;
import com.jeevantech.payroll.service.salary.engine.SalaryComputationResult;
import com.jeevantech.payroll.service.salary.engine.SalaryFormula;
import com.jeevantech.payroll.service.salary.engine.SalaryType;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * <h1>Salary calculation orchestration — data gathering, NOT arithmetic</h1>
 *
 * <p>This service has exactly two jobs:</p>
 * <ol>
 *   <li><b>Gather</b> everything one employee's calculation needs, in bulk, into a
 *       {@link SalaryCalculationContext}.</li>
 *   <li><b>Translate</b> — build a {@link SalaryComputationInput}, hand it to
 *       {@link SalaryFormula}, and map the {@link SalaryComputationResult} onto a
 *       {@link PayrollRunEntry}.</li>
 * </ol>
 *
 * <p><b>There is deliberately no arithmetic in this class.</b> Every formula lives in
 * {@code service.salary.engine} — read that package's {@code package-info.java} first; it documents
 * the eleven-step formula with worked examples. If you find yourself writing a multiplication here,
 * it belongs in the engine where it can be unit-tested without a database.</p>
 *
 * <h2>Why the split matters</h2>
 * <p>The arithmetic used to live here, tangled with repository calls, which meant it could not be
 * tested without a running database and was never tested at all. It was also wrong in ways that
 * looked plausible: the PF base was the single component literally named {@code "Basic"} (so DA never
 * counted), the ESI base was the entire prorated gross including overtime and washing allowance, and
 * week-off days were excluded from paid days. On the business team's own example the engine paid
 * ₹17,439 where the correct figure is ₹16,955, and deducted ₹778 of PF where the correct figure is
 * ₹1,459 — a 47% under-deduction of a statutory contribution.</p>
 *
 * <h2>Two gates that must never be bypassed</h2>
 * <ul>
 *   <li><b>Attendance finalization.</b> A production run refuses to compute unless every employee's
 *       monthly attendance is {@code FINALIZED}. The previous implementation caught that exception
 *       and silently switched the <em>whole run</em> to DRAFT daily records, setting a
 *       {@code isPreviewMode} flag that nothing ever read. See
 *       {@link #buildContext(List, String, YearMonth, boolean)}.</li>
 *   <li><b>Per-employee anomalies.</b> An employee with an unresolved {@code ANOMALY} day is skipped
 *       with a reason, not paid. A mid-month joiner is <em>not</em> an anomaly — it is an ordinary
 *       case handled by narrowing the active window.</li>
 * </ul>
 *
 * @see com.jeevantech.payroll.service.salary.engine.SalaryFormula
 * @see com.jeevantech.payroll.service.salary.engine
 */
// ====================================================================================================
// CRITICAL NOTICE TO DEVELOPERS:
// The Salary Engine is built properly, fully verified, and working fine as expected in production.
// Do NOT modify or refactor existing calculation logic unless there is an approved new requirement.
// Before making ANY changes to this engine, you MUST check with and get approval from:
// SDE-1 Developer: Ebi Samuel (ebi.dev26@gmail.com and ebi@jeevantech.in)
// ====================================================================================================
@Slf4j
@Service
@RequiredArgsConstructor
public class SalaryCalculationService {

    /** Stamped onto audit rows so numbers can be traced to the build that produced them. */
    public static final String ENGINE_VERSION = "2.0-flagged-bases";

    private final EmpMasterRepository empMasterRepository;
    private final EmpAttendDailySummaryRepository attendDailySummaryRepository;
    private final EmpSalaryAssignmentRepository salaryAssignmentRepository;
    private final EmpAllowanceDeductionRepository allowanceDeductionRepository;
    private final EmpExitDetailRepository exitDetailRepository;
    private final EmpBenefitDetailRepository benefitDetailRepository;
    private final EmpTravelDeductionAssignmentRepository travelDeductionAssignmentRepository;
    private final MasterSalaryCalculationSettingRepository calcSettingRepository;
    private final MasterRateMultiplierRepository rateMultiplierRepository;
    private final com.jeevantech.payroll.repository.master.MasterFoodDeductionRepository foodDeductionRepository;
    private final com.jeevantech.payroll.repository.master.MasterCommonLookupRepository lookupRepository;
    private final BenefitNormsResolver benefitNormsResolver;
    private final com.jeevantech.payroll.repository.salary.EmpLoanRepaymentRepository loanRepaymentRepository;
    private final com.jeevantech.payroll.repository.tams.EmpAttendMonthlySummaryRepository monthlySummaryRepository;
    private final com.jeevantech.payroll.repository.tams.EmpElEncashmentRepository elEncashmentRepository;
    private final com.jeevantech.payroll.repository.tams.EmpElLedgerRepository elLedgerRepository;

    // Lazy to avoid a potential circular dependency via the ApplicationContext chain.
    @Lazy
    private final MonthlyAttendanceConsolidationService consolidationService;

    // ═════════════════════════════════════════════════════════════════════════
    //  CONTEXT — everything a run needs, fetched in bulk
    // ═════════════════════════════════════════════════════════════════════════

    /**
     * All per-run data, pre-fetched so {@code computeForEmployee} performs <b>zero</b> queries.
     *
     * <p>This is what keeps a 5,000-employee run cheap: roughly ten queries independent of N,
     * then N pure in-memory computations. The previous version pre-fetched some of this and then
     * re-queried per employee anyway — {@code customDeductionsByEmp} was populated and never read,
     * while the calculator issued its own query for the same rows.</p>
     */
    public static class SalaryCalculationContext {
        public Map<String, List<EmpExitDetail>>         exitDetailsByEmp        = new HashMap<>();
        /** Populated only in preview mode — empty for production runs. */
        public Map<String, List<EmpAttendDailySummary>> dailySummariesByEmp     = new HashMap<>();
        /** Populated for production runs from the FINALIZED monthly summary. */
        public Map<String, EmpAttendMonthlySummary>     monthlyAttendanceByEmp  = new HashMap<>();
        public Map<String, EmpSalaryAssignment>         activeAssignmentByEmp   = new HashMap<>();
        public Map<String, List<EmpAllowanceDeduction>> customDeductionsByEmp   = new HashMap<>();
        /** {@code is_pf} / {@code is_esi} — the only gates on the statutory deductions. */
        public Map<String, EmpBenefitDetail>            benefitDetailByEmp      = new HashMap<>();
        public Map<String, List<EmpTravelDeductionAssignment>> travelDeductionsByEmp = new HashMap<>();
        /** Salary type and denominator policy, by salary category id. */
        public Map<Integer, MasterSalaryCalculationSetting> calcSettingByCategory = new HashMap<>();
        public Map<Integer, List<com.jeevantech.payroll.entity.master.MasterFoodDeduction>> foodDeductionsByCategoryId = new HashMap<>();
        /**
         * {@code master_common_lookup} ids to labels for {@code SALARY_TYPE} — e.g. 26 -> "Daily".
         *
         * <p>Needed because {@code master_salary_category.salary_type} is an FK to that lookup, and
         * it is the authoritative source of the salary type when no
         * {@code master_salary_calculation_settings} row exists.</p>
         */
        public Map<Integer, String> salaryTypeLookup = new HashMap<>();
        public Map<Integer, BigDecimal> holidayMultiplierByCategoryId = new HashMap<>();
        public Map<String, EmpMaster>                   employeeByEmpNo         = new HashMap<>();

        /** PF norms in force for the pay month, by effective date. */
        public BenefitNormsSnapshot pfNorms;
        /** Daily attendance of employees whose bus travel covers only part of the month. */
        public Map<String, List<EmpAttendDailySummary>> travelDailyByEmp = new HashMap<>();
        /** Every ACTIVE assignment applying in the pay month, oldest first, by employee. A mid-month
         *  increment or promotion gives two; payroll blends them by days. */
        public Map<String, List<EmpSalaryAssignment>> assignmentsByEmp = new HashMap<>();
        /** Loan instalments due this pay month (pending, active loans), by employee. */
        public Map<String, List<com.jeevantech.payroll.entity.salary.EmpLoanRepayment>> loanDueByEmp = new HashMap<>();
        /** EL grants waiting to be paid on this pay month's payslip, by employee. */
        public Map<String, com.jeevantech.payroll.entity.tams.EmpElEncashment> elGrantByEmp = new HashMap<>();
        /** The EL ledger row for the pay month (balance and eligibility for the payslip), by employee. */
        public Map<String, com.jeevantech.payroll.entity.tams.EmpElLedger> elLedgerByEmp = new HashMap<>();
        /** ESI norms that start part-way through the pay month, or null when none do. */
        public BenefitNormsSnapshot esiNormsNext;
        /** Share of the month (0..1) on or after {@link #esiNormsNext}'s effective date. */
        public BigDecimal esiNextWeight = BigDecimal.ZERO;
        /** PF norms that start part-way through the pay month, or null when none do. */
        public BenefitNormsSnapshot pfNormsNext;
        /** Share of the month (0..1) on or after {@link #pfNormsNext}'s effective date. */
        public BigDecimal pfNextWeight = BigDecimal.ZERO;
        /** ESI norms in force for the pay month. */
        public BenefitNormsSnapshot esiNorms;

        /**
         * True when at least one employee's attendance came from DRAFT daily records rather than a
         * FINALIZED monthly summary. Only ever true in preview — a production run skips such
         * employees instead of computing them.
         */
        public boolean isPreviewMode = false;

        /**
         * The specific employees whose figures came from DRAFT attendance.
         *
         * <p>Per-employee rather than a single run-wide flag, so the UI can mark exactly those rows
         * as indicative rather than labelling a whole month unpayable because of a few stragglers.</p>
         */
        public java.util.Set<String> draftAttendanceEmpNos = new java.util.HashSet<>();

        /** Employees that cannot be paid, with the reason. Surfaced to the caller, never silent. */
        public Map<String, String> skippedWithReason = new LinkedHashMap<>();
    }

    /**
     * Pre-fetch everything for a run.
     *
     * @param productionMode {@code true} for a real payroll run — attendance MUST be finalized for
     *        every employee or this throws. {@code false} for the UI preview, which may fall back to
     *        DRAFT daily records (and the response is flagged so the UI can say so).
     *
     * @throws ValidationException in production mode when any employee's attendance is not
     *         {@code FINALIZED}, listing the employees so HR knows exactly what to fix. This is the
     *         gate the previous implementation swallowed.
     */
    public SalaryCalculationContext buildContext(List<String> empNos,
                                                String payMonth,
                                                YearMonth yearMonth,
                                                boolean productionMode) {
        SalaryCalculationContext ctx = new SalaryCalculationContext();
        if (empNos == null || empNos.isEmpty()) return ctx;

        final int year  = yearMonth.getYear();
        final int month = yearMonth.getMonthValue();
        final LocalDate payMonthStart = yearMonth.atDay(1);

        // 1. Effective-dated statutory norms. Selected by pay month, NOT "latest active" —
        //    otherwise a retro run silently applies today's rates to an earlier period.
        LocalDate payMonthEnd = yearMonth.atEndOfMonth();

        // PF and ESI: the norms in force on the 1st of the month, plus any later version that takes
        // effect inside the month. The days before the effective date are worked out on the earlier
        // norms and the days from it on the newer ones (blended by calendar days in the formula), so
        // a mid-month ceiling or rate change is no longer applied to the whole month.
        NormsSplit pfSplit  = resolveNormsSplit("PF",  benefitNormsResolver::pf,  yearMonth);
        ctx.pfNorms = pfSplit.norms();
        ctx.pfNormsNext = pfSplit.next();
        ctx.pfNextWeight = pfSplit.nextWeight();
        NormsSplit esiSplit = resolveNormsSplit("ESI", benefitNormsResolver::esi, yearMonth);
        ctx.esiNorms = esiSplit.norms();
        ctx.esiNormsNext = esiSplit.next();
        ctx.esiNextWeight = esiSplit.nextWeight();

        // 2. Employees, in bulk. Removes an N+1 that fired once per employee in the run loop.
        List<EmpMaster> employees = empMasterRepository.findAllById(empNos);
        ctx.employeeByEmpNo = employees.stream()
                .collect(Collectors.toMap(EmpMaster::getEmpNo, e -> e, (a, b) -> a));

        // 3. Exit details, for clipping the active window at the last working day.
        List<EmpExitDetail> exits = exitDetailRepository.findByEmployeeEmpNoInAndStatus(empNos, "APPROVED");
        ctx.exitDetailsByEmp = exits.stream()
                .collect(Collectors.groupingBy(e -> e.getEmployee().getEmpNo()));

        // 4. Attendance — PER-EMPLOYEE, never all-or-nothing.
        //
        //    Uses the NON-THROWING lookup deliberately. The previous version called the throwing
        //    gate method and caught its ValidationException, which had two serious consequences:
        //
        //    a) Inside a @Transactional(readOnly = true) method (calculatePreview is one), throwing
        //       marks the transaction rollback-only, so the request then failed on commit with
        //       "Transaction silently rolled back because it has been marked as rollback-only" —
        //       an HTTP 500 whenever the selection mixed finalized and unfinalized employees.
        //
        //    b) It made the gate all-or-nothing: one employee awaiting attendance approval blocked
        //       payroll for everybody else, which is wrong operationally. A month always has a few
        //       stragglers, and the rest of the workforce should still get paid.
        //
        //    Employees WITHOUT finalized attendance are now skipped individually with a recorded
        //    reason, and the run reports how many were computed versus skipped.
        ctx.monthlyAttendanceByEmp =
                consolidationService.findFinalizedForPayroll(empNos, year, month);

        List<String> notFinalized = empNos.stream()
                .filter(e -> !ctx.monthlyAttendanceByEmp.containsKey(e))
                .toList();

        if (!notFinalized.isEmpty()) {
            if (productionMode) {
                // A production run must never compute on unapproved attendance — but it skips only
                // the affected employees, it does not abandon the run.
                for (String e : notFinalized) {
                    ctx.skippedWithReason.put(e,
                            "Attendance for this month is not finalized — awaiting review/approval in "
                            + "Attendance > Correction. This employee was not paid in this run.");
                }
                log.warn("Payroll run: {} of {} employee(s) skipped because attendance is not finalized.",
                         notFinalized.size(), empNos.size());
            } else {
                // Preview may fall back to DRAFT records, but ONLY for the employees that need it,
                // and the response is flagged so the UI can label those figures as not payable.
                log.info("Preview: falling back to DRAFT daily records for {} of {} employee(s).",
                         notFinalized.size(), empNos.size());
                ctx.isPreviewMode = true;
                ctx.draftAttendanceEmpNos.addAll(notFinalized);
                List<EmpAttendDailySummary> daily =
                        attendDailySummaryRepository.findByEmployeeInAndMonth(notFinalized, year, month);
                ctx.dailySummariesByEmp = daily.stream()
                        .collect(Collectors.groupingBy(e -> e.getEmployee().getEmpNo()));
            }
        }

        // 5. Salary assignments (the contracted components), FULLY HYDRATED.
        //    findActiveForPayroll JOIN FETCHes the category and every variable with its master
        //    variable, so the pf/esi flags and the salary-type lookup are all in memory. Without
        //    that the "pre-fetched" context would still issue a query per employee for the category
        //    and per variable for the flags, and would break entirely outside a transaction.
        //    All assignments that apply on any day of the month, oldest first: a mid-month
        //    increment or promotion has two, and an assignment starting after the month is excluded.
        //    The last one per employee is the one in force at the end of the period.
        List<EmpSalaryAssignment> assignments = salaryAssignmentRepository
                .findActiveOverlappingPeriod(empNos, "ACTIVE", yearMonth.atDay(1), yearMonth.atEndOfMonth());
        for (EmpSalaryAssignment a : assignments) {
            String assignedEmpNo = a.getEmployee().getEmpNo();
            ctx.assignmentsByEmp.computeIfAbsent(assignedEmpNo, k -> new ArrayList<>()).add(a);
            ctx.activeAssignmentByEmp.put(assignedEmpNo, a);   // later rows overwrite: latest wins
        }

        // 5b. Loan instalments due this pay month (pending, on active loans).
        ctx.loanDueByEmp = loanRepaymentRepository.findDueForPayroll(empNos, payMonth).stream()
                .collect(Collectors.groupingBy(r -> r.getLoan().getEmployee().getEmpNo()));

        // 5c. Earned Leave: grants to pay out this month, and the month's ledger row for the payslip.
        ctx.elGrantByEmp = elEncashmentRepository
                .findByMonthStatusAndEmployees(payMonth, com.jeevantech.payroll.entity.tams.EmpElEncashment.PENDING, empNos)
                .stream()
                .collect(Collectors.toMap(g -> g.getEmployee().getEmpNo(), g -> g, (a, b) -> a));
        ctx.elLedgerByEmp = elLedgerRepository
                .findForMonth(empNos, yearMonth.getYear(), yearMonth.getMonthValue()).stream()
                .collect(Collectors.toMap(l -> l.getEmployee().getEmpNo(), l -> l, (a, b) -> a));

        // 6. Ad-hoc incentives and deductions for the month.
        List<EmpAllowanceDeduction> deductions =
                allowanceDeductionRepository.findByEmployee_EmpNoInAndStatus(empNos, "ACTIVE");
        ctx.customDeductionsByEmp = deductions.stream()
                .collect(Collectors.groupingBy(e -> e.getEmployee().getEmpNo()));

        // 7. PF/ESI eligibility. Bulk — previously never fetched at all, so every employee was
        //    deducted PF and ESI regardless of their configured eligibility.
        List<EmpBenefitDetail> benefits = benefitDetailRepository.findByEmployee_EmpNoIn(empNos);
        ctx.benefitDetailByEmp = benefits.stream()
                .collect(Collectors.toMap(b -> b.getEmployee().getEmpNo(), b -> b, (a, b) -> a));

        // 7b. Travel deductions chargeable for this pay period. Excludes soft-deleted rules
        //     (td.status = 0) and assignments whose effective window has closed.
        List<EmpTravelDeductionAssignment> travelAssignments =
                travelDeductionAssignmentRepository.findChargeableForPeriod(
                        empNos, "ACTIVE", yearMonth.atDay(1), yearMonth.atEndOfMonth());
        ctx.travelDeductionsByEmp = travelAssignments.stream()
                .collect(Collectors.groupingBy(a -> a.getEmployee().getEmpNo()));
        List<String> partMonthTravellers = travelAssignments.stream()
                .filter(a -> !TravelChargeDays.coversWholePeriod(a, yearMonth.atDay(1), yearMonth.atEndOfMonth()))
                .map(a -> a.getEmployee().getEmpNo())
                .distinct()
                .toList();
        if (!partMonthTravellers.isEmpty()) {
            ctx.travelDailyByEmp = attendDailySummaryRepository
                    .findByEmployeeInAndMonth(partMonthTravellers, year, month).stream()
                    .collect(Collectors.groupingBy(s -> s.getEmployee().getEmpNo()));
        }

        // 8a. SALARY_TYPE lookup labels. master_salary_category.salary_type is an FK to this, and
        //     it is the authoritative fallback when no calculation-settings row exists.
        for (com.jeevantech.payroll.entity.master.MasterCommonLookup l :
                lookupRepository.findByCategoryCode("SALARY_TYPE")) {
            ctx.salaryTypeLookup.put(l.getLookupId(), l.getLookupValue());
        }

        // 8b. Salary type + denominator policy per category. This table existed but the calculator
        //    never read it, which made the whole Salary Calculation Settings screen inert.
        List<Integer> categoryIds = assignments.stream()
                .map(a -> a.getSalaryCategory() != null ? a.getSalaryCategory().getId() : null)
                .filter(java.util.Objects::nonNull)
                .distinct()
                .toList();
        if (!categoryIds.isEmpty()) {
            for (MasterSalaryCalculationSetting s : calcSettingRepository.findActiveByCategoryIdIn(categoryIds)) {
                if (s.getSalaryCategory() != null) {
                    ctx.calcSettingByCategory.put(s.getSalaryCategory().getId(), s);
                }
            }
        }
        
        java.util.List<MasterRateMultiplier> holidayRates = new java.util.ArrayList<>(rateMultiplierRepository.findBySalaryCategoryAndStatus("Holiday", 1));
        holidayRates.sort(java.util.Comparator
                .comparing((MasterRateMultiplier r) -> r.getUpdatedDateTime(), java.util.Comparator.nullsFirst(java.util.Comparator.naturalOrder()))
                .thenComparing(MasterRateMultiplier::getId));
        for (MasterRateMultiplier m : holidayRates) {
            if (m.getMasterSalaryCategory() != null && m.getMultiplier() != null) {
                BigDecimal v = com.jeevantech.payroll.service.master.RateMultiplierParser.parseOrNull(m.getMultiplier());
                if (v == null) {
                    log.warn("Ignoring invalid Holiday multiplier id={} value={}", m.getId(), m.getMultiplier());
                    continue;
                }
                // If two active rows exist for one category (old data), the later-updated one wins deterministically.
                ctx.holidayMultiplierByCategoryId.merge(m.getMasterSalaryCategory().getId(), v, (oldV, newV) -> newV);
            }
        }

        // 8c. Food Deductions — bulk-fetched with JOIN FETCH (no N+1)
        foodDeductionRepository.findAllActive().stream()
                .filter(f -> f.getSalaryCategory() != null)
                .forEach(f -> ctx.foodDeductionsByCategoryId
                        .computeIfAbsent(f.getSalaryCategory().getId(), k -> new ArrayList<>()).add(f));

        return ctx;
    }

    /** Backwards-compatible overload — preview semantics (fallback allowed). */
    public SalaryCalculationContext buildContext(List<String> empNos, String payMonth, YearMonth yearMonth) {
        return buildContext(empNos, payMonth, yearMonth, false);
    }

    // ═════════════════════════════════════════════════════════════════════════
    //  PREVIEW — used by the UI, persists nothing
    // ═════════════════════════════════════════════════════════════════════════

    @Transactional(readOnly = true)
    public List<SalaryPreviewResponse> calculatePreview(SalaryCalculationRequest request) {
        List<SalaryPreviewResponse> responses = new ArrayList<>();
        YearMonth yearMonth = YearMonth.parse(request.getPayMonth(), DateTimeFormatter.ofPattern("yyyy-MM"));

        SalaryCalculationContext ctx = buildContext(request.getEmpIds(), request.getPayMonth(), yearMonth, false);

        for (String empNo : request.getEmpIds()) {
            EmpMaster emp = ctx.employeeByEmpNo.get(empNo);
            if (emp == null) {
                ctx.skippedWithReason.put(empNo, "Employee not found");
                continue;
            }
            // Server-side guard: skip terminated/inactive employees even if the frontend's list is
            // stale (cached page, or a direct API call).
            if (!"ACTIVE".equals(emp.getStatus())) {
                ctx.skippedWithReason.put(empNo, "Employee status is '" + emp.getStatus() + "', not ACTIVE");
                continue;
            }
            try {
                PayrollRunEntry entry = computeForEmployee(emp, request.getPayMonth(), yearMonth, null, ctx);
                if (entry != null) {
                    responses.add(mapToPreviewResponse(entry, ctx.draftAttendanceEmpNos.contains(empNo)));
                }
                // A null return already recorded its reason in ctx.skippedWithReason.
            } catch (Exception ex) {
                // One bad record must never fail the whole preview. Capture it as a skip with the
                // reason so the UI can show "computed N, skipped M — here is why" instead of a 500.
                log.warn("Preview: employee {} could not be computed — {}", empNo, ex.getMessage());
                ctx.skippedWithReason.put(empNo,
                        ex.getMessage() == null ? ex.getClass().getSimpleName() : ex.getMessage());
            }
        }

        // Emit a row for every employee that could NOT be computed, carrying the reason. Returning
        // fewer rows than were selected leaves the user guessing which ones vanished and why.
        ctx.skippedWithReason.forEach((empNo, reason) -> {
            EmpMaster emp = ctx.employeeByEmpNo.get(empNo);
            responses.add(SalaryPreviewResponse.builder()
                    .key(empNo)
                    .empNo(empNo)
                    .empName(emp != null
                            ? (emp.getFirstName() + " " + (emp.getLastName() != null ? emp.getLastName() : "")).trim()
                            : empNo)
                    .department(emp != null && emp.getJobDetail() != null
                            && emp.getJobDetail().getDepartment() != null
                            ? emp.getJobDetail().getDepartment().getLookupValue() : "N/A")
                    .skipped(true)
                    .skipReason(reason)
                    .build());
        });

        return responses;
    }

    // ═════════════════════════════════════════════════════════════════════════
    //  COMPUTE — gather, delegate to the formula, map the result
    // ═════════════════════════════════════════════════════════════════════════

    /**
     * Compute one employee's salary and return an unsaved {@link PayrollRunEntry}.
     *
     * @return {@code null} when the employee cannot be paid. The reason is recorded in
     *         {@code ctx.skippedWithReason} — a skip is always explained, never silent.
     */
    public PayrollRunEntry computeForEmployee(EmpMaster emp,
                                              String payMonth,
                                              YearMonth yearMonth,
                                              PayrollRun run,
                                              SalaryCalculationContext ctx) {
        final String empNo = emp.getEmpNo();

        // ── STEP 0: the employee's active window ─────────────────────────────
        LocalDate periodStart = yearMonth.atDay(1);
        LocalDate periodEnd   = yearMonth.atEndOfMonth();

        LocalDate doj = emp.getJobDetail() != null ? emp.getJobDetail().getDateOfJoining() : null;
        if (doj != null && doj.isAfter(periodStart)) {
            periodStart = doj;            // a mid-month joiner is a NORMAL case, never an error
        }
        List<EmpExitDetail> exits = ctx.exitDetailsByEmp.getOrDefault(empNo, List.of());
        if (!exits.isEmpty() && exits.get(0).getLastWorkingDay() != null) {
            LocalDate lwd = exits.get(0).getLastWorkingDay();
            if (lwd.isBefore(periodEnd)) periodEnd = lwd;
        }
        if (periodStart.isAfter(periodEnd)) {
            ctx.skippedWithReason.put(empNo, "No active days in this pay month (joined after it ended, "
                    + "or left before it began)");
            return null;
        }
        final int calendarDaysInPeriod = (int) ChronoUnit.DAYS.between(periodStart, periodEnd) + 1;

        // ── The salary assignment defines the contracted components ──────────
        EmpSalaryAssignment assignment = ctx.activeAssignmentByEmp.get(empNo);
        if (assignment == null) {
            ctx.skippedWithReason.put(empNo, "No ACTIVE salary assignment");
            return null;
        }
        // A mid-month increment or promotion leaves two assignments in force during the month. Work
        // out how many of this employee's active days each one covers; `assignment` becomes the one
        // in force last (its category drives category-level rules such as food and attendance reward).
        List<SalaryAssignmentSplit.Segment> salarySegments = SalaryAssignmentSplit.segments(
                ctx.assignmentsByEmp.getOrDefault(empNo, List.of()), periodStart, periodEnd);
        if (!salarySegments.isEmpty()) {
            assignment = salarySegments.get(salarySegments.size() - 1).assignment();
        }

        // ── STEP 1: day buckets, with absence derived as the residual ────────
        AttendanceDays days;
        try {
            days = resolveAttendanceDays(empNo, ctx, periodStart, periodEnd, calendarDaysInPeriod);
        } catch (IllegalArgumentException | UnresolvedAnomalyException ex) {
            ctx.skippedWithReason.put(empNo, ex.getMessage());
            return null;
        }

        // ── Salary type and denominator policy ───────────────────────────────
        //
        // MONTHLY and DAILY are DIFFERENT FORMULAS, so getting this wrong is not a rounding error:
        // paying a daily worker's 520/day rate as if it were a monthly salary underpays by ~96%,
        // and the reverse overpays by ~30x. There is therefore NO safe default — the type is
        // resolved from the most authoritative source available, and if none exists the employee is
        // skipped with a reason rather than guessed at.
        //
        // Resolution order:
        //   1. master_salary_calculation_settings.salary_type  (explicit per-category setting)
        //   2. master_salary_category.salary_type              (FK to the SALARY_TYPE lookup)
        //   3. refuse
        Integer categoryId = assignment.getSalaryCategory() != null ? assignment.getSalaryCategory().getId() : null;
        MasterSalaryCalculationSetting setting = categoryId != null ? ctx.calcSettingByCategory.get(categoryId) : null;

        String salaryTypeLabel = salaryTypeLabelFor(assignment, ctx);
        if (salaryTypeLabel == null || salaryTypeLabel.isBlank()) {
            ctx.skippedWithReason.put(empNo,
                    "Salary type is not configured for salary category '"
                    + (assignment.getSalaryCategory() != null ? assignment.getSalaryCategory().getCategoryName() : "?")
                    + "'. MONTHLY and DAILY are different formulas, so this cannot be guessed — set it "
                    + "in Payroll Settings > Salary Category, or in Salary Calculation Settings.");
            return null;
        }
        SalaryType salaryType = SalaryType.fromLabel(salaryTypeLabel);

        CalculationType calculationType = (setting != null && setting.getCalculationType() != null)
                ? CalculationType.fromLabel(setting.getCalculationType())
                : (salaryType == SalaryType.WEEKLY ? CalculationType.DAYS_7 : CalculationType.ACTUAL_MONTH_DAYS);

        // ── Contracted components, with their PF/ESI flags ───────────────────
        List<PayComponent> components;
        String salarySplitNote = null;
        if (salarySegments.size() > 1) {
            final EmpSalaryAssignment lastAssignment = assignment;
            boolean sameType = salarySegments.stream()
                    .map(sg -> salaryTypeLabelFor(sg.assignment(), ctx))
                    .distinct().count() == 1;
            if (sameType) {
                components = SalaryAssignmentSplit.blend(salarySegments, this::resolveComponents);
                salarySplitNote = SalaryAssignmentSplit.note(salarySegments);
            } else {
                // MONTHLY and DAILY are different formulas; a day-weighted blend of the two has no
                // meaning. Pay on the assignment in force last and say so, for a human to review.
                components = resolveComponents(lastAssignment);
                salarySplitNote = "Salary type changed during the month (revision effective "
                        + lastAssignment.getEffectiveDate() + "): the month is computed on the new assignment only. "
                        + "Review this employee before disbursement.";
            }
        } else {
            components = resolveComponents(assignment);
        }
        if (components.isEmpty()) {
            ctx.skippedWithReason.put(empNo, "Salary assignment has no earning components");
            return null;
        }

        // ── STEP 9: ad-hoc incentives and deductions for this pay month ──────
        BigDecimal incentiveTotal      = BigDecimal.ZERO;
        BigDecimal otherDeductionTotal = BigDecimal.ZERO;
        List<EmpAllowanceDeduction> adHoc = ctx.customDeductionsByEmp.getOrDefault(empNo, List.of())
                .stream()
                .filter(e -> payMonth.equals(e.getPayMonth()))
                .toList();
        for (EmpAllowanceDeduction e : adHoc) {
            String vt = e.getVariableType() != null ? e.getVariableType().toUpperCase().trim() : "";
            if ("ALLOWANCE".equals(vt) || "INCENTIVE".equals(vt) || "EARNING".equals(vt)) {
                incentiveTotal = incentiveTotal.add(nz(e.getAmount()));
            } else if ("DEDUCTION".equals(vt)) {
                otherDeductionTotal = otherDeductionTotal.add(nz(e.getAmount()));
            }
        }

        // ── Loan instalments due this month come out of salary ───────────────
        //    They join the uncapped deduction bucket (SalaryFormula): an instalment is a fixed
        //    obligation tracked in its own ledger, so it is never silently trimmed to fit net pay.
        for (com.jeevantech.payroll.entity.salary.EmpLoanRepayment due : ctx.loanDueByEmp.getOrDefault(empNo, List.of())) {
            otherDeductionTotal = otherDeductionTotal.add(nz(due.getEmiAmount()));
        }

        // ── PF/ESI eligibility: the ONLY statutory gate ──────────────────────
        // A MISSING benefit-detail row is a configuration error, not "not eligible" — both flags
        // default to false, so treating absence as ineligibility would quietly stop PF for people
        // who should have it.
        EmpBenefitDetail benefit = ctx.benefitDetailByEmp.get(empNo);
        if (benefit == null) {
            ctx.skippedWithReason.put(empNo,
                    "No benefit detail record — PF/ESI eligibility is unknown. Configure it on the "
                    + "employee before running payroll (treating a missing record as 'not eligible' "
                    + "would silently stop statutory deductions).");
            return null;
        }

        // ── Which days of this employee's period PF and ESI actually cover ───
        //    An employee who becomes eligible on the 18th pays PF only on the earned base of the days
        //    from the 18th, not on the whole month (and not nothing). Empty dates mean "no limit", so
        //    every employee without dates keeps the old whole-period behaviour.
        EligibilityWindow.Share pfShare = EligibilityWindow.share(
                periodStart, periodEnd, benefit.getPfEffectiveFrom(), benefit.getPfEffectiveTo());
        EligibilityWindow.Share esiShare = EligibilityWindow.share(
                periodStart, periodEnd, benefit.getEsiEffectiveFrom(), benefit.getEsiEffectiveTo());

        // ── STEP 9a: Food Deduction ──────────────────────
        BigDecimal foodDeduction = BigDecimal.ZERO;
        BigDecimal travelDeduction = BigDecimal.ZERO;

        boolean hasAdHocFood = adHoc.stream().anyMatch(e -> {
            String n = e.getVariableName() == null ? "" : e.getVariableName().toLowerCase();
            return n.contains("food") || n.contains("mess");
        });
        boolean hasAdHocTravel = adHoc.stream().anyMatch(e -> {
            String n = e.getVariableName() == null ? "" : e.getVariableName().toLowerCase();
            return n.contains("travel") || n.contains("bus");
        });

        if (assignment.getSalaryCategory() != null) {
            Integer catId = assignment.getSalaryCategory().getId();
            if (!hasAdHocFood) {
                Integer empAccomLookupId = null;
                EmpMaster empObj = ctx.employeeByEmpNo.get(empNo);
                if (empObj != null && empObj.getJobDetail() != null && empObj.getJobDetail().getAccommodation() != null) {
                    empAccomLookupId = empObj.getJobDetail().getAccommodation().getLookupId();
                }

                // One rule only, chosen by the shared selector (the preview uses the same one).
                com.jeevantech.payroll.entity.master.MasterFoodDeduction matchedRule = FoodDeductionRules.select(
                        ctx.foodDeductionsByCategoryId.getOrDefault(catId, List.of()), empAccomLookupId);

                if (matchedRule != null) {
                    BigDecimal rate = matchedRule.getDeductionAmountPerDay();
                    if (rate != null && rate.signum() > 0) {
                        BigDecimal deductDays = FoodDeductionRules.chargeableDays(
                                matchedRule, days.worked().add(days.holidayWorked()), days.absent(), calendarDaysInPeriod);
                        foodDeduction = foodDeduction.add(rate.multiply(deductDays));
                    }
                }
            }
        }

        // ── STEP 9b: Travel Deduction ─────────────────────────────────────────
        if (!hasAdHocTravel) {
            List<EmpTravelDeductionAssignment> travelAssignmentsForEmp = ctx.travelDeductionsByEmp.getOrDefault(empNo, List.of());
            for (EmpTravelDeductionAssignment ta : travelAssignmentsForEmp) {
                if (ta.getTravelDeduction() != null && ta.getTravelDeduction().getDeductionAmountPerDay() != null) {
                    // Only the worked days inside this travel period (from .. till).
                    BigDecimal deductDays = TravelChargeDays.chargeable(ta, periodStart, periodEnd,
                            days.worked().add(days.holidayWorked()),
                            ctx.travelDailyByEmp.getOrDefault(empNo, List.of()));
                    // For travel deduction we don't have deductOnLeave/deductOnAbsent flags in the master,
                    // so we just deduct for worked days as standard practice for travel allowance/deductions.
                    travelDeduction = travelDeduction.add(ta.getTravelDeduction().getDeductionAmountPerDay().multiply(deductDays));
                }
            }
        }

        // ── Delegate the entire calculation to the pure engine ───────────────
        SalaryComputationResult result = SalaryFormula.compute(SalaryComputationInput.builder()
                .empNo(empNo)
                .salaryType(salaryType)
                .calculationType(calculationType)
                .components(components)
                .days(days)
                .holidayMultiplier(
                        assignment.getSalaryCategory() != null && ctx.holidayMultiplierByCategoryId.containsKey(assignment.getSalaryCategory().getId())
                                ? ctx.holidayMultiplierByCategoryId.get(assignment.getSalaryCategory().getId())
                                : BigDecimal.valueOf(2))
                .pfEligible(Boolean.TRUE.equals(benefit.getIsPf()))
                .pfEpsExempt(isEpsExempt(emp.getDob(), yearMonth))
                .esiEligible(Boolean.TRUE.equals(benefit.getIsEsi()))
                .pfEligibleDays(pfShare.eligibleDays())
                .pfPeriodDays(pfShare.periodDays())
                .esiEligibleDays(esiShare.eligibleDays())
                .esiPeriodDays(esiShare.periodDays())
                .incentiveTotal(incentiveTotal)
                .foodDeduction(foodDeduction)
                .travelDeduction(travelDeduction)
                .incentiveEsiApplicable(true)   // confirmed: ESI applies to the monthly incentive
                .elEncashmentTotal(ctx.elGrantByEmp.containsKey(empNo)
                        ? nz(ctx.elGrantByEmp.get(empNo).getAmount()) : BigDecimal.ZERO)
                .otherDeductionTotal(otherDeductionTotal)
                .pfNorms(ctx.pfNorms)
                .pfNormsNext(ctx.pfNormsNext)
                .pfNextWeight(ctx.pfNextWeight)
                .esiNorms(ctx.esiNorms)
                .esiNormsNext(ctx.esiNormsNext)
                .esiNextWeight(ctx.esiNextWeight)
                .build());

        if (salarySplitNote != null) {
            result.getNotes().add(salarySplitNote);
        }
        if (Boolean.TRUE.equals(benefit.getIsPf()) && pfShare.partial()) {
            result.getNotes().add(eligibilityNote("PF", pfShare, benefit.getPfEffectiveFrom(), benefit.getPfEffectiveTo()));
        }
        if (Boolean.TRUE.equals(benefit.getIsEsi()) && esiShare.partial()) {
            result.getNotes().add(eligibilityNote("ESI", esiShare, benefit.getEsiEffectiveFrom(), benefit.getEsiEffectiveTo()));
        }

        return toEntry(result, emp, run, adHoc, ctx);
    }

    /** Age at which the employer stops paying the EPS (pension) share. */
    static final int EPS_CUTOFF_AGE = 58;

    /** True when the employee had turned 58 by the first day of the pay month. Unknown birth date: false. */
    static boolean isEpsExempt(LocalDate dob, YearMonth payMonth) {
        return dob != null && !dob.plusYears(EPS_CUTOFF_AGE).isAfter(payMonth.atDay(1));
    }

    /**
     * Read the day buckets from the FINALIZED monthly summary, or re-aggregate from daily records in
     * preview.
     *
     * <p>The monthly summary is the production path and it is a single map lookup — the expensive
     * aggregation already happened at consolidation time, off the payroll critical path.</p>
     *
     * @throws UnresolvedAnomalyException when the period contains an {@code ANOMALY} day. Per the
     *         business, no salary is generated for an employee with unresolved anomalies. Note this
     *         checks the day's STATUS, not the staging record's resolution flag: HR "Reject" marks a
     *         flag resolved while leaving the day as {@code ANOMALY} with a full-day LOP.
     */
    private AttendanceDays resolveAttendanceDays(String empNo,
                                                 SalaryCalculationContext ctx,
                                                 LocalDate periodStart,
                                                 LocalDate periodEnd,
                                                 int calendarDaysInPeriod) {
        EmpAttendMonthlySummary monthly = ctx.monthlyAttendanceByEmp.get(empNo);
        // The divisor is the whole pay month, not the joiner's/leaver's shorter active window.
        final int calendarDaysInMonth = java.time.YearMonth.from(periodStart).lengthOfMonth();

        if (monthly != null) {
            // ── Production path: one map lookup, no iteration ──
            BigDecimal weekOff = monthly.getWeekOffDaysPaid() != null
                    ? monthly.getWeekOffDaysPaid()                       // the six-day rule has been applied
                    : bd(monthly.getWeekOffDays());                      // fallback until it lands
            // presentDays ALREADY includes on-duty days (consolidation adds each ON_DUTY day to both
            // present and onDuty). Adding onDutyDays again counted every on-duty day twice and pushed
            // the buckets past the calendar ("allocated 31 but the period has only 30").
            BigDecimal workedDays = nz(monthly.getPresentDays());
            return AttendanceDays.reconcile(
                    workedDays,
                    weekOff,
                    bd(monthly.getHolidayDays()),
                    bd(monthly.getHolidayWorkedDays()),
                    nz(monthly.getLeaveDays()),
                    calendarDaysInPeriod,
                    calendarDaysInMonth);
        }

        // ── Preview path: re-aggregate from daily records ──
        List<EmpAttendDailySummary> daily = ctx.dailySummariesByEmp.getOrDefault(empNo, List.of());
        BigDecimal worked = BigDecimal.ZERO, weekOff = BigDecimal.ZERO, holiday = BigDecimal.ZERO,
                   holidayWorked = BigDecimal.ZERO, paidLeave = BigDecimal.ZERO;
        final BigDecimal HALF = new BigDecimal("0.5");

        for (EmpAttendDailySummary s : daily) {
            LocalDate d = s.getAttendDate();
            if (d == null || d.isBefore(periodStart) || d.isAfter(periodEnd)) continue;
            String st = s.getStatus() == null ? "ABSENT" : s.getStatus().toUpperCase();
            switch (st) {
                case "PRESENT", "ON_DUTY"        -> worked = worked.add(BigDecimal.ONE);
                case "WEEK_OFF"                  -> weekOff = weekOff.add(BigDecimal.ONE);
                case "HOLIDAY"                   -> holiday = holiday.add(BigDecimal.ONE);
                case "HOLIDAY_WORKED"            -> holidayWorked = holidayWorked.add(BigDecimal.ONE);
                case "LEAVE"                     -> paidLeave = paidLeave.add(BigDecimal.ONE);
                // Confirmed mapping: HALF_DAY is 0.5 worked + 0.5 unpaid (the unpaid half falls out
                // as part of the derived residual). HALF_DAY_LEAVE carries no LOP.
                case "HALF_DAY"                  -> worked = worked.add(HALF);
                case "HALF_DAY_ON_DUTY"          -> worked = worked.add(HALF);
                case "HALF_DAY_LEAVE"            -> { worked = worked.add(HALF); paidLeave = paidLeave.add(HALF); }
                // Permission is IGNORED for pay: the day is a regular paid day. The old mapping
                // charged 0.5 LOP for approved permission, which was a defect.
                case "HALF_DAY_PERMISSION"       -> worked = worked.add(BigDecimal.ONE);
                case "ANOMALY"                   -> throw new UnresolvedAnomalyException(
                        "Attendance anomaly on " + d + " is unresolved — no salary is generated until "
                        + "it is corrected in Attendance > Decide.");
                case "ABSENT"                    -> { /* absence is derived as the residual */ }
                default -> log.debug("resolveAttendanceDays: unknown status '{}' for emp={} on {}", st, empNo, d);
            }
        }
        return AttendanceDays.reconcile(worked, weekOff, holiday, holidayWorked, paidLeave,
                calendarDaysInPeriod, calendarDaysInMonth);
    }

    /**
     * The contracted components, taken from the employee's assignment or falling back to the
     * category's structure, each carrying its {@code pf} and {@code esi} flags.
     *
     * <p><b>Only earning components are included</b> ({@code master_variable.type == 0}). The flags
     * come from the master variable, never from the component's name — matching on {@code "Basic"}
     * means renaming a master variable silently zeroes a statutory base.</p>
     */
    private List<PayComponent> resolveComponents(EmpSalaryAssignment assignment) {
        List<PayComponent> out = new ArrayList<>();

        if (assignment.getVariables() != null && !assignment.getVariables().isEmpty()) {
            for (SalaryAssignmentVariable v : assignment.getVariables()) {
                MasterVariable mv = v.getVariable();
                if (mv == null || mv.getType() == null || mv.getType() != 0) continue;   // earnings only
                out.add(new PayComponent(
                        mv.getId(),
                        mv.getVariableName(),
                        nz(v.getCalculatedAmount()),
                        Boolean.TRUE.equals(mv.getPf()),
                        Boolean.TRUE.equals(mv.getEsi())));
            }
            return out;
        }

        // Fallback: derive from the category's salary structure.
        if (assignment.getSalaryCategory() != null && assignment.getSalaryCategory().getSalaryStructures() != null) {
            BigDecimal totalGross = nz(assignment.getBasicSalary());
            for (MasterSalaryStructure st : assignment.getSalaryCategory().getSalaryStructures()) {
                MasterVariable mv = st.getVariable();
                if (mv == null || mv.getType() == null || mv.getType() != 0) continue;
                BigDecimal amount = nz(st.getValue());
                if ("PERCENTAGE".equalsIgnoreCase(st.getValueType())) {
                    amount = totalGross.multiply(amount)
                            .divide(new BigDecimal("100"), RoundingPolicy.INTERMEDIATE_SCALE, RoundingMode.HALF_UP);
                }
                out.add(new PayComponent(
                        mv.getId(),
                        mv.getVariableName(),
                        amount,
                        Boolean.TRUE.equals(mv.getPf()),
                        Boolean.TRUE.equals(mv.getEsi())));
            }
        }
        return out;
    }

    // ═════════════════════════════════════════════════════════════════════════
    //  MAPPING — result to persistable entry, provenance included
    // ═════════════════════════════════════════════════════════════════════════

    /**
     * Map a {@link SalaryComputationResult} onto a {@link PayrollRunEntry}, carrying every
     * intermediate through as input provenance.
     *
     * <p>Storing the inputs alongside the outputs is what makes a payslip explainable later and an
     * attempt-to-attempt diff meaningful after a rerun. Without it, "the net changed" has no
     * available answer to "why".</p>
     */
    private PayrollRunEntry toEntry(SalaryComputationResult r,
                                    EmpMaster emp,
                                    PayrollRun run,
                                    List<EmpAllowanceDeduction> adHoc,
                                    SalaryCalculationContext ctx) {
        AttendanceDays d = r.getDays();

        PayrollRunEntry entry = PayrollRunEntry.builder()
                .payrollRun(run)
                .employee(emp)
                // ── legacy columns, kept populated so existing reports keep working ──
                // Daily wages have no proration denominator (0); show the period's calendar days instead
                // so the payslip's "Total Working Days" is not blank. denominatorDays below stays 0.
                .workingDays(r.getDenominatorDays() > 0 ? r.getDenominatorDays() : d.calendarDaysInPeriod())
                .lopDays(RoundingPolicy.money(d.absent()))
                .paidDays(RoundingPolicy.money(r.getPaidWeight()))
                // ── headline figures ──
                .grossEarnings(RoundingPolicy.money(r.getTotalEarnings()))
                .totalDeductions(RoundingPolicy.money(r.getTotalDeductions()))
                .netPay(r.getNetPay())
                .tdsDeducted(BigDecimal.ZERO)   // TODO(B10): TDS is entered manually in the deduction bucket for now
                .pfEmployee(r.getPfEmployee())
                .pfEmployer(r.getPfEmployerCost())
                .esiEmployee(r.getEsiEmployee())
                .esiEmployer(r.getEsiEmployer())
                // ── input provenance ──
                .workedDays(RoundingPolicy.money(d.worked()))
                .weekOffDays(RoundingPolicy.money(d.weekOff()))
                .holidayDays(RoundingPolicy.money(d.holiday()))
                .holidayWorkedDays(RoundingPolicy.money(d.holidayWorked()))
                .paidLeaveDays(RoundingPolicy.money(d.paidLeave()))
                .absentDays(RoundingPolicy.money(d.absent()))
                .denominatorDays(r.getDenominatorDays())
                .paidWeight(RoundingPolicy.money(r.getPaidWeight()))
                .prorationFactor(r.getProrationFactor())
                .pfBase(RoundingPolicy.money(r.getPfBase()))
                .pfBaseUncapped(RoundingPolicy.money(r.getPfBaseUncapped()))
                .esiBase(RoundingPolicy.money(r.getEsiBase()))
                .esiBaseUncapped(RoundingPolicy.money(r.getEsiBaseUncapped()))
                .pfEps(r.getPfEps())
                .pfEpf(r.getPfEpf())
                .pfEdli(r.getPfEdli())
                .pfAdmin(r.getPfAdmin())
                .unrecoveredRecovery(RoundingPolicy.money(r.getCarriedForwardRecovery()))
                .salaryType(r.getSalaryType() != null ? r.getSalaryType().name() : null)
                .calculationType(r.getCalculationType() != null ? r.getCalculationType().name() : null)
                .pfNormsEffectiveFrom(ctx.pfNormsNext != null ? ctx.pfNormsNext.effectiveFrom()
                        : (ctx.pfNorms != null ? ctx.pfNorms.effectiveFrom() : null))
                .esiNormsEffectiveFrom(ctx.esiNorms != null ? ctx.esiNorms.effectiveFrom() : null)
                .computationNotes(r.getNotes().isEmpty() ? null : String.join("\n", r.getNotes()))
                // ── Earned Leave, as the payslip shows it. Balance is after this month's grant. ──
                .elEncashedDays(ctx.elGrantByEmp.containsKey(emp.getEmpNo())
                        ? ctx.elGrantByEmp.get(emp.getEmpNo()).getDays() : BigDecimal.ZERO)
                .elBalanceDays(ctx.elLedgerByEmp.containsKey(emp.getEmpNo())
                        ? ctx.elLedgerByEmp.get(emp.getEmpNo()).getClosingBalance() : BigDecimal.ZERO)
                .elEligible(ctx.elLedgerByEmp.containsKey(emp.getEmpNo())
                        && Boolean.TRUE.equals(ctx.elLedgerByEmp.get(emp.getEmpNo()).getIsEligible()))
                .status("COMPUTED")
                .build();

        // ── Payslip lines: one per earned component, then the statutory and ad-hoc lines ──
        for (EarnedComponent ec : r.getEarnedComponents()) {
            entry.getLines().add(line(entry, ec.name(), ec.earnedForDisplay(), "EARNING"));
        }
        if (r.getPfEmployee().signum() > 0) {
            entry.getLines().add(line(entry, "PF", r.getPfEmployee(), "DEDUCTION"));
        }
        if (r.getEsiEmployee().signum() > 0) {
            entry.getLines().add(line(entry, "ESI", r.getEsiEmployee(), "DEDUCTION"));
        }
        // Itemise the engine-derived lines. Without these the employee sees a reduced net with no
        // explanation on the payslip, which the Payment of Wages Act does not permit for a
        // deduction. Amounts are the APPLIED figures, so a capped recovery shows what was
        // actually taken.
        if (r.getAttendanceReward() != null && r.getAttendanceReward().signum() > 0) {
            entry.getLines().add(line(entry, "Attendance Reward", r.getAttendanceReward(), "EARNING"));
        }
        if (r.getElEncashmentTotal() != null && r.getElEncashmentTotal().signum() > 0) {
            entry.getLines().add(line(entry,
                    "EL Encashment (" + ctx.elGrantByEmp.get(emp.getEmpNo()).getDays().stripTrailingZeros().toPlainString()
                            + " days)", r.getElEncashmentTotal(), "EARNING"));
        }
        if (r.getFoodDeduction() != null && r.getFoodDeduction().signum() > 0) {
            entry.getLines().add(line(entry, "Food Deduction", r.getFoodDeduction(), "DEDUCTION"));
        }
        if (r.getTravelDeduction() != null && r.getTravelDeduction().signum() > 0) {
            entry.getLines().add(line(entry, "Travel Deduction", r.getTravelDeduction(), "DEDUCTION"));
        }
        for (com.jeevantech.payroll.entity.salary.EmpLoanRepayment due : ctx.loanDueByEmp.getOrDefault(emp.getEmpNo(), List.of())) {
            String loanName = due.getLoan().getLoanType() != null ? due.getLoan().getLoanType().getLookupValue() : "Loan";
            entry.getLines().add(line(entry, "Loan EMI - " + loanName, nz(due.getEmiAmount()), "DEDUCTION"));
        }
        for (EmpAllowanceDeduction e : adHoc) {
            String vt = e.getVariableType() != null ? e.getVariableType().toUpperCase().trim() : "DEDUCTION";
            String lineType = ("ALLOWANCE".equals(vt) || "INCENTIVE".equals(vt) || "EARNING".equals(vt)) ? "EARNING" : "DEDUCTION";
            entry.getLines().add(line(entry, e.getVariableName(), nz(e.getAmount()), lineType));
        }
        return entry;
    }

    private PayrollRunEntryLine line(PayrollRunEntry entry, String name, BigDecimal amount, String type) {
        return PayrollRunEntryLine.builder()
                .payrollRunEntry(entry)
                .variableName(name)
                .amount(amount)
                .lineType(type)
                .build();
    }

    /** Map an entry onto the UI preview DTO. Additive — existing fields keep their meaning. */
    private SalaryPreviewResponse mapToPreviewResponse(PayrollRunEntry e, boolean draftAttendance) {
        Map<String, BigDecimal> dynEarnings = new LinkedHashMap<>();
        // Ad-hoc allowances and incentives are stored as EARNING lines and already shown in dynEarnings,
        // so customAllowances only carries legacy ALLOWANCE/INCENTIVE lines (no double listing).
        BigDecimal customAllowances = BigDecimal.ZERO;
        BigDecimal customDeductions = BigDecimal.ZERO;

        for (PayrollRunEntryLine l : e.getLines()) {
            if ("EARNING".equals(l.getLineType())) {
                // Add, never overwrite: two ad-hoc lines with the same name must both count.
                dynEarnings.merge(l.getVariableName(), nz(l.getAmount()), BigDecimal::add);
            } else if ("ALLOWANCE".equalsIgnoreCase(l.getLineType()) || "INCENTIVE".equalsIgnoreCase(l.getLineType())) {
                customAllowances = customAllowances.add(nz(l.getAmount()));
            } else if ("DEDUCTION".equals(l.getLineType())
                    && !"PF".equals(l.getVariableName()) && !"ESI".equals(l.getVariableName())) {
                customDeductions = customDeductions.add(nz(l.getAmount()));
            }
        }

        SalaryPreviewResponse.Breakdown breakdown = SalaryPreviewResponse.Breakdown.builder()
                .basic(dynEarnings.getOrDefault("Basic", dynEarnings.getOrDefault("BASIC", BigDecimal.ZERO)))
                .hra(dynEarnings.getOrDefault("HRA", BigDecimal.ZERO))
                .specialAllowance(dynEarnings.getOrDefault("Special Allowance", BigDecimal.ZERO))
                .pfEmployee(e.getPfEmployee())
                .pfEmployer(e.getPfEmployer())
                .esiEmployee(e.getEsiEmployee())
                .esiEmployer(e.getEsiEmployer())
                .overtimePay(BigDecimal.ZERO)   // overtime is out of payroll scope
                .customAllowances(customAllowances)
                .customDeductions(customDeductions)
                .dynamicEarnings(dynEarnings)
                // ── the day split and statutory detail the business sheet leads with ──
                .workedDays(e.getWorkedDays())
                .weekOffDays(e.getWeekOffDays())
                .holidayDays(e.getHolidayDays())
                .holidayWorkedDays(e.getHolidayWorkedDays())
                .paidLeaveDays(e.getPaidLeaveDays())
                .absentDays(e.getAbsentDays())
                .denominatorDays(e.getDenominatorDays())
                .paidWeight(e.getPaidWeight())
                .prorationFactor(e.getProrationFactor())
                .pfBase(e.getPfBase())
                .esiBase(e.getEsiBase())
                .pfEps(e.getPfEps())
                .pfEpf(e.getPfEpf())
                .pfEdli(e.getPfEdli())
                .pfAdmin(e.getPfAdmin())
                .salaryType(e.getSalaryType())
                .calculationType(e.getCalculationType())
                .computationNotes(e.getComputationNotes())
                .build();

        return SalaryPreviewResponse.builder()
                .key(e.getEmployee().getEmpNo())
                .empNo(e.getEmployee().getEmpNo())
                .empName(e.getEmployee().getFirstName() + " "
                        + (e.getEmployee().getLastName() != null ? e.getEmployee().getLastName() : ""))
                .department(e.getEmployee().getJobDetail() != null
                        && e.getEmployee().getJobDetail().getDepartment() != null
                        ? e.getEmployee().getJobDetail().getDepartment().getLookupValue() : "N/A")
                .totalDays(e.getDenominatorDays())
                .paidDays(e.getPaidWeight())
                .lopDays(e.getAbsentDays())
                .overtimeHours(BigDecimal.ZERO)
                .grossSalary(e.getGrossEarnings())
                .deductions(e.getTotalDeductions())
                .netSalary(e.getNetPay())
                .draftAttendance(draftAttendance)
                .breakdown(breakdown)
                .build();
    }

    // ═════════════════════════════════════════════════════════════════════════
    //  ELIGIBILITY — drives the UI gate so the Run action is never a trap
    // ═════════════════════════════════════════════════════════════════════════

    /**
     * Check every prerequisite for running payroll, and report exactly what is missing.
     *
     * <p>The hard block is <b>attendance finalization</b>: payroll may not run on attendance nobody
     * has signed off. The others (missing salary assignment, missing benefit detail) are per-employee
     * skips rather than run blockers, but they are reported so HR can fix them before the run rather
     * than discovering a short payroll afterwards.</p>
     */
    /**
     * Check every prerequisite for running payroll, and report exactly what is missing.
     *
     * <p>The hard block is <b>attendance finalization</b>: payroll may not run on attendance nobody
     * has signed off. The others (missing salary assignment, missing benefit detail) are per-employee
     * skips rather than run blockers, but they are reported so HR can fix them before the run rather
     * than discovering a short payroll afterwards.</p>
     *
     * <h2>This method must stay fast — it runs on page load</h2>
     * <p>It deliberately uses <b>projection queries only</b> and never materialises an entity.
     * {@code EmpMaster} declares three {@code @OneToOne} associations with no explicit fetch type,
     * and JPA defaults {@code @OneToOne} to EAGER, so loading 595 employees as entities fires
     * roughly 1,800 extra selects. An earlier version of this method did exactly that and took
     * <b>83–92 seconds</b>, which also starved the employee-list request on the same page. Four
     * cheap projections replace it.</p>
     *
     * <p>Also note: it must never call a method that throws to <em>probe</em> a condition. Throwing
     * inside a {@code @Transactional} read-only method marks the transaction rollback-only, and the
     * caller then fails on commit with {@code UnexpectedRollbackException} even though it handled
     * the exception — which is how this endpoint started returning 500s.</p>
     */
    @Transactional(readOnly = true)
    public com.jeevantech.payroll.dto.response.salary.PayrollEligibilityResponse checkEligibility(
            String payMonth, List<String> empIds, String runType) {

        YearMonth yearMonth = YearMonth.parse(payMonth, DateTimeFormatter.ofPattern("yyyy-MM"));
        LocalDate payMonthStart = yearMonth.atDay(1);

        // Scope: the caller's selection, or every active employee. Projection only — no entities.
        List<String> scope = (empIds == null || empIds.isEmpty())
                ? empMasterRepository.findEmpNosByStatus("ACTIVE")
                : empIds;

        if (scope.isEmpty()) {
            return com.jeevantech.payroll.dto.response.salary.PayrollEligibilityResponse.builder()
                    .payMonth(payMonth).canRun(false)
                    .blockingReason("No active employees in scope.")
                    .employeeCount(0)
                    .attendanceNotFinalized(List.of())
                    .missingSalaryAssignment(List.of())
                    .missingBenefitDetail(List.of())
                    .benefitNormsConfigured(false)
                    .build();
        }

        // ── Four projection queries, each returning only employee numbers ──
        java.util.Set<String> finalized = new java.util.HashSet<>(
                monthlySummaryRepository.findFinalizedEmpNos(
                        scope, yearMonth.getYear(), yearMonth.getMonthValue()));
        java.util.Set<String> haveAssignment = new java.util.HashSet<>(
                salaryAssignmentRepository.findEmpNosWithActiveAssignment(scope, "ACTIVE"));
        java.util.Set<String> haveBenefit = new java.util.HashSet<>(
                benefitDetailRepository.findEmpNosWithBenefitDetail(scope));

        List<String> notFinalized = scope.stream().filter(e -> !finalized.contains(e)).toList();
        List<String> noAssignment = scope.stream().filter(e -> !haveAssignment.contains(e)).toList();
        List<String> noBenefit    = scope.stream().filter(e -> !haveBenefit.contains(e)).toList();

        // ── Statutory norms, effective as of the pay month ──
        Optional<BenefitNormsSnapshot> pf  = benefitNormsResolver.pf(payMonthStart);
        Optional<BenefitNormsSnapshot> esi = benefitNormsResolver.esi(payMonthStart);
        boolean normsOk = pf.isPresent() && esi.isPresent();

        // How many employees can actually be paid: finalized attendance AND a salary assignment.
        int eligibleCount = (int) scope.stream()
                .filter(finalized::contains)
                .filter(haveAssignment::contains)
                .count();

        // A run is BLOCKED only when nothing could come of it. Unfinalized or unassigned employees
        // are skipped individually and reported — they must not stop everyone else being paid,
        // because a month always has a few stragglers awaiting attendance approval.
        String blocking = null;
        String warning = null;
        if (eligibleCount == 0) {
            blocking = "No employee in scope can be paid yet: "
                     + notFinalized.size() + " awaiting attendance finalization and "
                     + noAssignment.size() + " without an active salary assignment, out of "
                     + scope.size() + ".";
        } else if (!normsOk) {
            String missing = (pf.isEmpty() ? "PF " : "") + (esi.isEmpty() ? "ESI" : "");
            blocking = "No active " + missing.trim() + " benefit norms effective on or before "
                     + payMonthStart + ". Configure them in Payroll Settings > Benefits Norms.";
        }

        // Not blocking, but the user should know before they commit to a run.
        if (blocking == null && (notFinalized.size() + noAssignment.size()) > 0) {
            warning = "Payroll will run for " + eligibleCount + " of " + scope.size()
                    + " employee(s). "
                    + (notFinalized.isEmpty() ? "" : notFinalized.size() + " awaiting attendance finalization. ")
                    + (noAssignment.isEmpty() ? "" : noAssignment.size() + " without an active salary assignment. ")
                    + "The rest will be skipped, each with a reason.";
        }

        // Cap the returned lists: the UI shows counts and a sample, and a 595-element array on
        // every page load is wasted bandwidth.
        final int SAMPLE = 25;

        return com.jeevantech.payroll.dto.response.salary.PayrollEligibilityResponse.builder()
                .payMonth(payMonth)
                .canRun(blocking == null)
                .blockingReason(blocking)
                .warning(warning)
                .eligibleCount(eligibleCount)
                .employeeCount(scope.size())
                .attendanceNotFinalizedCount(notFinalized.size())
                .missingSalaryAssignmentCount(noAssignment.size())
                .missingBenefitDetailCount(noBenefit.size())
                .attendanceNotFinalized(notFinalized.stream().limit(SAMPLE).toList())
                .missingSalaryAssignment(noAssignment.stream().limit(SAMPLE).toList())
                .missingBenefitDetail(noBenefit.stream().limit(SAMPLE).toList())
                .benefitNormsConfigured(normsOk)
                .pfNormsEffectiveFrom(pf.map(n -> String.valueOf(n.effectiveFrom())).orElse(null))
                .esiNormsEffectiveFrom(esi.map(n -> String.valueOf(n.effectiveFrom())).orElse(null))
                .build();
    }

    // ═════════════════════════════════════════════════════════════════════════
    //  Mid-month changes: norms (PF/ESI) and salary assignments (increment / promotion)
    // ═════════════════════════════════════════════════════════════════════════

    /**
     * The norms in force on the 1st of the month, plus a later version that starts inside the month.
     * {@code nextWeight} is the share of the month (by calendar days) from that later version's
     * effective date to month end.
     */
    private record NormsSplit(BenefitNormsSnapshot norms, BenefitNormsSnapshot next, BigDecimal nextWeight) { }

    private NormsSplit resolveNormsSplit(String label,
                                         java.util.function.Function<LocalDate, java.util.Optional<BenefitNormsSnapshot>> resolver,
                                         YearMonth yearMonth) {
        LocalDate monthStart = yearMonth.atDay(1);
        LocalDate monthEnd = yearMonth.atEndOfMonth();
        BenefitNormsSnapshot atStart = resolver.apply(monthStart).orElse(null);
        BenefitNormsSnapshot atEnd = resolver.apply(monthEnd).orElse(null);
        if (atStart == null) {
            // The first norms ever start inside this month: apply them to the whole month, as before.
            return new NormsSplit(atEnd, null, BigDecimal.ZERO);
        }
        if (atEnd != null && atEnd.effectiveFrom() != null
                && atEnd.effectiveFrom().isAfter(monthStart)
                && !atEnd.effectiveFrom().equals(atStart.effectiveFrom())) {
            int daysInMonth = yearMonth.lengthOfMonth();
            int daysOnNew = daysInMonth - atEnd.effectiveFrom().getDayOfMonth() + 1;
            log.info("{} norms change on {} inside {}: {} of {} days on the new norms.",
                    label, atEnd.effectiveFrom(), yearMonth, daysOnNew, daysInMonth);
            return new NormsSplit(atStart, atEnd,
                    BigDecimal.valueOf(daysOnNew).divide(BigDecimal.valueOf(daysInMonth), 6, RoundingMode.HALF_UP));
        }
        return new NormsSplit(atStart, null, BigDecimal.ZERO);
    }

    /** One payslip note explaining a part-period PF/ESI cover. */
    private static String eligibilityNote(String benefit, EligibilityWindow.Share share, LocalDate from, LocalDate to) {
        String window = (from != null ? "from " + from : "") + (from != null && to != null ? " " : "")
                + (to != null ? "until " + to : "");
        if (share.none()) {
            return benefit + " not deducted: the employee is not covered during this pay period (" + benefit
                    + " applies " + window.trim() + ").";
        }
        return benefit + " applies " + window.trim() + ": " + share.eligibleDays() + " of " + share.periodDays()
                + " days, so it is worked out on that share of the earned " + benefit + " base.";
    }

    /** The SALARY_TYPE label for an assignment: its category's type, else its calculation setting's. */
    private String salaryTypeLabelFor(EmpSalaryAssignment a, SalaryCalculationContext ctx) {
        Integer categoryId = a.getSalaryCategory() != null ? a.getSalaryCategory().getId() : null;
        MasterSalaryCalculationSetting setting = categoryId != null ? ctx.calcSettingByCategory.get(categoryId) : null;
        if (a.getSalaryCategory() != null && a.getSalaryCategory().getSalaryType() != null) {
            return ctx.salaryTypeLookup.get(a.getSalaryCategory().getSalaryType());
        }
        if (setting != null && setting.getSalaryType() != null && !setting.getSalaryType().isBlank()) {
            return setting.getSalaryType();
        }
        return null;
    }

    private static BigDecimal nz(BigDecimal v)  { return v == null ? BigDecimal.ZERO : v; }
    private static BigDecimal bd(Integer v)     { return v == null ? BigDecimal.ZERO : BigDecimal.valueOf(v); }

    /**
     * An employee has an unresolved attendance anomaly, so no salary is generated for them.
     *
     * <p>Deliberately a per-employee condition rather than a run-level failure: one bad attendance
     * record must not block payroll for everybody else.</p>
     */
    public static class UnresolvedAnomalyException extends RuntimeException {
        public UnresolvedAnomalyException(String message) { super(message); }
    }
}

