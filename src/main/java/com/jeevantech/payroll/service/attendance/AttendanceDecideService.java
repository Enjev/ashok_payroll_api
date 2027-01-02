package com.jeevantech.payroll.service.attendance;

import com.jeevantech.payroll.dto.request.tams.AttendanceDecideRequest;
import com.jeevantech.payroll.dto.response.tams.AttendanceDecideResponse;
import com.jeevantech.payroll.entity.master.MasterShift;
import com.jeevantech.payroll.entity.tams.EmpAttendDailySummary;
import com.jeevantech.payroll.entity.tams.EmpAttendDecideStaging;
import com.jeevantech.payroll.exception.ResourceNotFoundException;
import com.jeevantech.payroll.exception.ValidationException;
import com.jeevantech.payroll.repository.tams.EmpAttendDailySummaryRepository;
import com.jeevantech.payroll.entity.tams.EmpOvertime;
import com.jeevantech.payroll.repository.tams.EmpAttendDecideStagingRepository;
import com.jeevantech.payroll.repository.tams.EmpOvertimeRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class AttendanceDecideService {

    // Overtime threshold: only OT >= 60 mins is shown in decide page
    private static final int OT_THRESHOLD_MINS = 60;

    // A day whose span holds at least this much time outside its work sessions — two stints, or a
    // stint never punched out followed by another — goes to a person, because its hours no longer
    // equal its first-in to last-out and somebody should see why.
    private static final int SPLIT_SESSION_GAP_MINS = 60;

    // Statuses that say the employee was at work, so at least one stint has to be counted.
    private static final java.util.Set<String> WORKED_STATUSES =
            java.util.Set.of("PRESENT", "HALF_DAY", "HALF_DAY_ON_DUTY", "HOLIDAY_WORKED");

    private final EmpAttendDecideStagingRepository stagingRepository;
    private final EmpAttendDailySummaryRepository dailySummaryRepository;

    // OT decided here is not payable on its own — it is raised into the Overtime Approvals queue
    // and only an approval there writes the minutes onto the daily summary the payout engine reads.
    private final OvertimeService overtimeService;
    private final EmpOvertimeRepository overtimeRepository;

    // Lazy injection — MonthlyAttendanceConsolidationService indirectly depends on EmpAttendDailySummaryRepository
    // which is also a field here, so a direct injection would create a circular dependency.
    @org.springframework.context.annotation.Lazy
    private final MonthlyAttendanceConsolidationService consolidationService;

    // Staff and Trainees earn no overtime on a working day; see OvertimeEligibilityPolicy.
    private final OvertimeEligibilityPolicy overtimeEligibility;

    // Field-injected (not in the constructor) so the holiday-calendar check below stays optional
    // for the unit tests that build this service by hand.
    @org.springframework.beans.factory.annotation.Autowired
    private com.jeevantech.payroll.repository.master.MasterHolidayRepository holidayRepository;

    // Field-injected for the same reason.
    @org.springframework.beans.factory.annotation.Autowired
    StintCorrectionPolicy stintCorrectionPolicy;

    @org.springframework.beans.factory.annotation.Autowired
    AttendanceLockService attendanceLockService;

    // ══════════════════════════════════════════════════════════════
    // STAGING POPULATION — called by AttendanceService after save
    // ══════════════════════════════════════════════════════════════

    /**
     * Evaluates a freshly processed daily summary and inserts/updates staging
     * records for every abnormal condition found.
     *
     * Called from AttendanceService.refreshDailyAttendance() after save.
     * Idempotent — uses upsert via (summary_id, flag_type) unique key.
     */
    /**
     * The same sync, for a day identified by id and loaded fresh here — for callers that run after
     * their own transaction has committed, so the day and its punches are read as committed.
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void syncStagingForSummaryId(Long summaryId) {
        if (summaryId == null) return;
        dailySummaryRepository.findById(summaryId).ifPresent(this::syncStagingForSummary);
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void syncStagingForSummary(EmpAttendDailySummary summary) {
        if (summary == null) return;

        // Before the flags are read off it: a day that cannot earn overtime must not raise an
        // overtime flag for somebody to reject. The engine already withholds it; this covers a day
        // it does not recompute, such as a manual entry.
        withholdOvertimeNotEarned(summary);

        List<String> flagsToCreate = detectFlags(summary);
        List<EmpAttendDecideStaging> existing = stagingRepository.findByDailySummarySummaryId(summary.getSummaryId());

        // ALWAYS clean up stale flags (flags that are no longer detected and haven't been finalized)
        // regardless of whether there are new flags or not.
        existing.stream()
                .filter(s -> !flagsToCreate.contains(s.getFlagType()))
                .filter(s -> "PENDING".equals(s.getDecision()))
                .forEach(stagingRepository::delete);

        existing.stream()
                .filter(s -> !flagsToCreate.contains(s.getFlagType()))
                .filter(s -> "EDITED".equals(s.getDecision()))
                .forEach(s -> {
                    log.warn("Anomaly self-resolved for emp={} date={} (flag={}) — discarding stale EDITED staging record (decideId={}). " +
                            "Admin's edit was not applied since the employee's own punch resolved the anomaly.",
                            summary.getEmployee().getEmpNo(), summary.getAttendDate(), s.getFlagType(), s.getDecideId());
                    stagingRepository.delete(s);
                });

        if (flagsToCreate.isEmpty()) {
            // Gateway unlock: Normal record, no action required
            summary.setRequiresAction(false);
            summary.setIsResolved(true);
            summary.setActionType(null);
            
            // Reapply any approved edits that might have been wiped out by re-calculation
            reapplyApprovedEdits(summary, existing);
            enforceOtGate(summary);

            dailySummaryRepository.save(summary);

            log.debug("No flags for summary {}, cleared any stale pending staging records", summary.getSummaryId());
            return;
        }

        // We have flags. Check if ALL flags are already decided (APPROVED/REJECTED)
        boolean hasPending = false;
        for (String flag : flagsToCreate) {
            Optional<EmpAttendDecideStaging> match = existing.stream().filter(r -> flag.equals(r.getFlagType())).findFirst();
            if (match.isEmpty() || "PENDING".equals(match.get().getDecision()) || "EDITED".equals(match.get().getDecision())) {
                hasPending = true;
            }
        }

        if (hasPending) {
            // Gateway lock: Anomalies found, lock the summary until HR decides
            summary.setRequiresAction(true);
            summary.setIsResolved(false);
            summary.setActionType(flagsToCreate.get(0)); // Store primary flag
            dailySummaryRepository.save(summary);
        } else {
            // All flags are already APPROVED or REJECTED. The summary is resolved.
            summary.setRequiresAction(false);
            summary.setIsResolved(true);
            summary.setActionType(null);
            
            // Reapply any approved edits that might have been wiped out by re-calculation
            reapplyApprovedEdits(summary, existing);
            enforceOtGate(summary);
            dailySummaryRepository.save(summary);
        }

        for (String flag : flagsToCreate) {
            upsertStagingRecord(summary, flag, existing);
        }

        // After the originals have been captured, not before: originalOtMins is read off the
        // summary and has to record what the punches actually produced.
        enforceOtGate(summary);
        dailySummaryRepository.save(summary);

        log.info("Synced {} staging flag(s) for emp={} date={}", flagsToCreate.size(),
                summary.getEmployee().getEmpNo(), summary.getAttendDate());
    }

    private void reapplyApprovedEdits(EmpAttendDailySummary summary, List<EmpAttendDecideStaging> existingRecords) {
        // A manual entry is the latest word on the day, and a manually overridden day is never
        // recomputed, so there is nothing here for an older decision to restore. Re-stamping it put
        // back the status and in-time HR had approved before the entry, turning an approved
        // Holiday Worked back into Holiday.
        if (Boolean.TRUE.equals(summary.getIsManualOverride())) {
            return;
        }
        for (EmpAttendDecideStaging record : existingRecords) {
            if ("APPROVED".equals(record.getDecision())) {
                if (record.getDecidedInTime() != null) summary.setFirstInTime(record.getDecidedInTime());
                if (record.getDecidedOutTime() != null) summary.setLastOutTime(record.getDecidedOutTime());
                // OT is deliberately NOT reapplied from the staging record. The decided minutes are a
                // request, not a settled value; the approved figure lives on the emp_overtime row and
                // is reasserted by enforceOtGate() below.
                if (record.getDecidedWorkHours() != null) summary.setTotalWorkHours(record.getDecidedWorkHours());
                if (record.getDecidedStatus() != null) summary.setStatus(record.getDecidedStatus());
                if (record.getDecidedStints() != null) summary.setApprovedStints(record.getDecidedStints());
            }
        }
    }

    /**
     * Detect all abnormal conditions on a daily summary.
     * Returns list of flag type strings.
     */
    private List<String> detectFlags(EmpAttendDailySummary summary) {
        List<String> flags = new ArrayList<>();
        String status = summary.getStatus();

        // Missed punch — no in time but has out, or no out but has in
        if ("ANOMALY".equals(status)) {
            java.time.LocalDateTime now = java.time.LocalDateTime.now();
            java.time.LocalDateTime anomalyThreshold;

            // Read through the safe accessor: this runs inside the same REQUIRES_NEW transaction
            // and a throw here kills the sync before a single flag is created or cleared.
            com.jeevantech.payroll.entity.master.MasterShift anomalyShift = safeShift(summary);
            if (anomalyShift != null) {
                com.jeevantech.payroll.entity.master.MasterShift shift = anomalyShift;
                anomalyThreshold = summary.getAttendDate().atTime(shift.getEndTime());
                if (Boolean.TRUE.equals(shift.getIsNextDay())) {
                    anomalyThreshold = anomalyThreshold.plusDays(1);
                }
                // Use 2 hours as a fixed anomaly grace period after shift end.
                // lateOutMins is for device punch tolerance, not for anomaly detection.
                // We cap at 120 mins so missed punches are visible within a reasonable time.
                int anomalyGraceMins = 120;
                if (shift.getLateOutMins() != null && shift.getLateOutMins() < anomalyGraceMins) {
                    // If configured tighter than 2h, respect it
                    anomalyGraceMins = shift.getLateOutMins();
                }
                anomalyThreshold = anomalyThreshold.plusMinutes(anomalyGraceMins);
            } else {
                // No shift mapped: flag after 12 hours from first punch, or 8 AM next day if no punch at all
                if (summary.getFirstInTime() != null) {
                    anomalyThreshold = summary.getAttendDate().atTime(summary.getFirstInTime()).plusHours(12);
                } else {
                    anomalyThreshold = summary.getAttendDate().plusDays(1).atTime(8, 0);
                }
            }

            // Do not flag anomalies if the shift window is still open (the employee might still punch out)
            if (now.isBefore(anomalyThreshold)) {
                return flags; // Empty list
            }

            if (summary.getFirstInTime() != null && summary.getLastOutTime() == null) {
                flags.add("MISSED_OUT");
            } else if (summary.getFirstInTime() == null && summary.getLastOutTime() != null) {
                flags.add("MISSED_IN");
            } else {
                if (summary.getActionType() != null && !summary.getActionType().isEmpty()) {
                    flags.add(summary.getActionType());
                } else {
                    flags.add("ANOMALY");
                }
            }
            return flags; // Anomaly records — return early, no further flags needed
        }

        // Holiday punch: a punch on a holiday that did NOT earn HOLIDAY_WORKED (too short to count as
        // worked) still goes to a person. A holiday that did earn HOLIDAY_WORKED is a clean worked day
        // and goes straight into the register as HW; only a late in / early out on it (flagged below)
        // is raised for review, so the reviewer sees the actual deviation, not a blanket "holiday punch".
        if ("HOLIDAY".equals(status) && hasPunches(summary)) {
            flags.add("HOLIDAY_PUNCH");
        }

        // Week-off punch (punched on a week-off day)
        if ("WEEK_OFF".equals(status) && hasPunches(summary)) {
            flags.add("WEEKOFF_PUNCH");
        }

        // Only evaluate these for PRESENT / LATE / HALF_DAY states
        if (summary.getFirstInTime() != null && summary.getLastOutTime() != null) {

            // Late entry
            if (Boolean.TRUE.equals(summary.getIsLateEntry())) {
                flags.add("LATE_IN");
            }

            // Early exit
            if (Boolean.TRUE.equals(summary.getIsEarlyExit())) {
                flags.add("EARLY_OUT");
            }

            // Out in the middle of the day and short of the shift because of it
            if (summary.getMiddayShortMins() != null && summary.getMiddayShortMins() > 0) {
                flags.add("SHORT_MIDDAY_EXIT");
            }

            // Overtime >= threshold
            int otMins = punchOtMins(summary);
            if (otMins >= OT_THRESHOLD_MINS) {
                flags.add("OT_ABOVE_THRESHOLD");
            }

            // More than one stint: the time between them was not counted as work
            int gapMins = summary.getUnworkedGapMins() != null ? summary.getUnworkedGapMins() : 0;
            if (gapMins >= SPLIT_SESSION_GAP_MINS) {
                flags.add("SPLIT_SESSIONS");
            }
        }

        // A short day must not settle itself. A half day that is neither late nor early (inside grace
        // at both ends, or covered by permission) and earns no overtime carries none of the flags
        // above, so it never reached Attendance Correction for anyone to verify.
        if (flags.isEmpty() && "HALF_DAY".equals(status) && hasPunches(summary)
                && !Boolean.TRUE.equals(summary.getIsManualOverride())) {
            flags.add("INSUFFICIENT_HOURS");
        }

        // Preserve existing manual punch action types that aren't evaluated here
        if (Boolean.TRUE.equals(summary.getRequiresAction()) && summary.getActionType() != null) {
            String type = summary.getActionType();
            if (type.equals("UNMATCHED_PUNCH") || type.equals("EARLY_PUNCH_IN") || type.equals("LATE_PUNCH_OUT") ||
                type.equals("WORKED_ON_LEAVE") || type.equals("WORKED_ON_HOLIDAY") || type.equals("WORKED_ON_WEEKOFF")) {
                if (!flags.contains(type)) {
                    flags.add(type);
                }
            }
        }

        return flags;
    }

    private boolean hasPunches(EmpAttendDailySummary summary) {
        return summary.getFirstInTime() != null || summary.getLastOutTime() != null;
    }

    /**
     * The day's shift name, without letting a lazy proxy take the transaction down with it.
     *
     * <p>{@code EmpAttendDailySummary.shift} is {@code FetchType.LAZY} and this class runs in
     * {@code REQUIRES_NEW}, which suspends the caller's persistence context. Dereferencing the
     * proxy here therefore throws, and because the whole method is one new transaction the throw
     * rolled back <em>the stale-flag deletions that had already happened above it</em>. The caller
     * logged it as non-critical and carried on.
     *
     * <p>That is how production came to hold 395 pending "missing punch-out" corrections on days
     * that were sitting there complete and PRESENT — 44% of that queue. Every one of them was on a
     * day that also needed a NEW flag written, which is the only path that reaches this field.
     *
     * <p>The name is a display convenience, so losing it is survivable and a stale correction is
     * not. Read it defensively, once, and let the deletions commit either way.
     */
    private String safeShiftName(EmpAttendDailySummary summary) {
        try {
            MasterShift shift = summary.getShift();
            return shift != null ? shift.getShiftName() : null;
        } catch (RuntimeException ex) {
            logUnreadableShift(summary, ex);
            return null;
        }
    }

    /**
     * The day's shift, or null if it cannot be read.
     *
     * <p>Note what is guarded and why. {@code summary.getShift()} on its own is safe — it hands
     * back the proxy without touching the database. The throw comes from the first call that needs
     * the proxy's contents, so the guard has to cover one of those too; {@code getStartTime()}
     * forces initialisation here, inside the try, rather than leaving it to blow up in a caller
     * that has no protection.
     *
     * <p>A test caught this: the first version of this method wrapped only {@code getShift()} and
     * therefore fixed nothing at all.
     */
    private MasterShift safeShift(EmpAttendDailySummary summary) {
        try {
            MasterShift shift = summary.getShift();
            if (shift == null) return null;
            shift.getStartTime();
            return shift;
        } catch (RuntimeException ex) {
            logUnreadableShift(summary, ex);
            return null;
        }
    }

    private void logUnreadableShift(EmpAttendDailySummary summary, RuntimeException ex) {
        log.warn("Could not read the shift for emp={} date={} ({}); the correction row is written "
                        + "without it rather than losing the whole sync — a stale flag left on an "
                        + "operator's screen costs more than a missing label.",
                summary.getEmployee() != null ? summary.getEmployee().getEmpNo() : "?",
                summary.getAttendDate(), ex.getClass().getSimpleName());
    }

    /** Upsert a staging record: if one already exists and is PENDING, refresh it. If APPROVED/EDITED/REJECTED, leave it alone. */
    private void upsertStagingRecord(EmpAttendDailySummary summary, String flagType, List<EmpAttendDecideStaging> existingRecords) {
        Optional<EmpAttendDecideStaging> existing = existingRecords.stream()
                .filter(r -> flagType.equals(r.getFlagType()))
                .findFirst();

        if (existing.isPresent()) {
            EmpAttendDecideStaging record = existing.get();
            if (!"PENDING".equals(record.getDecision())) {
                // Already decided — don't overwrite
                return;
            }
            // Refresh the original values in case punches were re-processed
            refreshOriginalValues(record, summary);
            stagingRepository.save(record);
        } else {
            EmpAttendDecideStaging record = EmpAttendDecideStaging.builder()
                    .dailySummary(summary)
                    .employee(summary.getEmployee())
                    .branch(summary.getBranch())
                    .attendDate(summary.getAttendDate())
                    .originalInTime(summary.getFirstInTime())
                    .originalOutTime(summary.getLastOutTime())
                    .originalOtMins(punchOtMins(summary))
                    .originalWorkHours(summary.getTotalWorkHours())
                    .originalStatus(summary.getStatus())
                    .flagType(flagType)
                    .decision("PENDING")
                    .shiftName(safeShiftName(summary))
                    .empName(summary.getEmployee().getEmpName())
                    .build();
            stagingRepository.save(record);
        }
    }

    private void refreshOriginalValues(EmpAttendDecideStaging record, EmpAttendDailySummary summary) {
        record.setOriginalInTime(summary.getFirstInTime());
        record.setOriginalOutTime(summary.getLastOutTime());
        record.setOriginalOtMins(punchOtMins(summary));
        record.setOriginalWorkHours(summary.getTotalWorkHours());
        record.setOriginalStatus(summary.getStatus());
        record.setShiftName(safeShiftName(summary));
    }

    // ══════════════════════════════════════════════════════════════
    // IRREGULARITY RANKING
    // ══════════════════════════════════════════════════════════════

    /** Employees ranked by how often their own punching lands in correction; see {@link IrregularityScoring}. */
    @Transactional(readOnly = true)
    public List<IrregularityScoring.Ranked> getIrregularityRanking(
            LocalDate startDate, LocalDate endDate, String search,
            Integer branchId, Integer divisionId, Integer departmentId, Integer designationId,
            Integer categoryId, int limit) {
        String searchTrimmed = (search != null && !search.trim().isEmpty()) ? search.trim() : null;
        List<IrregularityScoring.Occurrence> occurrences = stagingRepository.findIrregularityRows(
                        startDate, endDate, IrregularityScoring.countedFlags(),
                        branchId, divisionId, departmentId, designationId, categoryId, searchTrimmed)
                .stream()
                .map(r -> new IrregularityScoring.Occurrence((String) r[0], (String) r[1], (String) r[2],
                        (String) r[3], (LocalDate) r[4],
                        "PENDING".equals(r[5]) || "EDITED".equals(r[5])))
                .toList();

        java.util.Map<String, Integer> workingDays = new java.util.HashMap<>();
        for (Object[] r : dailySummaryRepository.countWorkingDaysByEmployee(startDate, endDate)) {
            workingDays.put((String) r[0], ((Number) r[1]).intValue());
        }
        return IrregularityScoring.rank(occurrences, workingDays, limit);
    }

    // ══════════════════════════════════════════════════════════════
    // READ — pending and history
    // ══════════════════════════════════════════════════════════════

    @Transactional(readOnly = true)
    public List<AttendanceDecideResponse> getPendingRecords(
            LocalDate startDate, LocalDate endDate, String search,
            Integer branchId, Integer divisionId, Integer departmentId, Integer designationId, Integer categoryId) {

        // All filters pushed to DB — no in-memory filtering needed
        String searchTrimmed = (search != null && !search.trim().isEmpty()) ? search.trim() : null;
        List<EmpAttendDecideStaging> rows = stagingRepository
                .findPendingByFilters(startDate, endDate, branchId, divisionId, departmentId, designationId, categoryId, searchTrimmed);
        java.util.Map<String, EmpOvertime> otRequests = loadOtRequests(startDate, endDate);
        java.util.Map<String, OvertimeEligibilityPolicy.Category> categories = loadCategories(rows);
        return rows.stream()
                .map(r -> toResponse(r, otRequests, categories))
                .collect(Collectors.toList());
    }

    @Transactional(readOnly = true)
    public List<AttendanceDecideResponse> getPendingRecords(
            LocalDate startDate, LocalDate endDate, String search,
            Integer branchId, Integer departmentId, Integer designationId, Integer categoryId) {
        return getPendingRecords(startDate, endDate, search, branchId, null, departmentId, designationId, categoryId);
    }

    @Transactional(readOnly = true)
    public List<AttendanceDecideResponse> getPendingForEmployees(
            List<String> empNos, LocalDate startDate, LocalDate endDate) {
        List<EmpAttendDecideStaging> rows = stagingRepository.findPendingByEmployeesAndDateRange(empNos, startDate, endDate);
        java.util.Map<String, OvertimeEligibilityPolicy.Category> categories = loadCategories(rows);
        return rows.stream().map(r -> toResponse(r, null, categories)).collect(Collectors.toList());
    }

    @Transactional(readOnly = true)
    public List<AttendanceDecideResponse> getHistoryRecords(
            LocalDate startDate, LocalDate endDate, String search,
            Integer branchId, Integer departmentId, Integer designationId, Integer categoryId) {
        return getHistoryRecords(startDate, endDate, search, branchId, null, departmentId, designationId, categoryId);
    }

    @Transactional(readOnly = true)
    public List<AttendanceDecideResponse> getHistoryRecords(
            LocalDate startDate, LocalDate endDate, String search,
            Integer branchId, Integer divisionId, Integer departmentId, Integer designationId, Integer categoryId) {
        return getHistoryRecords(startDate, endDate, search, branchId, divisionId, departmentId, designationId,
                categoryId, false);
    }

    /**
     * @param otOnly keep only days that can belong on the overtime approvals screen: an OT request
     *               exists, the flag is OT above threshold, or the original OT is an hour or more
     */
    @Transactional(readOnly = true)
    public List<AttendanceDecideResponse> getHistoryRecords(
            LocalDate startDate, LocalDate endDate, String search,
            Integer branchId, Integer divisionId, Integer departmentId, Integer designationId, Integer categoryId,
            boolean otOnly) {

        // All filters pushed to DB
        String searchTrimmed = (search != null && !search.trim().isEmpty()) ? search.trim() : null;
        List<EmpAttendDecideStaging> rows = stagingRepository
                .findAllByFilters(startDate, endDate, branchId, divisionId, departmentId, designationId, categoryId, searchTrimmed);
        java.util.Map<String, EmpOvertime> otRequests = loadOtRequests(startDate, endDate);
        if (otOnly) {
            rows = rows.stream()
                    .filter(r -> otRequests.containsKey(r.getEmployee().getEmpNo() + "|" + r.getAttendDate())
                            || "OT_ABOVE_THRESHOLD".equals(r.getFlagType())
                            || (r.getOriginalOtMins() != null && r.getOriginalOtMins() >= 60))
                    .collect(Collectors.toList());
        }
        java.util.Map<String, OvertimeEligibilityPolicy.Category> categories = loadCategories(rows);
        return rows.stream()
                .map(r -> toResponse(r, otRequests, categories))
                .collect(Collectors.toList());
    }

    /**
     * One page of the history, counted in employee-days. Page numbers start at 1.
     */
    @Transactional(readOnly = true)
    public com.jeevantech.payroll.dto.response.tams.AttendanceDecideHistoryPage getHistoryPage(
            LocalDate startDate, LocalDate endDate, String search,
            Integer branchId, Integer divisionId, Integer departmentId, Integer designationId,
            Integer categoryId, int page, int size) {
        String searchTrimmed = (search != null && !search.trim().isEmpty()) ? search.trim() : null;
        int safeSize = Math.max(1, Math.min(size, 100));
        int safePage = Math.max(1, page);

        List<Object[]> keys = stagingRepository.findHistoryDayKeys(
                startDate, endDate, branchId, divisionId, departmentId, designationId, categoryId, searchTrimmed);
        int from = Math.min((safePage - 1) * safeSize, keys.size());
        List<Object[]> slice = keys.subList(from, Math.min(from + safeSize, keys.size()));
        if (slice.isEmpty()) {
            return new com.jeevantech.payroll.dto.response.tams.AttendanceDecideHistoryPage(
                    List.of(), keys.size(), safePage, safeSize);
        }

        java.util.Set<String> wanted = new java.util.HashSet<>();
        java.util.Set<String> empNos = new java.util.HashSet<>();
        java.util.Set<LocalDate> dates = new java.util.HashSet<>();
        for (Object[] k : slice) {
            wanted.add(k[1] + "|" + k[0]);
            empNos.add((String) k[1]);
            dates.add((LocalDate) k[0]);
        }
        List<EmpAttendDecideStaging> rows = stagingRepository.findByEmpNosAndDates(empNos, dates).stream()
                .filter(r -> wanted.contains(r.getEmployee().getEmpNo() + "|" + r.getAttendDate()))
                .toList();

        LocalDate min = dates.stream().min(LocalDate::compareTo).orElse(startDate);
        LocalDate max = dates.stream().max(LocalDate::compareTo).orElse(endDate);
        java.util.Map<String, EmpOvertime> otRequests = loadOtRequests(min, max);
        java.util.Map<String, OvertimeEligibilityPolicy.Category> categories = loadCategories(rows);
        List<AttendanceDecideResponse> content = rows.stream()
                .map(r -> toResponse(r, otRequests, categories))
                .collect(Collectors.toList());
        return new com.jeevantech.payroll.dto.response.tams.AttendanceDecideHistoryPage(
                content, keys.size(), safePage, safeSize);
    }

    // ══════════════════════════════════════════════════════════════
    // DECISIONS
    // ══════════════════════════════════════════════════════════════

    /**
     * APPROVE — keep original values (or edited values if was EDITED), mark as decided, apply to daily summary.
     */
    @Transactional
    public AttendanceDecideResponse approve(Long decideId, String adminRemarks) {
        EmpAttendDecideStaging record = getStagingOrThrow(decideId);
        assertPendingOrEdited(record);

        // Capture BEFORE changing decision — this flag is passed to applyDecisionToSummary
        boolean wasEdited = "EDITED".equals(record.getDecision());
        assertNotAnomaly(wasEdited ? record.getDecidedStatus() : record.getOriginalStatus());
        if (!wasEdited && isSplitDayForHr(record)) {
            throw new ValidationException("Employee [" + record.getEmployee().getEmpNo() + "] has more than one stint on "
                    + record.getAttendDate() + ". Open the day in Attendance Correction and confirm its stints and "
                    + "overtime before approving.");
        }

        record.setDecision("APPROVED");
        record.setDecidedBy(currentUser());
        record.setDecidedAt(LocalDateTime.now());
        record.setAdminRemarks(adminRemarks);

        if (!wasEdited) {
            // Direct approval from PENDING: copy originals as decided values
            record.setDecidedInTime(record.getOriginalInTime());
            record.setDecidedOutTime(record.getOriginalOutTime());
            record.setDecidedOtMins(record.getOriginalOtMins());
            record.setDecidedWorkHours(record.getOriginalWorkHours());
            record.setDecidedStatus(record.getOriginalStatus());
        }
        // else: record already has decidedIn/Out/Ot/Hours/Status from the EDIT step — keep them

        record = stagingRepository.save(record);

        // Pass wasEdited explicitly — by this point record.getDecision() is already "APPROVED"
        applyDecisionToSummary(record, wasEdited);

        log.info("Approved decide record {} (wasEdited={}) for emp={} date={}", decideId, wasEdited,
                record.getEmployee().getEmpNo(), record.getAttendDate());

        // Fix 1b: re-consolidate monthly summary after a decide approval changes the daily status.
        scheduleMonthlyReconsolidation(record.getEmployee().getEmpNo(), record.getAttendDate());

        return toResponse(record);
    }

    /** ANOMALY means "unresolved"; a decision must settle the day as something else. */
    private static void assertNotAnomaly(String status) {
        if ("ANOMALY".equalsIgnoreCase(status)) {
            throw new ValidationException(
                    "Status is still ANOMALY. Choose the day's status (from the punch in and out) before saving.");
        }
    }

    /**
     * EDIT — admin overrides punch times, OT, and/or status, then applies to daily summary.
     */
    @Transactional
    public AttendanceDecideResponse edit(Long decideId, AttendanceDecideRequest req) {
        EmpAttendDecideStaging record = getStagingOrThrow(decideId);
        assertPendingOrEdited(record);
        if (attendanceLockService != null) {
            attendanceLockService.assertEditable(record.getEmployee().getEmpNo(), record.getAttendDate());
        }

        List<AttendanceStint> stints = stintsToApply(record, req);

        // Apply overrides — fallback to original if not provided
        LocalTime decidedIn  = req.getDecidedInTime()  != null ? req.getDecidedInTime()  : record.getOriginalInTime();
        LocalTime decidedOut = req.getDecidedOutTime() != null ? req.getDecidedOutTime() : record.getOriginalOutTime();
        Integer   decidedOt  = req.getDecidedOtMins()  != null ? req.getDecidedOtMins()  : record.getOriginalOtMins();
        if (req.getDecidedOtMins() == null && (stints != null || isSplitDayForHr(record))) {
            // Only HR puts overtime on a split day; the punches' own figure is never claimed for them.
            decidedOt = record.getDecidedOtMins() != null ? record.getDecidedOtMins() : 0;
        }
        String    decidedSt  = record.getOriginalStatus();
        if (req.getDecidedStatus() != null) {
            // Same whitelist as manual entry: consolidation has no branch for an unknown status,
            // so a typo would make the day count as nothing at all.
            String requested = req.getDecidedStatus().trim().toUpperCase();
            if (!AttendanceService.ASSIGNABLE_STATUSES.contains(requested)) {
                throw new ValidationException("Unknown attendance status [" + req.getDecidedStatus()
                        + "]. Allowed: " + AttendanceService.ASSIGNABLE_STATUSES.stream().sorted()
                        .collect(Collectors.joining(", ")));
            }
            decidedSt = requested;
            // Holiday / Holiday Worked may only be set on a date on the branch's holiday calendar.
            // A status the record already carries is left alone (the system may have set it itself).
            boolean alreadyCarried = requested.equals(record.getOriginalStatus())
                    || requested.equals(record.getDecidedStatus());
            if (!alreadyCarried && record.getBranch() != null) {
                AttendanceService.assertHolidayStatusOnCalendar(holidayRepository, requested,
                        record.getBranch().getBranchId(), record.getAttendDate());
            }
        }
        assertNotAnomaly(decidedSt);
        if (decidedOt != null && decidedOt > 0 && overtimeEligibility != null
                && !overtimeEligibility.earnsOvertime(record.getEmployee().getEmpNo(), record.getAttendDate(), decidedSt)) {
            decidedOt = 0;
        }

        // Recalculate work hours if both punch times present
        BigDecimal decidedHours = null;
        boolean timesUnchanged = java.util.Objects.equals(decidedIn, record.getOriginalInTime())
                && java.util.Objects.equals(decidedOut, record.getOriginalOutTime());
        if (stints != null) {
            List<AttendanceStint> counted = AttendanceStints.counted(stints);
            if (counted.isEmpty()) {
                if (WORKED_STATUSES.contains(decidedSt)) {
                    throw new ValidationException("Tick at least one stint, or choose a status for a day not worked.");
                }
                decidedHours = BigDecimal.ZERO;
            } else {
                decidedIn  = counted.get(0).inTime().toLocalTime();
                decidedOut = counted.get(counted.size() - 1).outTime().toLocalTime();
                decidedHours = BigDecimal.valueOf(stintWorkMins(record, stints))
                        .divide(BigDecimal.valueOf(60), 2, RoundingMode.HALF_UP);
            }
        } else if (req.getDecidedWorkMins() != null) {
            // Worked minutes the reviewer settled from the day's work sessions, e.g. after supplying
            // the missing punch-out of one stint. First-in to last-out would count the gap again.
            if (req.getDecidedWorkMins() < 0 || req.getDecidedWorkMins() > 23 * 60) {
                throw new ValidationException("Worked minutes must be between 0 and 1380.");
            }
            decidedHours = BigDecimal.valueOf(req.getDecidedWorkMins())
                    .divide(BigDecimal.valueOf(60), 2, RoundingMode.HALF_UP);
        } else if (timesUnchanged && hasUnworkedGap(record)) {
            // A split day whose times the reviewer left alone keeps the hours its sessions measured.
            decidedHours = record.getOriginalWorkHours();
        } else if (decidedIn != null && decidedOut != null) {
            long mins = Duration.between(decidedIn, decidedOut).toMinutes();
            if (mins < 0) mins += 24 * 60; // handle midnight crossing

            // Validate the result is sensible
            if (mins == 0) {
                throw new ValidationException(
                        "Punch-in and punch-out time cannot be the same. Please check the values.");
            }
            if (mins > 23 * 60) {
                throw new ValidationException(
                        "Calculated work duration exceeds 23 hours (" + mins + " mins). " +
                        "This likely means IN and OUT times were swapped. Please check the values.");
            }

            decidedHours = BigDecimal.valueOf(mins).divide(BigDecimal.valueOf(60), 2, RoundingMode.HALF_UP);
        }

        record.setDecidedInTime(decidedIn);
        record.setDecidedOutTime(decidedOut);
        record.setDecidedOtMins(decidedOt);
        record.setDecidedWorkHours(decidedHours);
        record.setDecidedStatus(decidedSt);
        record.setDecidedStints(AttendanceStints.toJson(stints));
        record.setDecision("EDITED");
        record.setDecidedBy(currentUser());
        record.setDecidedAt(LocalDateTime.now());
        record.setAdminRemarks(req.getAdminRemarks());

        record = stagingRepository.save(record);

        log.info("Edited decide record {} for emp={} date={} — in={} out={} OT={}mins",
                decideId, record.getEmployee().getEmpNo(), record.getAttendDate(),
                decidedIn, decidedOut, decidedOt);
        return toResponse(record);
    }

    /** The stints this edit settles the day by, or null when it is decided by one in and one out. */
    private List<AttendanceStint> stintsToApply(EmpAttendDecideStaging record, AttendanceDecideRequest req) {
        if (req.getDecidedStints() != null && !req.getDecidedStints().isEmpty()) {
            if (stintCorrectionPolicy == null || !stintCorrectionPolicy.appliesTo(record.getAttendDate())) {
                throw new ValidationException("Attendance on " + record.getAttendDate()
                        + " is from before stint-wise correction started, so its stints cannot be edited.");
            }
            return AttendanceStints.validated(req.getDecidedStints(), record.getAttendDate());
        }
        // A bulk edit of status or OT names no times: the stints already entered for the day stay.
        return req.getDecidedInTime() == null && req.getDecidedOutTime() == null
                ? AttendanceStints.fromJson(record.getDecidedStints()) : null;
    }

    /** Time at work in the ticked stints after one break, with the day's permission and on-duty credit. */
    private static long stintWorkMins(EmpAttendDecideStaging record, List<AttendanceStint> stints) {
        EmpAttendDailySummary day = record.getDailySummary();
        if (day == null) return AttendanceStints.workedMinutes(stints, 0);
        MasterShift shift = day.getShift();
        int breakMins = shift != null && shift.getBreakDurationMins() != null ? shift.getBreakDurationMins() : 0;
        int permission = day.getPermissionMins() != null
                ? Math.min(day.getPermissionMins(), AttendanceService.MAX_PERMISSION_MINS_PER_DAY) : 0;
        int onDuty = day.getOnDutyMins() != null ? day.getOnDutyMins() : 0;
        return AttendanceStints.workedMinutes(stints, breakMins) + permission + onDuty;
    }

    /** A day with more than one stint, on a date HR settles stint by stint. */
    private boolean isSplitDayForHr(EmpAttendDecideStaging record) {
        EmpAttendDailySummary day = record.getDailySummary();
        return stintCorrectionPolicy != null && stintCorrectionPolicy.appliesTo(record.getAttendDate())
                && day != null && day.getSessionCount() != null && day.getSessionCount() > 1;
    }

    /**
     * REJECT — mark as rejected. Record will be hidden from the register.
     */
    @Transactional
    public AttendanceDecideResponse reject(Long decideId, String adminRemarks) {
        EmpAttendDecideStaging record = getStagingOrThrow(decideId);
        assertPendingOrEdited(record);

        record.setDecision("REJECTED");
        record.setDecidedBy(currentUser());
        record.setDecidedAt(LocalDateTime.now());
        record.setAdminRemarks(adminRemarks);

        record = stagingRepository.save(record);

        // Mark daily summary as rejected-in-decide
        markSummaryRejected(record);

        log.info("Rejected decide record {} for emp={} date={}", decideId,
                record.getEmployee().getEmpNo(), record.getAttendDate());

        // Fix 1b: re-consolidate monthly summary after rejection (daily status reverts to ABSENT/ANOMALY).
        scheduleMonthlyReconsolidation(record.getEmployee().getEmpNo(), record.getAttendDate());

        return toResponse(record);
    }

    // ── Bulk operations ──

    @Transactional
    public List<AttendanceDecideResponse> bulkApprove(List<Long> decideIds, String adminRemarks) {
        List<EmpAttendDecideStaging> records = stagingRepository.findByDecideIdIn(decideIds);
        List<AttendanceDecideResponse> results = new ArrayList<>();
        for (EmpAttendDecideStaging r : records) {
            if ("PENDING".equals(r.getDecision()) || "EDITED".equals(r.getDecision())) {
                results.add(approve(r.getDecideId(), adminRemarks));
            }
        }
        return results;
    }

    @Transactional
    public List<AttendanceDecideResponse> bulkReject(List<Long> decideIds, String adminRemarks) {
        List<EmpAttendDecideStaging> records = stagingRepository.findByDecideIdIn(decideIds);
        List<AttendanceDecideResponse> results = new ArrayList<>();
        for (EmpAttendDecideStaging r : records) {
            if ("PENDING".equals(r.getDecision()) || "EDITED".equals(r.getDecision())) {
                results.add(reject(r.getDecideId(), adminRemarks));
            }
        }
        return results;
    }

    @Transactional
    public List<AttendanceDecideResponse> bulkEdit(List<Long> decideIds, AttendanceDecideRequest request) {
        List<EmpAttendDecideStaging> records = stagingRepository.findByDecideIdIn(decideIds);
        List<AttendanceDecideResponse> results = new ArrayList<>();
        for (EmpAttendDecideStaging r : records) {
            if ("PENDING".equals(r.getDecision()) || "EDITED".equals(r.getDecision())) {
                results.add(edit(r.getDecideId(), request));
            }
        }
        return results;
    }

    @Transactional
    public AttendanceDecideResponse revert(Long decideId) {
        EmpAttendDecideStaging record = getStagingOrThrow(decideId);
        if ("PENDING".equals(record.getDecision())) {
            throw new ValidationException("Record is already pending");
        }

        // Capture whether this was an approved-edited record before clearing
        boolean wasApprovedAfterEdit = "APPROVED".equals(record.getDecision())
                && record.getDecidedInTime() != null;

        record.setDecision("PENDING");
        record.setDecidedBy(null);
        record.setDecidedAt(null);
        record.setAdminRemarks(null);
        record.setDecidedInTime(null);
        record.setDecidedOutTime(null);
        record.setDecidedOtMins(null);
        record.setDecidedWorkHours(null);
        record.setDecidedStatus(null);
        record.setDecidedStints(null);
        record = stagingRepository.save(record);

        // Revert summary to requiresAction AND restore original values if they were overwritten
        EmpAttendDailySummary summary = record.getDailySummary();
        if (summary != null) {
            Optional<EmpAttendDailySummary> opt = dailySummaryRepository.findById(summary.getSummaryId());
            if (opt.isPresent()) {
                EmpAttendDailySummary managed = opt.get();
                managed.setIsResolved(false);
                managed.setRequiresAction(true);
                managed.setResolvedBy(null);
                managed.setResolvedAt(null);
                managed.setApprovedStints(null);

                // Restore original punch times from the staging record so the register
                // doesn't permanently show admin-edited values after a revert
                if (wasApprovedAfterEdit) {
                    managed.setFirstInTime(record.getOriginalInTime());
                    managed.setLastOutTime(record.getOriginalOutTime());
                    managed.setTotalWorkHours(record.getOriginalWorkHours());
                    managed.setStatus(record.getOriginalStatus());
                    log.info("Restored original values on daily summary {} after reverting approved-edited record",
                            managed.getSummaryId());
                }

                // The OT is back under review, so it is not payable and the request raised for it
                // must not stay approvable. originalOtMins is explicitly NOT restored here — that
                // is the raw punch figure, and putting it on the register would bypass the gate.
                overtimeService.cancelCorrectionOvertime(record.getEmployee().getEmpNo(), record.getAttendDate(),
                        "Attendance correction " + decideId + " reverted to pending");
                managed.setOvertimeMins(approvedManualOt(managed));

                dailySummaryRepository.save(managed);
            }
        }
        
        log.info("Reverted decide record {} to pending", decideId);
        return toResponse(record);
    }

    // ══════════════════════════════════════════════════════════════
    // APPLY DECISION → DAILY SUMMARY
    // ══════════════════════════════════════════════════════════════

    /**
     * Push approved/edited values into the emp_attend_daily_summary row
     * so the register reflects the admin's final decision.
     *
     * @param wasEdited true if the record was in EDITED state before being approved.
     *                  Must be passed explicitly because record.getDecision() is already
     *                  "APPROVED" by the time this method is called.
     */
    private void applyDecisionToSummary(EmpAttendDecideStaging record, boolean wasEdited) {
        EmpAttendDailySummary summary = record.getDailySummary();
        if (summary == null) return;

        // Refresh from DB to get the managed entity
        Optional<EmpAttendDailySummary> opt = dailySummaryRepository.findById(summary.getSummaryId());
        if (opt.isEmpty()) return;
        EmpAttendDailySummary managed = opt.get();

        // Write decided values back to the register only if times were actually edited
        if (wasEdited) {
            if (record.getDecidedInTime()  != null) managed.setFirstInTime(record.getDecidedInTime());
            if (record.getDecidedOutTime() != null) managed.setLastOutTime(record.getDecidedOutTime());
            if (record.getDecidedWorkHours() != null) managed.setTotalWorkHours(record.getDecidedWorkHours());
            if (record.getDecidedStatus()  != null) managed.setStatus(record.getDecidedStatus());
            managed.setApprovedStints(record.getDecidedStints());
        }
        // else: record was approved as-is (PENDING → APPROVED), punch times and status unchanged

        // OT is never written straight to the register, edited or not. Approving the correction only
        // raises the minutes for overtime approval; the register stays at zero until that approval
        // comes back, because overtime_mins is exactly what the payout engine bills.
        raiseOtForApproval(record, managed);

        // Only mark resolved if no OTHER pending/edited staging records exist for this summary
        long pendingOther = stagingRepository.findByDailySummarySummaryId(managed.getSummaryId())
                .stream().filter(s -> ("PENDING".equals(s.getDecision()) || "EDITED".equals(s.getDecision()))
                        && !s.getDecideId().equals(record.getDecideId()))
                .count();

        if (pendingOther == 0) {
            managed.setIsResolved(true);
            managed.setRequiresAction(false);
            managed.setActionType(null);
            managed.setResolvedBy(record.getDecidedBy());
            managed.setResolvedAt(record.getDecidedAt());
        }

        dailySummaryRepository.save(managed);
    }

    /**
     * Hands the OT an approved correction is asking for to the Overtime Approvals queue and holds
     * the register at zero until that queue answers.
     *
     * This is the gate. Without it, an attendance admin editing "Approved OT Mins" wrote
     * {@code emp_attend_daily_summary.overtime_mins} directly, and since
     * {@code OvertimeCalculationServiceImpl} bills straight off that column the edit was already a
     * payable entry — the Overtime Approvals page had no say in it at all.
     */
    private void raiseOtForApproval(EmpAttendDecideStaging record, EmpAttendDailySummary managed) {
        int decidedOt = record.getDecidedOtMins() != null ? record.getDecidedOtMins() : 0;
        String empNo = record.getEmployee().getEmpNo();

        if (decidedOt > 0 && !earnsOvertime(managed)) {
            // Approving a Staff or Trainee working day settles its times and status, never overtime.
            // The record says so, so the correction history does not show minutes that were not paid.
            log.info("Correction {} approved for emp={} date={}: {} OT mins dropped, overtime is not "
                    + "applicable to the salary category", record.getDecideId(), empNo, record.getAttendDate(), decidedOt);
            record.setDecidedOtMins(0);
            decidedOt = 0;
        }

        if (decidedOt > 0) {
            overtimeService.raiseFromAttendanceCorrection(record, decidedOt);
            // Anything already sitting on the register for this day is pre-gate and unapproved.
            managed.setOvertimeMins(approvedManualOt(managed));
            log.info("Correction approved with {} OT mins for emp={} date={} — raised for overtime approval, "
                            + "register held at 0 until approved", decidedOt, empNo, record.getAttendDate());
            return;
        }

        // Decided OT is zero. Only a record that has a claim on the day's OT may take it away.
        //
        // A day routinely carries several flags — MISSED_OUT and UNMATCHED_PUNCH alongside
        // OT_ABOVE_THRESHOLD — and each is approved separately. Those sibling flags carry no OT of
        // their own, so treating their zero as "the admin removed the OT" would withdraw the
        // request the OT flag raised, or wipe minutes an approver had already signed off, purely
        // because an unrelated flag on the same day got approved afterwards.
        if (!ownsDayOt(record)) {
            // Not this flag's OT to decide. Leave the day at whatever the gate says it should be.
            enforceOtGate(managed);
            return;
        }

        // The admin genuinely took the OT away. Withdraw any request already raised for the day so
        // it cannot be approved into pay behind the correction.
        overtimeService.cancelCorrectionOvertime(empNo, record.getAttendDate(),
                "OT removed by attendance correction " + record.getDecideId());
        managed.setOvertimeMins(approvedManualOt(managed));
    }

    /**
     * Whether this staging record has a claim on the day's overtime, and may therefore take it
     * away. True when the record carries OT of its own, or when it is the record that raised the
     * day's OT request. False for sibling flags on the same day that never had any OT.
     */
    private boolean ownsDayOt(EmpAttendDecideStaging record) {
        int originalOt = record.getOriginalOtMins() != null ? record.getOriginalOtMins() : 0;
        if (originalOt > 0) return true;

        Long owningDecideId = overtimeService.getCorrectionOtDecideId(
                record.getEmployee().getEmpNo(), record.getAttendDate());
        return owningDecideId != null && owningDecideId.equals(record.getDecideId());
    }

    /**
     * Reasserts the gate after a day has been re-processed from raw punches.
     *
     * {@code AttendanceService} recomputes {@code overtimeMins} from the punches on every refresh,
     * which would otherwise put ungated minutes back on a day whose OT is still waiting on the
     * overtime chain — or wipe minutes that chain has already approved.
     */
    /**
     * A day somebody has already approved keeps the overtime outcome they approved.
     *
     * <p>Approving a correction with OT raises the minutes as an overtime request, and the gate above
     * holds the register to whatever that request settles at. Approving it with no OT — the reviewer
     * took the OT away, or the day had none — raises nothing, so there was nothing left to remember
     * the decision by: the register was set to 0 once, and the next recompute from the raw punches
     * put the minutes straight back. Reprocessing September did exactly that to 109 approved days,
     * 74 hours of overtime becoming 1,487, including 10347 on 14 September whose 1,092 minutes the
     * reviewer had removed.
     *
     * <p>So when no overtime request exists but an approved correction does, the register is held
     * to the OT that correction approved — 0 when the reviewer took it away. A non-zero value here
     * is an approval from before the gate, which wrote the register directly and raised no
     * request: 52 September days (293 hours) whose approved minutes the first version of this
     * hold wiped. Minutes a later recompute finds beyond that are not lost: the OT flag comes back
     * as a pending correction, and they become payable only when someone approves them.
     */
    private void holdApprovedOutcome(EmpAttendDailySummary summary) {
        if (summary.getSummaryId() == null) return;

        OptionalInt approvedOt = stagingRepository.findByDailySummarySummaryId(summary.getSummaryId()).stream()
                .filter(s -> "APPROVED".equals(s.getDecision()))
                .mapToInt(s -> s.getDecidedOtMins() != null ? s.getDecidedOtMins() : 0)
                .max();
        if (approvedOt.isEmpty()) return;

        int current = summary.getOvertimeMins() != null ? summary.getOvertimeMins() : 0;
        int held = approvedOt.getAsInt() + approvedManualOt(summary);
        if (current != held) {
            summary.setOvertimeMins(held);
            log.info("Approved day with no overtime request: overtime_mins {} -> {} held for emp={} date={}",
                    current, held, summary.getEmployee().getEmpNo(), summary.getAttendDate());
        }
    }

    /**
     * Takes overtime off a day whose employee's salary category does not earn it. Returns true when
     * the day cannot earn overtime, so the caller stops there.
     */
    private boolean withholdOvertimeNotEarned(EmpAttendDailySummary summary) {
        if (earnsOvertime(summary)) return false;

        int current = summary.getOvertimeMins() != null ? summary.getOvertimeMins() : 0;
        if (current != 0) {
            summary.setOvertimeMins(0);
            log.info("Overtime not applicable to the salary category: overtime_mins {} -> 0 for emp={} date={}",
                    current, summary.getEmployee().getEmpNo(), summary.getAttendDate());
        }
        return true;
    }

    /**
     * Overtime a manual or employee request has had approved for this day. It is not the
     * correction's to hold or reset, so every place that sets the day back to what a correction
     * approved has to keep it.
     */
    private int approvedManualOt(EmpAttendDailySummary summary) {
        if (summary.getEmployee() == null || summary.getAttendDate() == null) return 0;
        return overtimeService.getApprovedManualOtMins(summary.getEmployee().getEmpNo(), summary.getAttendDate());
    }

    /**
     * The day's overtime that came from its punches. Approved overtime requests are on the day's total
     * already and are added back by the gate, so a correction that claimed the total would pay them twice.
     */
    private int punchOtMins(EmpAttendDailySummary summary) {
        int total = summary.getOvertimeMins() != null ? summary.getOvertimeMins() : 0;
        return total > 0 ? Math.max(0, total - approvedManualOt(summary)) : 0;
    }

    private boolean earnsOvertime(EmpAttendDailySummary summary) {
        return overtimeEligibility == null || summary.getEmployee() == null
                || overtimeEligibility.earnsOvertime(
                        summary.getEmployee().getEmpNo(), summary.getAttendDate(), summary.getStatus());
    }

    private void enforceOtGate(EmpAttendDailySummary summary) {
        String empNo = summary.getEmployee().getEmpNo();

        // A category that earns no overtime is not held to any decision about it: whatever a
        // correction approved, or an overtime request asked for, the day carries none. The request
        // is withdrawn so it cannot be approved into pay from the Overtime Approvals queue.
        if (withholdOvertimeNotEarned(summary)) {
            overtimeService.cancelCorrectionOvertime(empNo, summary.getAttendDate(),
                    "Overtime is not applicable to this employee's salary category");
            return;
        }

        String otStatus = overtimeService.getCorrectionOtStatus(empNo, summary.getAttendDate());
        if (otStatus == null) {
            holdApprovedOutcome(summary);
            return;
        }

        int gated = ("APPROVED".equals(otStatus)
                ? overtimeService.getApprovedCorrectionOtMins(empNo, summary.getAttendDate())
                : 0) + approvedManualOt(summary);

        int current = summary.getOvertimeMins() != null ? summary.getOvertimeMins() : 0;
        if (current != gated) {
            summary.setOvertimeMins(gated);
            log.info("OT gate ({}) reset overtime_mins {} -> {} for emp={} date={}",
                    otStatus, current, gated, empNo, summary.getAttendDate());
        }
    }

    private void markSummaryRejected(EmpAttendDecideStaging record) {
        EmpAttendDailySummary summary = record.getDailySummary();
        if (summary == null) return;
        Optional<EmpAttendDailySummary> opt = dailySummaryRepository.findById(summary.getSummaryId());
        if (opt.isEmpty()) return;
        EmpAttendDailySummary managed = opt.get();

        // A rejected OT flag's minutes were never accepted by anyone. Previously the raw
        // punch-derived overtime_mins stayed on the register and the day was still marked resolved,
        // so rejecting an OT flag paid the OT anyway.
        //
        // Scoped by the same ownership rule as approval: rejecting a sibling flag that carries no
        // OT of its own (MISSED_OUT, UNMATCHED_PUNCH) must not withdraw the OT request raised by
        // the OT flag on the same day.
        if (ownsDayOt(record)) {
            overtimeService.cancelCorrectionOvertime(record.getEmployee().getEmpNo(), record.getAttendDate(),
                    "Attendance correction " + record.getDecideId() + " rejected");
            managed.setOvertimeMins(approvedManualOt(managed));
        } else {
            enforceOtGate(managed);
        }

        // Count OTHER siblings still requiring attention (PENDING or EDITED)
        long pendingOther = stagingRepository.findByDailySummarySummaryId(managed.getSummaryId())
                .stream().filter(s -> ("PENDING".equals(s.getDecision()) || "EDITED".equals(s.getDecision()))
                        && !s.getDecideId().equals(record.getDecideId()))
                .count();

        if (pendingOther == 0) {
            // All sibling flags resolved — mark summary as resolved
            managed.setIsResolved(true);
            managed.setRequiresAction(false);
            managed.setActionType(null);
            managed.setResolvedBy(currentUser());
            managed.setResolvedAt(LocalDateTime.now());
        }
        dailySummaryRepository.save(managed);
    }

    // ══════════════════════════════════════════════════════════════
    // HELPERS
    // ══════════════════════════════════════════════════════════════

    private EmpAttendDecideStaging getStagingOrThrow(Long decideId) {
        return stagingRepository.findByIdWithFetches(decideId)
                .orElseThrow(() -> new ResourceNotFoundException("AttendanceDecide", "decideId", decideId));
    }

    private void assertPendingOrEdited(EmpAttendDecideStaging record) {
        if (!"PENDING".equals(record.getDecision()) && !"EDITED".equals(record.getDecision())) {
            throw new ValidationException(
                    "Record " + record.getDecideId() + " is already decided (" + record.getDecision() + ")");
        }
    }

    private String currentUser() {
        try {
            return SecurityContextHolder.getContext().getAuthentication().getName();
        } catch (Exception e) {
            return "SYSTEM";
        }
    }


    /**
     * One query for every correction-sourced OT request in the window, keyed empNo|date. Keyed on
     * the employee-day rather than decide_id because a day with several flags shares one request
     * and decide_id only records whichever flag raised it last.
     */
    private java.util.Map<String, EmpOvertime> loadOtRequests(LocalDate startDate, LocalDate endDate) {
        if (startDate == null || endDate == null) return java.util.Collections.emptyMap();
        return overtimeRepository.findCorrectionRequestsInRange(startDate, endDate).stream()
                .collect(Collectors.toMap(
                        o -> o.getEmployee().getEmpNo() + "|" + o.getOvertimeDate(),
                        o -> o,
                        (a, b) -> a));
    }

    private static boolean hasUnworkedGap(EmpAttendDecideStaging record) {
        EmpAttendDailySummary day = record.getDailySummary();
        return day != null && day.getUnworkedGapMins() != null && day.getUnworkedGapMins() > 0;
    }

    /** Each row's salary category, in one query for the whole list. */
    private java.util.Map<String, OvertimeEligibilityPolicy.Category> loadCategories(List<EmpAttendDecideStaging> rows) {
        if (overtimeEligibility == null || rows.isEmpty()) return java.util.Collections.emptyMap();
        return overtimeEligibility.categoriesOf(rows.stream()
                .map(r -> r.getEmployee().getEmpNo()).collect(Collectors.toSet()));
    }

    private AttendanceDecideResponse toResponse(EmpAttendDecideStaging r) {
        return toResponse(r, null, null);
    }

    private AttendanceDecideResponse toResponse(EmpAttendDecideStaging r, java.util.Map<String, EmpOvertime> otRequests,
                                                java.util.Map<String, OvertimeEligibilityPolicy.Category> categories) {
        EmpOvertime otRequest = otRequests != null
                ? otRequests.get(r.getEmployee().getEmpNo() + "|" + r.getAttendDate())
                : overtimeRepository.findCorrectionRequest(r.getEmployee().getEmpNo(), r.getAttendDate()).orElse(null);

        OvertimeEligibilityPolicy.Category category = null;
        if (overtimeEligibility != null) {
            category = categories != null
                    ? categories.get(r.getEmployee().getEmpNo())
                    : overtimeEligibility.categoryOf(r.getEmployee().getEmpNo());
        }

        return AttendanceDecideResponse.builder()
                .salaryCategoryName(category != null ? category.name() : null)
                .categoryEarnsOvertime(overtimeEligibility == null
                        || overtimeEligibility.categoryEarnsOvertime(category, r.getAttendDate()))
                .otApprovalStatus(otRequest != null ? otRequest.getStatus() : null)
                .otRequestId(otRequest != null ? otRequest.getOvertimeId() : null)
                .otApprovedMins(otRequest != null && "APPROVED".equals(otRequest.getStatus())
                        ? otRequest.getOtMinutes() : 0)
                .decideId(r.getDecideId())
                .summaryId(r.getDailySummary() != null ? r.getDailySummary().getSummaryId() : null)
                .empNo(r.getEmployee().getEmpNo())
                .empName(r.getEmpName() != null ? r.getEmpName() : r.getEmployee().getEmpName())
                .branchId(r.getBranch().getBranchId())
                .branchName(r.getBranch().getBranchName())
                .attendDate(r.getAttendDate())
                .shiftName(r.getShiftName() != null ? r.getShiftName() : (r.getDailySummary() != null && r.getDailySummary().getShift() != null ? r.getDailySummary().getShift().getShiftName() : null))
                .originalInTime(r.getOriginalInTime())
                .originalOutTime(r.getOriginalOutTime())
                .originalOtMins(r.getOriginalOtMins())
                .originalWorkHours(r.getOriginalWorkHours())
                .originalStatus(r.getOriginalStatus())
                .decidedInTime(r.getDecidedInTime())
                .decidedOutTime(r.getDecidedOutTime())
                .decidedOtMins(r.getDecidedOtMins())
                .decidedWorkHours(r.getDecidedWorkHours())
                .decidedStatus(r.getDecidedStatus())
                .decidedStints(AttendanceStints.fromJson(r.getDecidedStints()))
                .stintCorrection(stintCorrectionPolicy != null && stintCorrectionPolicy.appliesTo(r.getAttendDate()))
                .flagType(r.getFlagType())
                .decision(r.getDecision())
                .decidedBy(r.getDecidedBy())
                .decidedAt(r.getDecidedAt())
                .adminRemarks(r.getAdminRemarks())
                .createdDateTime(r.getCreatedDateTime())
                .updatedDateTime(r.getUpdatedDateTime())
                .build();
    }

    /**
     * Fires an async monthly re-consolidation for the employee + month so that
     * {@code emp_attend_monthly_summary} stays in sync after a decide action changes the
     * daily status. Runs in a separate thread; never blocks the HTTP response.
     */
    private void scheduleMonthlyReconsolidation(String empNo, LocalDate attendDate) {
        // Intentionally empty: see AttendanceService.scheduleMonthlyReconsolidation. The daily-record
        // listener flags the summary stale and re-aggregates it after commit.
        log.trace("Monthly summary refresh for emp={} {} is handled by AttendanceChangeTracker", empNo, attendDate);
    }
}
