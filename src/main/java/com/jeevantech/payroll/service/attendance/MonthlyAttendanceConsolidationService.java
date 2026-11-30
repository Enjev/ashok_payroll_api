package com.jeevantech.payroll.service.attendance;

import com.jeevantech.payroll.dto.response.tams.AttendanceMonthlySummaryResponse;
import com.jeevantech.payroll.entity.employee.EmpJobDetail;
import com.jeevantech.payroll.entity.employee.EmpMaster;
import com.jeevantech.payroll.entity.master.MasterBranch;
import com.jeevantech.payroll.entity.salary.PayrollRun;
import com.jeevantech.payroll.entity.tams.EmpAttendDailySummary;
import com.jeevantech.payroll.entity.tams.EmpAttendMonthlySummary;
import com.jeevantech.payroll.exception.ResourceNotFoundException;
import com.jeevantech.payroll.exception.ValidationException;
import com.jeevantech.payroll.entity.master.MasterHoliday;
import com.jeevantech.payroll.repository.employee.EmpMasterRepository;
import com.jeevantech.payroll.repository.master.MasterHolidayRepository;
import com.jeevantech.payroll.repository.salary.PayrollRunRepository;
import com.jeevantech.payroll.repository.tams.EmpAttendDailySummaryRepository;
import com.jeevantech.payroll.repository.tams.EmpAttendMonthlySummaryRepository;
import com.jeevantech.payroll.repository.tams.EmpLeaveRequestRepository;
import com.jeevantech.payroll.service.system.JobRunService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationContext;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Manages the lifecycle of {@code EmpAttendMonthlySummary}:
 * <ol>
 *   <li><b>Consolidate</b> — aggregate daily records into a single monthly row (DRAFT).</li>
 *   <li><b>Finalize</b>    — lock the DRAFT row so the payroll engine can consume it.</li>
 *   <li><b>Unfinalize</b>  — revert to DRAFT if payroll has not yet started.</li>
 *   <li><b>Payroll read</b>— provide a single-query bulk getter used by {@code SalaryCalculationService}.</li>
 * </ol>
 *
 * <h3>N+1 prevention</h3>
 * All read methods that iterate multiple employees delegate to the repository's
 * {@code JOIN FETCH} queries, which load employee + branch in a single round-trip.
 */
// ====================================================================================================
// CRITICAL NOTICE TO DEVELOPERS:
// The Monthly Attendance Consolidation Engine is built properly, fully verified, and working fine as expected.
// Do NOT modify or refactor existing consolidation/finalization logic unless there is an approved new requirement.
// Before making ANY changes to this engine, you MUST check with and get approval from:
// SDE-1 Developer: Ebi Samuel (ebi.dev26@gmail.com and ebi@jeevantech.in)
// ====================================================================================================
@Slf4j
@Service
@RequiredArgsConstructor
public class MonthlyAttendanceConsolidationService {

    private final EmpAttendDailySummaryRepository  dailySummaryRepository;
    private final EmpAttendMonthlySummaryRepository monthlySummaryRepository;
    private final EmpLeaveRequestRepository        leaveRequestRepository;
    private final EmpMasterRepository              empMasterRepository;
    private final MasterHolidayRepository          holidayRepository;
    private final PayrollRunRepository             payrollRunRepository;
    private final ApplicationContext               applicationContext;
    private final JobRunService                    jobRunService;
    /** Earned Leave ledger: posted on finalize, reversed on unfinalize. */
    private final ElLedgerService                  elLedgerService;

    // ══════════════════════════════════════════════════════════════════════
    //  CONSOLIDATION
    // ══════════════════════════════════════════════════════════════════════

    /**
     * Aggregate daily attendance for one employee into an {@code EmpAttendMonthlySummary}.
     * Idempotent — safe to call repeatedly; always overwrites the existing DRAFT row.
     *
     * @throws ValidationException if the record is already FINALIZED (must unfinalize first).
     */
    @Transactional
    public EmpAttendMonthlySummary consolidateForEmployee(String empNo, int year, int month) {
        EmpMaster employee = empMasterRepository.findByEmpNoWithJobDetail(empNo)
                .orElseThrow(() -> new ResourceNotFoundException("Employee", "empNo", empNo));

        EmpJobDetail job = employee.getJobDetail();
        if (job == null || job.getBranch() == null) {
            throw new ValidationException("Employee [" + empNo + "] has no job detail or branch assigned.");
        }
        MasterBranch branch = job.getBranch();

        // Guard: do not overwrite a FINALIZED record without explicit unfinalize.
        Optional<EmpAttendMonthlySummary> existing =
                monthlySummaryRepository.findByEmployee_EmpNoAndSummaryYearAndSummaryMonth(empNo, year, month);
        if (existing.isPresent() && "FINALIZED".equals(existing.get().getStatus())) {
            throw new ValidationException(
                    "Monthly attendance for [" + empNo + "] " + year + "-" + month +
                    " is already finalized. Revert it to draft before re-consolidating.");
        }

        // Freshness stamp: taken BEFORE the daily rows are read, so an edit that commits while this
        // runs is newer than the stamp and the summary correctly reads as stale afterwards.
        final LocalDateTime consolidationStartedAt = LocalDateTime.now();

        // The employee's active window within the month. Payroll counts only days from the date of
        // joining (a mid-month joiner is a normal case), so the buckets must be built over the same
        // window — otherwise the pre-joining weekends/holidays/absences below land in the summary and
        // the buckets exceed the calendar ("allocated 12 but the period has only 9").
        LocalDate monthStart = LocalDate.of(year, month, 1);
        LocalDate windowStart = monthStart;
        LocalDate doj = job.getDateOfJoining();
        if (doj != null && doj.isAfter(monthStart)) {
            windowStart = doj;
        }
        final LocalDate windowStartFinal = windowStart;

        List<EmpAttendDailySummary> rows = dailySummaryRepository.findByEmployeeAndMonth(empNo, year, month)
                .stream()
                .filter(r -> r.getAttendDate() == null || !r.getAttendDate().isBefore(windowStartFinal))
                .collect(Collectors.toList());

        // ── Aggregate ────────────────────────────────────────────────────
        int daysInMonth = YearMonth.of(year, month).lengthOfMonth();
        BigDecimal present    = BigDecimal.ZERO;
        BigDecimal absent     = BigDecimal.ZERO;
        BigDecimal leave      = BigDecimal.ZERO;
        BigDecimal onDuty     = BigDecimal.ZERO;
        BigDecimal lop        = BigDecimal.ZERO;
        BigDecimal totalHours = BigDecimal.ZERO;
        int holidays   = 0;
        int weekOffs   = 0;
        int halfDays   = 0;
        // Holidays the employee actually WORKED. Paid at 2x by the salary engine, with the premium
        // counting towards both statutory bases. Previously HOLIDAY_PUNCH was detected and routed to
        // the HR decide queue, but consolidation collapsed everything into `holidays` — so by the
        // time payroll read this summary a worked holiday was indistinguishable from an unworked one
        // and the double-wage entitlement could not be paid at all.
        int holidayWorked = 0;

        for (EmpAttendDailySummary s : rows) {
            String st = s.getStatus() != null ? s.getStatus() : "ABSENT";

            // Fix 2c: Defensive guard — never add negative totalWorkHours to the monthly sum.
            // Negative values can arise from historical rows with inverted night-shift punch pairs
            // (lastOut < firstIn) that were stored before Fix 2a/2b were deployed.
            // We skip them here so the monthly total cannot go negative; the daily rows that carry
            // the negative value are already flagged as ANOMALY and appear in the HR decide queue.
            if (s.getTotalWorkHours() != null && s.getTotalWorkHours().compareTo(BigDecimal.ZERO) > 0) {
                totalHours = totalHours.add(s.getTotalWorkHours());
            } else if (s.getTotalWorkHours() != null && s.getTotalWorkHours().compareTo(BigDecimal.ZERO) < 0) {
                log.warn("consolidateForEmployee: emp={} on {} has negative totalWorkHours={}; " +
                         "skipping from monthly sum. Assign a shift roster to fix the night-shift attribution.",
                         empNo, s.getAttendDate(), s.getTotalWorkHours());
            }

            switch (st) {
                case "PRESENT"           -> present = present.add(BigDecimal.ONE);
                case "ON_DUTY"           -> { present = present.add(BigDecimal.ONE); onDuty = onDuty.add(BigDecimal.ONE); }
                case "ABSENT"            -> { absent  = absent.add(BigDecimal.ONE);  lop = lop.add(BigDecimal.ONE); }
                case "ANOMALY"           -> { absent  = absent.add(BigDecimal.ONE);  lop = lop.add(BigDecimal.ONE); }
                case "LEAVE"             -> leave = leave.add(BigDecimal.ONE);
                case "HOLIDAY"           -> holidays++;
                case "HOLIDAY_WORKED"    -> holidayWorked++;
                case "WEEK_OFF"          -> weekOffs++;
                case "HALF_DAY"          -> { halfDays++; present = present.add(new BigDecimal("0.5")); absent = absent.add(new BigDecimal("0.5")); lop = lop.add(new BigDecimal("0.5")); }
                case "HALF_DAY_LEAVE"    -> { halfDays++; leave   = leave.add(new BigDecimal("0.5")); present = present.add(new BigDecimal("0.5")); }
                case "HALF_DAY_ON_DUTY"  -> { halfDays++; present = present.add(new BigDecimal("0.5")); onDuty  = onDuty.add(new BigDecimal("0.5")); }
                // Permission is IGNORED for pay purposes: the day counts as a regular PAID day.
                // This previously charged 0.5 absent + 0.5 LOP, so approved permission cost the
                // employee half a day's wage while HALF_DAY_LEAVE cost nothing - an inconsistency
                // rather than a policy. Permission is capped at 1.5 hours per day, so a half-day
                // permission should not arise at all; the half-day counter is kept for visibility.
                case "HALF_DAY_PERMISSION" -> { halfDays++; present = present.add(BigDecimal.ONE); }
                default -> log.debug("consolidateForEmployee: unknown status '{}' for emp={} on {}", st, empNo, s.getAttendDate());
            }
        }

        // Fix 3: Calendar-aware missing-day counting.
        // The earlier loop only iterates rows that actually exist in emp_attend_daily_summary.
        // Dates with NO row at all (e.g. a date where the daily seeder never ran, or a date
        // before the employee was registered in the TAMS) are silently skipped, causing
        // present+absent+holiday+weekoff to sum to less than daysInMonth.
        //
        // Business rule: a missing date on a genuine WORKING day (not a holiday, not the employee's
        // configured week-off day) is treated as ABSENT + LOP, matching the behavior for an
        // explicitly stored ABSENT daily row. Holidays and week-off days that were never seeded
        // are counted in their own buckets so they do NOT inflate LOP.
        {
            Set<LocalDate> coveredDates = rows.stream()
                    .map(EmpAttendDailySummary::getAttendDate)
                    .collect(Collectors.toSet());

            // Resolve week-off day from the employee's job detail (already loaded above).
            String weekOffDay = job.getWeekOffDay(); // may be null

            // Load all branch holidays for the month in one query to avoid N+1.
            Integer branchId = branch.getBranchId();
            LocalDate startOfMonthDate = LocalDate.of(year, month, 1);
            LocalDate endOfMonthDate   = startOfMonthDate.withDayOfMonth(daysInMonth);
            Set<LocalDate> branchHolidayDates = holidayRepository
                    .findByBranchAndDateRange(branchId, startOfMonthDate, endOfMonthDate)
                    .stream()
                    .map(MasterHoliday::getHolidayDate)
                    .collect(Collectors.toSet());

            LocalDate cursor = windowStartFinal;   // not the 1st: days before joining are not this employee's
            int missingWorkingDays = 0;
            int missingHolidayDays = 0;
            int missingWeekOffDays = 0;

            while (!cursor.isAfter(endOfMonthDate)) {
                if (!coveredDates.contains(cursor)) {
                    String dayName = cursor.getDayOfWeek().name();
                    if (branchHolidayDates.contains(cursor)) {
                        // Missing holiday row — count the holiday, no LOP
                        holidays++;
                        missingHolidayDays++;
                    } else if (weekOffDay != null && !weekOffDay.isBlank() &&
                               Arrays.stream(weekOffDay.split(","))
                                     .map(String::trim)
                                     .anyMatch(d -> d.equalsIgnoreCase(dayName))) {
                        // Missing week-off row — count the week off, no LOP
                        weekOffs++;
                        missingWeekOffDays++;
                    } else {
                        // Missing working day — treat as ABSENT + LOP
                        absent = absent.add(BigDecimal.ONE);
                        lop    = lop.add(BigDecimal.ONE);
                        missingWorkingDays++;
                    }
                }
                cursor = cursor.plusDays(1);
            }

            if (missingWorkingDays + missingHolidayDays + missingWeekOffDays > 0) {
                log.info("consolidateForEmployee: emp={} {}-{}: {} missing daily row(s) found — " +
                         "{} absent/LOP, {} holiday, {} week-off",
                         empNo, year, month,
                         missingWorkingDays + missingHolidayDays + missingWeekOffDays,
                         missingWorkingDays, missingHolidayDays, missingWeekOffDays);
            }
        }

        // Legacy figure, kept for existing reports. NOTE: the salary engine does NOT use this as a
        // denominator - it uses month days per master_salary_calculation_settings.calculation_type,
        // because week-offs and holidays are PAID days rather than days to be excluded.
        int daysInWindow = daysInMonth - (windowStartFinal.getDayOfMonth() - 1);
        int totalWorkingDays = Math.max(daysInWindow - holidays - weekOffs, 0);

        // ── Upsert ───────────────────────────────────────────────────────
        EmpAttendMonthlySummary entity = existing.orElseGet(() -> EmpAttendMonthlySummary.builder()
                .employee(employee)
                .branch(branch)
                .summaryYear(year)
                .summaryMonth(month)
                .build());

        LocalDate startOfMonth = LocalDate.of(year, month, 1);
        LocalDate endOfMonth = startOfMonth.plusMonths(1).minusDays(1);
        BigDecimal el = leaveRequestRepository.sumApprovedElDaysByDateRange(empNo, startOfMonth, endOfMonth);
        if (el == null) el = BigDecimal.ZERO;

        entity.setBranch(branch);
        entity.setTotalWorkingDays(totalWorkingDays);
        entity.setPresentDays(present.setScale(2, RoundingMode.HALF_UP));
        entity.setAbsentDays(absent.setScale(2, RoundingMode.HALF_UP));
        entity.setLeaveDays(leave.setScale(2, RoundingMode.HALF_UP));
        entity.setElDays(el.setScale(2, RoundingMode.HALF_UP));
        entity.setHolidayDays(holidays);
        entity.setHolidayWorkedDays(holidayWorked);
        entity.setWeekOffDays(weekOffs);
        // TODO(G-53): the attendance engine will apply the "one week off per six working days" rule
        // and reclassify any week-off day that does not qualify as LEAVE (which is paid). Until that
        // lands, week_off_days_paid stays null and the salary engine falls back to week_off_days.
        // Because week-off and paid leave carry the same 1x weight, the reclassification does not
        // change pay - only the label and the leave ledger.
        entity.setWeekOffDaysPaid(null);
        entity.setOnDutyDays(onDuty.setScale(2, RoundingMode.HALF_UP));
        entity.setHalfDayCount(halfDays);
        entity.setTotalWorkHours(totalHours.setScale(2, RoundingMode.HALF_UP));
        entity.setLopDays(lop.setScale(2, RoundingMode.HALF_UP));
        if (entity.getStatus() == null) entity.setStatus("DRAFT");
        entity.setIsStale(false);
        entity.setStaleSince(null);
        entity.setLastConsolidatedAt(consolidationStartedAt);

        EmpAttendMonthlySummary saved = monthlySummaryRepository.save(entity);
        log.info("Consolidated monthly attendance for emp={} {}-{}: present={}, weekOff={}, holiday={}, "
                 + "holidayWorked={}, leave={}, absent={}, lop={}, status={}",
                empNo, year, month, present, weekOffs, holidays, holidayWorked, leave, absent, lop,
                saved.getStatus());
        return saved;
    }

    /**
     * Consolidate ALL active employees for a month in batches of 200.
     * Skips already-FINALIZED records (they must be explicitly unfinalised first).
     *
     * <p>Deliberately NOT {@code @Transactional}: each employee commits in a transaction of its own
     * (through the proxy). With one shared transaction, the FINALIZED guard's ValidationException —
     * thrown out of the inner {@code @Transactional} call — marked the whole run rollback-only; the
     * loop caught it and carried on, and at the end every employee's consolidation was rolled back
     * ("Transaction silently rolled back because it has been marked as rollback-only"). On 29
     * September that undid 720 employees because one was finalized, and the scheduled run on the 1st
     * of the month would have done the same.
     *
     * @return number of employees successfully consolidated.
     */
    public int consolidateAllActiveForMonth(int year, int month) {
        return consolidateAllActiveForMonth(year, month, null).success();
    }

    /** Outcome of a bulk consolidation run. */
    public record ConsolidationResult(int total, int success, int skipped, int failed) {}

    /**
     * Same as {@link #consolidateAllActiveForMonth(int, int)}, but reports live progress to the
     * given job run (when {@code runId} is non-null) so a polling client can show it.
     */
    public ConsolidationResult consolidateAllActiveForMonth(int year, int month, Long runId) {
        int success = 0;
        int failed  = 0;
        int skipped = 0;
        int done    = 0;
        int page    = 0;
        int total   = 0;

        MonthlyAttendanceConsolidationService proxy =
                applicationContext.getBean(MonthlyAttendanceConsolidationService.class);

        Page<EmpMaster> empPage;
        do {
            empPage = empMasterRepository.findByStatus("ACTIVE", PageRequest.of(page++, 200));
            total = (int) empPage.getTotalElements();
            for (EmpMaster e : empPage.getContent()) {
                try {
                    proxy.consolidateForEmployee(e.getEmpNo(), year, month);
                    success++;
                } catch (ValidationException ex) {
                    // FINALIZED guard — expected, skip silently.
                    skipped++;
                    log.debug("Skipped consolidation for emp={}: {}", e.getEmpNo(), ex.getMessage());
                } catch (Exception ex) {
                    failed++;
                    log.warn("Failed to consolidate emp={} for {}-{}: {}", e.getEmpNo(), year, month, ex.getMessage());
                }
                done++;
                if (runId != null && (done % 10 == 0 || done == total)) {
                    jobRunService.updateJobProgress(runId, total, success + skipped, failed);
                }
            }
        } while (empPage.hasNext());

        log.info("Bulk consolidation {}-{}: success={}, skipped(finalized)={}, failed={}",
                year, month, success, skipped, failed);
        return new ConsolidationResult(total, success, skipped, failed);
    }

    // ══════════════════════════════════════════════════════════════════════
    //  FINALIZATION
    // ══════════════════════════════════════════════════════════════════════

    /**
     * Finalize a single employee's monthly summary.
     * Blocks if there are unresolved {@code requiresAction} daily records.
     *
     * @param monthlySummaryId DB id of the monthly summary row.
     * @param requestedBy      username of the HR/admin performing the action.
     * @throws ValidationException if the record is already FINALIZED or has unresolved anomalies.
     */
    @Transactional
    public EmpAttendMonthlySummary finalizeForEmployee(Long monthlySummaryId, String requestedBy) {
        EmpAttendMonthlySummary m = findByIdOrThrow(monthlySummaryId);

        if ("FINALIZED".equals(m.getStatus())) {
            throw new ValidationException("Monthly summary [" + monthlySummaryId + "] is already FINALIZED.");
        }

        long unresolvedCount = monthlySummaryRepository.countUnresolvedActionsForEmployee(
                m.getEmployee().getEmpNo(), m.getSummaryYear(), m.getSummaryMonth());
        if (unresolvedCount > 0) {
            throw new ValidationException(
                    "Cannot finalize: employee [" + m.getEmployee().getEmpNo() + "] has " +
                    unresolvedCount + " unresolved attendance anomaly(s) for " +
                    m.getSummaryYear() + "-" + m.getSummaryMonth() + ". Resolve them first.");
        }

        // Never lock numbers that are out of date with the daily records: re-aggregate first, in this
        // same transaction, so what HR sees and what gets locked are the same figures.
        refreshIfStale(m);

        m.setStatus("FINALIZED");
        m.setFinalizedBy(requestedBy);
        m.setFinalizedAt(LocalDateTime.now());
        EmpAttendMonthlySummary saved = monthlySummaryRepository.save(m);
        elLedgerService.postMonth(saved);
        log.info("Finalized monthly summary id={} for emp={} by {}",
                monthlySummaryId, m.getEmployee().getEmpNo(), requestedBy);
        return saved;
    }

    /**
     * Bulk-finalize all DRAFT monthly summaries for a given month.
     * Employees with unresolved anomalies are skipped and listed in the return value.
     *
     * @return list of empNos that could NOT be finalized due to pending anomalies.
     */
    @Transactional
    public List<String> finalizeAllForMonth(int year, int month, String requestedBy) {
        // 1. Find empNos that are blocking (unresolved requires-action daily records).
        List<String> blocking = monthlySummaryRepository.findEmpNosWithUnresolvedActions(year, month);

        // 2. Finalize everything else in one pass.
        List<EmpAttendMonthlySummary> drafts = monthlySummaryRepository.findByYearAndMonth(year, month)
                .stream()
                .filter(m -> "DRAFT".equals(m.getStatus()))
                .filter(m -> !blocking.contains(m.getEmployee().getEmpNo()))
                .collect(Collectors.toList());

        // Re-aggregate any stale draft first; one that cannot be refreshed is reported as blocked
        // rather than locked with out-of-date numbers.
        List<String> blockedOut = new ArrayList<>(blocking);
        AttendanceFreshnessService freshness = freshnessService();
        if (freshness != null) {
            Set<String> stale = freshness.staleEmpNos(year, month);
            List<EmpAttendMonthlySummary> refreshed = new ArrayList<>();
            for (EmpAttendMonthlySummary m : drafts) {
                if (stale.contains(m.getEmployee().getEmpNo())) {
                    try {
                        consolidateForEmployee(m.getEmployee().getEmpNo(), year, month);
                    } catch (RuntimeException ex) {
                        log.warn("Bulk finalize {}-{}: emp={} is stale and could not be refreshed: {}",
                                year, month, m.getEmployee().getEmpNo(), ex.getMessage());
                        blockedOut.add(m.getEmployee().getEmpNo());
                        continue;
                    }
                }
                refreshed.add(m);
            }
            drafts = refreshed;
        }

        LocalDateTime now = LocalDateTime.now();
        for (EmpAttendMonthlySummary m : drafts) {
            m.setStatus("FINALIZED");
            m.setFinalizedBy(requestedBy);
            m.setFinalizedAt(now);
        }
        monthlySummaryRepository.saveAll(drafts);
        elLedgerService.postMonths(drafts);

        log.info("Bulk finalize {}-{}: finalized={}, blocked={}, by={}",
                year, month, drafts.size(), blockedOut.size(), requestedBy);
        return blockedOut; // caller reports these to the UI
    }

    /** Freshness lookup, resolved lazily so the constructor (and tests that build it by hand) is unchanged. */
    private AttendanceFreshnessService freshnessService() {
        try {
            return applicationContext == null ? null : applicationContext.getBean(AttendanceFreshnessService.class);
        } catch (RuntimeException ex) {
            return null;
        }
    }

    /** Re-aggregates the summary in the current transaction when it is out of date with the daily rows. */
    private void refreshIfStale(EmpAttendMonthlySummary m) {
        AttendanceFreshnessService freshness = freshnessService();
        if (freshness == null) return;
        String empNo = m.getEmployee().getEmpNo();
        if (freshness.isStale(empNo, m.getSummaryYear(), m.getSummaryMonth())) {
            log.info("Summary for emp={} {}-{} was stale at finalize; re-aggregating first",
                    empNo, m.getSummaryYear(), m.getSummaryMonth());
            consolidateForEmployee(empNo, m.getSummaryYear(), m.getSummaryMonth());
        }
    }

    /**
     * Revert a FINALIZED summary back to DRAFT.
     * Blocked if a valid payroll run (anything other than REVERTED or FAILED) exists for this month.
     */
    @Transactional
    public EmpAttendMonthlySummary unfinalizeForEmployee(Long monthlySummaryId, String requestedBy) {
        EmpAttendMonthlySummary m = findByIdOrThrow(monthlySummaryId);
        if (!"FINALIZED".equals(m.getStatus())) {
            throw new ValidationException("Monthly summary [" + monthlySummaryId + "] is not FINALIZED; nothing to revert.");
        }
        
        // ── Strict Payroll-Lock Guard ──
        // Scoped to THIS employee: the lock exists because a payroll entry was computed from this
        // attendance. An employee who was skipped or failed in the month's run (or was never in it)
        // has no entry, so their attendance can still be corrected — blocking them on the strength
        // of everyone else's run left a skipped employee impossible to fix.
        String payMonth = String.format("%04d-%02d", m.getSummaryYear(), m.getSummaryMonth());
        boolean hasPayrollEntry = payrollRunRepository.existsActiveEntryForEmployee(
                payMonth, m.getEmployee().getEmpNo());

        if (hasPayrollEntry) {
            throw new ValidationException(
                    "Cannot revert attendance for " + payMonth + " to draft: employee [" +
                    m.getEmployee().getEmpNo() + "] is already in a payroll run for this month. " +
                    "Revert the payroll run first, then revert the attendance."
            );
        }

        // Pay items built on this attendance (overtime pay, month-specific allowances/deductions, EL
        // grants) must be cleared first; the refusal lists exactly what.
        try {
            applicationContext.getBean(com.jeevantech.payroll.service.process.AttendanceRevertGuard.class)
                    .assertCanRevert(m.getEmployee().getEmpNo(), m.getSummaryYear(), m.getSummaryMonth());
        } catch (org.springframework.beans.factory.NoSuchBeanDefinitionException ignored) {
            // not wired (a hand-built service in a unit test)
        }

        // Take this month's EL back out. Refuses (and rolls the revert back) if a later month or an
        // EL grant depends on it.
        elLedgerService.reverseMonth(m);

        m.setStatus("DRAFT");
        m.setFinalizedBy(null);
        m.setFinalizedAt(null);
        EmpAttendMonthlySummary saved = monthlySummaryRepository.save(m);
        log.info("Unfinalised monthly summary id={} for emp={} by {}",
                monthlySummaryId, m.getEmployee().getEmpNo(), requestedBy);
        return saved;
    }

    // ══════════════════════════════════════════════════════════════════════
    //  READ — for payroll engine (the canonical gate)
    // ══════════════════════════════════════════════════════════════════════

    /**
     * The FINALIZED monthly summaries for these employees, <b>without throwing</b> when some are
     * missing.
     *
     * <p>Use this to <em>ask</em> whether payroll can run;
     * {@link #getMonthlyAttendanceSummaryForPayroll} is the gate that enforces it.</p>
     *
     * <p>The distinction matters more than it looks: throwing inside a {@code @Transactional}
     * read-only method marks the transaction rollback-only, so the caller then fails on commit with
     * an {@code UnexpectedRollbackException} even though it handled the exception. Probing must
     * therefore be exception-free.</p>
     */
    @Transactional(readOnly = true)
    public Map<String, EmpAttendMonthlySummary> findFinalizedForPayroll(
            List<String> empNos, int year, int month) {
        if (empNos == null || empNos.isEmpty()) return new java.util.HashMap<>();
        return monthlySummaryRepository
                .findFinalizedByEmployeeEmpNoInAndYearAndMonth(empNos, year, month)
                .stream()
                .collect(Collectors.toMap(m -> m.getEmployee().getEmpNo(), m -> m, (a, b) -> a));
    }

    /**
     * <b>THE PAYROLL GATE.</b> Load FINALIZED monthly attendance for a batch of employees, and
     * refuse if any of them is not finalized.
     *
     * <p>This is the only method a <em>production</em> payroll run should call. One
     * {@code JOIN FETCH} query, no N+1 on employee or branch, and an O(1) map for the salary loop.</p>
     *
     * <p><b>Callers must not swallow the exception.</b> It used to be caught in
     * {@code SalaryCalculationService.buildContext}, which then silently loaded DRAFT daily records
     * for the <em>entire</em> run — so one unfinalized employee moved a whole month onto unapproved
     * attendance with no signal. To ask the question without enforcing it, use
     * {@link #findFinalizedForPayroll} instead.</p>
     *
     * @throws ValidationException naming every employee whose attendance is not yet FINALIZED, so
     *         the message is actionable rather than merely a refusal
     */
    @Transactional(readOnly = true)
    public Map<String, EmpAttendMonthlySummary> getMonthlyAttendanceSummaryForPayroll(
            List<String> empNos, int year, int month) {

        List<EmpAttendMonthlySummary> finalized =
                monthlySummaryRepository.findFinalizedByEmployeeEmpNoInAndYearAndMonth(empNos, year, month);

        Map<String, EmpAttendMonthlySummary> byEmpNo = finalized.stream()
                .collect(Collectors.toMap(m -> m.getEmployee().getEmpNo(), m -> m));

        // Gate check — collect all missing or not-finalized employees.
        List<String> notReady = empNos.stream()
                .filter(e -> !byEmpNo.containsKey(e))
                .collect(Collectors.toList());

        if (!notReady.isEmpty()) {
            throw new ValidationException(
                    "Attendance not finalized for " + notReady.size() + " employee(s): " + notReady +
                    ". Run consolidation and finalize before processing payroll.");
        }
        return byEmpNo;
    }

    // ══════════════════════════════════════════════════════════════════════
    //  READ — human-facing queries
    // ══════════════════════════════════════════════════════════════════════

    @Transactional(readOnly = true)
    public EmpAttendMonthlySummary getMonthlySummary(String empNo, int year, int month) {
        return monthlySummaryRepository
                .findByEmployee_EmpNoAndSummaryYearAndSummaryMonth(empNo, year, month)
                .orElseThrow(() -> new ResourceNotFoundException("MonthlyAttendance",
                        "empNo-year-month", empNo + "-" + year + "-" + month));
    }

    /**
     * Returns all monthly summaries for a month (all statuses).
     * Uses JOIN FETCH to avoid N+1.
     */
    @Transactional(readOnly = true)
    public List<EmpAttendMonthlySummary> getAllForMonth(int year, int month) {
        return monthlySummaryRepository.findByYearAndMonth(year, month);
    }

    // ══════════════════════════════════════════════════════════════════════
    //  MAPPING
    // ══════════════════════════════════════════════════════════════════════

    public AttendanceMonthlySummaryResponse toResponse(EmpAttendMonthlySummary m) {
        return toResponse(m, null);
    }

    public AttendanceMonthlySummaryResponse toResponse(EmpAttendMonthlySummary m, Integer unresolvedCount) {
        com.jeevantech.payroll.entity.employee.EmpJobDetail job = (m.getEmployee() != null) ? m.getEmployee().getJobDetail() : null;
        Integer divisionId = (job != null && job.getDivision() != null) ? job.getDivision().getLookupId() : null;
        String divisionName = (job != null && job.getDivision() != null) ? job.getDivision().getLookupValue() : null;
        Integer departmentId = (job != null && job.getDepartment() != null) ? job.getDepartment().getLookupId() : null;
        String departmentName = (job != null && job.getDepartment() != null) ? job.getDepartment().getLookupValue() : null;
        Integer designationId = (job != null && job.getDesignation() != null) ? job.getDesignation().getLookupId() : null;
        String designationName = (job != null && job.getDesignation() != null) ? job.getDesignation().getLookupValue() : null;
        Integer salaryCategoryId = (job != null && job.getSalaryCategory() != null) ? job.getSalaryCategory().getId() : null;
        String salaryCategoryName = (job != null && job.getSalaryCategory() != null) ? job.getSalaryCategory().getCategoryName() : null;
        Integer accommodationId = (job != null && job.getAccommodation() != null) ? job.getAccommodation().getLookupId() : null;
        String accommodationName = (job != null && job.getAccommodation() != null) ? job.getAccommodation().getLookupValue() : null;
        String gender = (m.getEmployee() != null) ? m.getEmployee().getGender() : null;

        return AttendanceMonthlySummaryResponse.builder()
                .monthlySummaryId(m.getMonthlySummaryId())
                .empNo(m.getEmployee().getEmpNo())
                .empName(m.getEmployee().getEmpName())
                .branchId(m.getBranch().getBranchId())
                .branchName(m.getBranch().getBranchName())
                .divisionId(divisionId)
                .divisionName(divisionName)
                .departmentId(departmentId)
                .departmentName(departmentName)
                .designationId(designationId)
                .designationName(designationName)
                .salaryCategoryId(salaryCategoryId)
                .salaryCategoryName(salaryCategoryName)
                .accommodationId(accommodationId)
                .accommodationName(accommodationName)
                .gender(gender)
                .summaryYear(m.getSummaryYear())
                .summaryMonth(m.getSummaryMonth())
                .totalWorkingDays(m.getTotalWorkingDays())
                .presentDays(m.getPresentDays())
                .absentDays(m.getAbsentDays())
                .leaveDays(m.getLeaveDays())
                .elDays(m.getElDays())
                .holidayDays(m.getHolidayDays())
                .holidayWorkedDays(m.getHolidayWorkedDays())
                .weekOffDays(m.getWeekOffDays())
                .onDutyDays(m.getOnDutyDays())
                .halfDayCount(m.getHalfDayCount())
                .totalWorkHours(m.getTotalWorkHours())
                .lopDays(m.getLopDays())
                .status(m.getStatus())
                .finalizedBy(m.getFinalizedBy())
                .finalizedAt(m.getFinalizedAt())
                .unresolvedActionCount(unresolvedCount)
                .stale(Boolean.TRUE.equals(m.getIsStale()))
                .lastConsolidatedAt(m.getLastConsolidatedAt())
                .createdDateTime(m.getCreatedDateTime())
                .updatedDateTime(m.getUpdatedDateTime())
                .build();
    }

    // ══════════════════════════════════════════════════════════════════════
    //  HELPERS
    // ══════════════════════════════════════════════════════════════════════

    private EmpAttendMonthlySummary findByIdOrThrow(Long id) {
        return monthlySummaryRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("MonthlyAttendanceSummary", "id", id));
    }

    private String currentUser() {
        try {
            return SecurityContextHolder.getContext().getAuthentication().getName();
        } catch (Exception e) {
            return "SYSTEM";
        }
    }
}
