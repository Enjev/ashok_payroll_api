package com.jeevantech.payroll.service.attendance;

import com.jeevantech.payroll.dto.request.tams.AttendanceDecideRequest;
import com.jeevantech.payroll.dto.response.tams.AttendanceDecideResponse;
import com.jeevantech.payroll.entity.employee.EmpJobDetail;
import com.jeevantech.payroll.entity.tams.EmpAttendDailySummary;
import com.jeevantech.payroll.entity.tams.EmpAttendDecideStaging;
import com.jeevantech.payroll.exception.ResourceNotFoundException;
import com.jeevantech.payroll.exception.ValidationException;
import com.jeevantech.payroll.repository.employee.EmpJobDetailRepository;
import com.jeevantech.payroll.repository.tams.EmpAttendDailySummaryRepository;
import com.jeevantech.payroll.repository.tams.EmpAttendDecideStagingRepository;
import com.jeevantech.payroll.repository.tams.EmpShiftRosterRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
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
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class AttendanceDecideService {

    // Overtime threshold: only OT >= 60 mins is shown in decide page
    private static final int OT_THRESHOLD_MINS = 60;

    private final EmpAttendDecideStagingRepository stagingRepository;
    private final EmpAttendDailySummaryRepository dailySummaryRepository;
    private final EmpJobDetailRepository jobDetailRepository;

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
    @Transactional
    public void syncStagingForSummary(EmpAttendDailySummary summary) {
        if (summary == null) return;

        List<String> flagsToCreate = detectFlags(summary);

        if (flagsToCreate.isEmpty()) {
            // No flags — remove any stale pending staging records for this summary
            // (e.g., punch was corrected and anomaly is resolved)
            List<EmpAttendDecideStaging> existing = stagingRepository.findByDailySummarySummaryId(summary.getSummaryId());
            existing.stream()
                    .filter(s -> "PENDING".equals(s.getDecision()))
                    .forEach(stagingRepository::delete);
            
            // Gateway unlock: Normal record, no action required
            summary.setRequiresAction(false);
            summary.setIsResolved(true);
            summary.setActionType(null);
            dailySummaryRepository.save(summary);

            log.debug("No flags for summary {}, cleared any stale pending staging records", summary.getSummaryId());
            return;
        }

        // Gateway lock: Anomalies found, lock the summary until HR decides
        summary.setRequiresAction(true);
        summary.setIsResolved(false);
        summary.setActionType(flagsToCreate.get(0)); // Store primary flag
        dailySummaryRepository.save(summary);

        for (String flag : flagsToCreate) {
            upsertStagingRecord(summary, flag);
        }

        log.info("Synced {} staging flag(s) for emp={} date={}", flagsToCreate.size(),
                summary.getEmployee().getEmpNo(), summary.getAttendDate());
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
            if (summary.getFirstInTime() != null && summary.getLastOutTime() == null) {
                flags.add("MISSED_OUT");
            } else if (summary.getFirstInTime() == null && summary.getLastOutTime() != null) {
                flags.add("MISSED_IN");
            } else {
                flags.add("ANOMALY");
            }
            return flags; // Anomaly records — return early, no further flags needed
        }

        // Holiday punch (punched on a holiday)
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

            // Overtime >= threshold
            int otMins = summary.getOvertimeMins() != null ? summary.getOvertimeMins() : 0;
            if (otMins >= OT_THRESHOLD_MINS) {
                flags.add("OT_ABOVE_THRESHOLD");
            }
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

    /** Upsert a staging record: if one already exists and is PENDING, refresh it. If APPROVED/EDITED/REJECTED, leave it alone. */
    private void upsertStagingRecord(EmpAttendDailySummary summary, String flagType) {
        Optional<EmpAttendDecideStaging> existing =
                stagingRepository.findByDailySummarySummaryIdAndFlagType(summary.getSummaryId(), flagType);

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
                    .originalOtMins(summary.getOvertimeMins() != null ? summary.getOvertimeMins() : 0)
                    .originalWorkHours(summary.getTotalWorkHours())
                    .originalStatus(summary.getStatus())
                    .flagType(flagType)
                    .decision("PENDING")
                    .shiftName(summary.getShift() != null ? summary.getShift().getShiftName() : null)
                    .empName(summary.getEmployee().getEmpName())
                    .build();
            stagingRepository.save(record);
        }
    }

    private void refreshOriginalValues(EmpAttendDecideStaging record, EmpAttendDailySummary summary) {
        record.setOriginalInTime(summary.getFirstInTime());
        record.setOriginalOutTime(summary.getLastOutTime());
        record.setOriginalOtMins(summary.getOvertimeMins() != null ? summary.getOvertimeMins() : 0);
        record.setOriginalWorkHours(summary.getTotalWorkHours());
        record.setOriginalStatus(summary.getStatus());
        record.setShiftName(summary.getShift() != null ? summary.getShift().getShiftName() : null);
    }

    // ══════════════════════════════════════════════════════════════
    // READ — pending and history
    // ══════════════════════════════════════════════════════════════

    @Transactional(readOnly = true)
    public List<AttendanceDecideResponse> getPendingRecords(
            LocalDate startDate, LocalDate endDate, String search,
            Integer branchId, Integer departmentId, Integer designationId, Integer categoryId) {

        List<EmpAttendDecideStaging> records = (branchId != null)
                ? stagingRepository.findPendingByDateRangeAndBranch(startDate, endDate, branchId)
                : stagingRepository.findPendingByDateRange(startDate, endDate);

        return records.stream()
                .filter(r -> matchesFilters(r, departmentId, designationId, categoryId))
                .filter(r -> matchesSearch(r, search))
                .map(this::toResponse)
                .collect(Collectors.toList());
    }

    @Transactional(readOnly = true)
    public List<AttendanceDecideResponse> getPendingForEmployees(
            List<String> empNos, LocalDate startDate, LocalDate endDate) {
        return stagingRepository.findPendingByEmployeesAndDateRange(empNos, startDate, endDate)
                .stream().map(this::toResponse).collect(Collectors.toList());
    }

    @Transactional(readOnly = true)
    public List<AttendanceDecideResponse> getHistoryRecords(
            LocalDate startDate, LocalDate endDate, String search,
            Integer branchId, Integer departmentId, Integer designationId, Integer categoryId) {

        List<EmpAttendDecideStaging> records = (branchId != null)
                ? stagingRepository.findAllByDateRangeAndBranch(startDate, endDate, branchId)
                : stagingRepository.findAllByDateRange(startDate, endDate);

        return records.stream()
                .filter(r -> matchesFilters(r, departmentId, designationId, categoryId))
                .filter(r -> matchesSearch(r, search))
                .map(this::toResponse)
                .collect(Collectors.toList());
    }

    // ══════════════════════════════════════════════════════════════
    // DECISIONS
    // ══════════════════════════════════════════════════════════════

    /**
     * APPROVE — keep original values, mark as decided, apply to daily summary.
     */
    @Transactional
    public AttendanceDecideResponse approve(Long decideId, String adminRemarks) {
        EmpAttendDecideStaging record = getStagingOrThrow(decideId);
        assertPending(record);

        record.setDecision("APPROVED");
        record.setDecidedBy(currentUser());
        record.setDecidedAt(LocalDateTime.now());
        record.setAdminRemarks(adminRemarks);

        // Decided values = original values
        record.setDecidedInTime(record.getOriginalInTime());
        record.setDecidedOutTime(record.getOriginalOutTime());
        record.setDecidedOtMins(record.getOriginalOtMins());
        record.setDecidedWorkHours(record.getOriginalWorkHours());
        record.setDecidedStatus(record.getOriginalStatus());

        record = stagingRepository.save(record);

        // Update the daily summary to mark it as decided (no value change needed for approve)
        applyDecisionToSummary(record);

        log.info("Approved decide record {} for emp={} date={}", decideId,
                record.getEmployee().getEmpNo(), record.getAttendDate());
        return toResponse(record);
    }

    /**
     * EDIT — admin overrides punch times, OT, and/or status, then applies to daily summary.
     */
    @Transactional
    public AttendanceDecideResponse edit(Long decideId, AttendanceDecideRequest req) {
        EmpAttendDecideStaging record = getStagingOrThrow(decideId);
        assertPending(record);

        // Apply overrides — fallback to original if not provided
        LocalTime decidedIn  = req.getDecidedInTime()  != null ? req.getDecidedInTime()  : record.getOriginalInTime();
        LocalTime decidedOut = req.getDecidedOutTime() != null ? req.getDecidedOutTime() : record.getOriginalOutTime();
        Integer   decidedOt  = req.getDecidedOtMins()  != null ? req.getDecidedOtMins()  : record.getOriginalOtMins();
        String    decidedSt  = req.getDecidedStatus()  != null ? req.getDecidedStatus()  : record.getOriginalStatus();

        // Recalculate work hours if both punch times present
        BigDecimal decidedHours = null;
        if (decidedIn != null && decidedOut != null) {
            long mins = Duration.between(decidedIn, decidedOut).toMinutes();
            if (mins < 0) mins += 24 * 60; // handle midnight crossing
            decidedHours = BigDecimal.valueOf(mins).divide(BigDecimal.valueOf(60), 2, RoundingMode.HALF_UP);
        }

        record.setDecidedInTime(decidedIn);
        record.setDecidedOutTime(decidedOut);
        record.setDecidedOtMins(decidedOt);
        record.setDecidedWorkHours(decidedHours);
        record.setDecidedStatus(decidedSt);
        record.setDecision("EDITED");
        record.setDecidedBy(currentUser());
        record.setDecidedAt(LocalDateTime.now());
        record.setAdminRemarks(req.getAdminRemarks());

        record = stagingRepository.save(record);

        // Apply decided values to the daily summary
        applyDecisionToSummary(record);

        log.info("Edited decide record {} for emp={} date={} — in={} out={} OT={}mins",
                decideId, record.getEmployee().getEmpNo(), record.getAttendDate(),
                decidedIn, decidedOut, decidedOt);
        return toResponse(record);
    }

    /**
     * REJECT — mark as rejected. Record will be hidden from the register.
     */
    @Transactional
    public AttendanceDecideResponse reject(Long decideId, String adminRemarks) {
        EmpAttendDecideStaging record = getStagingOrThrow(decideId);
        assertPending(record);

        record.setDecision("REJECTED");
        record.setDecidedBy(currentUser());
        record.setDecidedAt(LocalDateTime.now());
        record.setAdminRemarks(adminRemarks);

        record = stagingRepository.save(record);

        // Mark daily summary as rejected-in-decide
        markSummaryRejected(record);

        log.info("Rejected decide record {} for emp={} date={}", decideId,
                record.getEmployee().getEmpNo(), record.getAttendDate());
        return toResponse(record);
    }

    // ── Bulk operations ──

    @Transactional
    public List<AttendanceDecideResponse> bulkApprove(List<Long> decideIds, String adminRemarks) {
        List<EmpAttendDecideStaging> records = stagingRepository.findByDecideIdIn(decideIds);
        List<AttendanceDecideResponse> results = new ArrayList<>();
        for (EmpAttendDecideStaging r : records) {
            if ("PENDING".equals(r.getDecision())) {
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
            if ("PENDING".equals(r.getDecision())) {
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
            if ("PENDING".equals(r.getDecision())) {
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

        record.setDecision("PENDING");
        record.setDecidedBy(null);
        record.setDecidedAt(null);
        record.setAdminRemarks(null);
        record.setDecidedInTime(null);
        record.setDecidedOutTime(null);
        record.setDecidedOtMins(null);
        record.setDecidedWorkHours(null);
        record.setDecidedStatus(null);
        record = stagingRepository.save(record);

        // Revert summary to requiresAction
        EmpAttendDailySummary summary = record.getDailySummary();
        if (summary != null) {
            Optional<EmpAttendDailySummary> opt = dailySummaryRepository.findById(summary.getSummaryId());
            if (opt.isPresent()) {
                EmpAttendDailySummary managed = opt.get();
                managed.setIsResolved(false);
                managed.setResolvedBy(null);
                managed.setResolvedAt(null);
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
     */
    private void applyDecisionToSummary(EmpAttendDecideStaging record) {
        EmpAttendDailySummary summary = record.getDailySummary();
        if (summary == null) return;

        // Refresh from DB to get the managed entity
        Optional<EmpAttendDailySummary> opt = dailySummaryRepository.findById(summary.getSummaryId());
        if (opt.isEmpty()) return;
        EmpAttendDailySummary managed = opt.get();

        if ("EDITED".equals(record.getDecision())) {
            if (record.getDecidedInTime()  != null) managed.setFirstInTime(record.getDecidedInTime());
            if (record.getDecidedOutTime() != null) managed.setLastOutTime(record.getDecidedOutTime());
            if (record.getDecidedOtMins()  != null) managed.setOvertimeMins(record.getDecidedOtMins());
            if (record.getDecidedWorkHours() != null) managed.setTotalWorkHours(record.getDecidedWorkHours());
            if (record.getDecidedStatus()  != null) managed.setStatus(record.getDecidedStatus());
        }

        // Only mark resolved if no OTHER pending staging records exist for this summary
        long pendingOther = stagingRepository.findByDailySummarySummaryId(managed.getSummaryId())
                .stream().filter(s -> "PENDING".equals(s.getDecision()) && !s.getDecideId().equals(record.getDecideId()))
                .count();

        if (pendingOther == 0) {
            managed.setIsResolved(true);
            managed.setResolvedBy(record.getDecidedBy());
            managed.setResolvedAt(record.getDecidedAt());
        }

        dailySummaryRepository.save(managed);
    }

    private void markSummaryRejected(EmpAttendDecideStaging record) {
        EmpAttendDailySummary summary = record.getDailySummary();
        if (summary == null) return;
        Optional<EmpAttendDailySummary> opt = dailySummaryRepository.findById(summary.getSummaryId());
        if (opt.isEmpty()) return;
        EmpAttendDailySummary managed = opt.get();
        
        long pendingOther = stagingRepository.findByDailySummarySummaryId(managed.getSummaryId())
                .stream().filter(s -> "PENDING".equals(s.getDecision()) && !s.getDecideId().equals(record.getDecideId()))
                .count();

        if (pendingOther == 0) {
            // Mark resolved=true so it is excluded from pending view, but keep original status
            managed.setIsResolved(true);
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

    private void assertPending(EmpAttendDecideStaging record) {
        if (!"PENDING".equals(record.getDecision())) {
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

    private boolean matchesFilters(EmpAttendDecideStaging r,
                                   Integer departmentId, Integer designationId, Integer categoryId) {
        if (departmentId == null && designationId == null && categoryId == null) return true;
        EmpJobDetail job = r.getEmployee().getJobDetail();
        if (job == null) return false;
        if (departmentId  != null && (job.getDepartment()  == null || !departmentId.equals(job.getDepartment().getLookupId())))  return false;
        if (designationId != null && (job.getDesignation() == null || !designationId.equals(job.getDesignation().getLookupId()))) return false;
        if (categoryId    != null && (job.getCategory()    == null || !categoryId.equals(job.getCategory().getLookupId())))    return false;
        return true;
    }

    private boolean matchesSearch(EmpAttendDecideStaging r, String search) {
        if (search == null || search.trim().isEmpty()) return true;
        String q = search.trim().toLowerCase();
        String empNo = r.getEmployee().getEmpNo() != null ? r.getEmployee().getEmpNo().toLowerCase() : "";
        String empName = r.getEmpName() != null ? r.getEmpName().toLowerCase() : (r.getEmployee().getEmpName() != null ? r.getEmployee().getEmpName().toLowerCase() : "");
        return empNo.contains(q) || empName.contains(q);
    }

    private AttendanceDecideResponse toResponse(EmpAttendDecideStaging r) {
        return AttendanceDecideResponse.builder()
                .decideId(r.getDecideId())
                .summaryId(r.getDailySummary() != null ? r.getDailySummary().getSummaryId() : null)
                .empNo(r.getEmployee().getEmpNo())
                .empName(r.getEmpName() != null ? r.getEmpName() : r.getEmployee().getEmpName())
                .branchId(r.getBranch().getBranchId())
                .branchName(r.getBranch().getBranchName())
                .attendDate(r.getAttendDate())
                .shiftName(r.getShiftName())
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
                .flagType(r.getFlagType())
                .decision(r.getDecision())
                .decidedBy(r.getDecidedBy())
                .decidedAt(r.getDecidedAt())
                .adminRemarks(r.getAdminRemarks())
                .createdDateTime(r.getCreatedDateTime())
                .updatedDateTime(r.getUpdatedDateTime())
                .build();
    }
}
