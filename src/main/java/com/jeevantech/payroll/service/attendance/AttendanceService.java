package com.jeevantech.payroll.service.attendance;

import com.jeevantech.payroll.dto.request.tams.ConfirmPunchRequest;
import com.jeevantech.payroll.dto.request.tams.PunchRequest;
import com.jeevantech.payroll.dto.request.tams.ShiftRosterRequest;
import com.jeevantech.payroll.dto.request.tams.ManualAttendanceRequest;
import com.jeevantech.payroll.dto.response.tams.AttendanceSummaryResponse;
import com.jeevantech.payroll.dto.response.tams.PunchValidationResponse;
import com.jeevantech.payroll.dto.response.tams.ShiftRosterResponse;
import com.jeevantech.payroll.entity.employee.EmpJobDetail;
import com.jeevantech.payroll.entity.employee.EmpMaster;
import com.jeevantech.payroll.entity.master.MasterBranch;
import com.jeevantech.payroll.entity.master.MasterShift;
import com.jeevantech.payroll.entity.tams.EmpAttendDailySummary;
import com.jeevantech.payroll.entity.tams.EmpAttendRawPunch;
import com.jeevantech.payroll.entity.tams.PunchOverwriteAudit;
import com.jeevantech.payroll.repository.tams.PunchOverwriteAuditRepository;
import com.jeevantech.payroll.entity.tams.EmpLeaveRequest;
import com.jeevantech.payroll.entity.tams.EmpShiftRoster;
import com.jeevantech.payroll.exception.ResourceNotFoundException;
import com.jeevantech.payroll.exception.ValidationException;
import com.jeevantech.payroll.repository.employee.EmpMasterRepository;
import com.jeevantech.payroll.repository.master.MasterBranchRepository;
import com.jeevantech.payroll.repository.master.MasterHolidayRepository;
import com.jeevantech.payroll.repository.master.MasterShiftRepository;
import com.jeevantech.payroll.repository.tams.EmpAttendDailySummaryRepository;
import com.jeevantech.payroll.repository.tams.EmpAttendRawPunchRepository;

import com.jeevantech.payroll.repository.tams.EmpLeaveRequestRepository;
import com.jeevantech.payroll.repository.tams.EmpShiftRosterRepository;
import com.jeevantech.payroll.repository.tams.EmpPermissionRepository;
import com.jeevantech.payroll.entity.tams.EmpPermission;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.temporal.ChronoUnit;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class AttendanceService {

    private final EmpMasterRepository empMasterRepository;
    private final MasterBranchRepository branchRepository;
    private final MasterShiftRepository shiftRepository;
    private final MasterHolidayRepository holidayRepository;
    private final EmpShiftRosterRepository shiftRosterRepository;
    private final EmpAttendDailySummaryRepository dailySummaryRepository;
    private final EmpAttendRawPunchRepository punchRepository;
    private final PunchOverwriteAuditRepository punchOverwriteAuditRepository;
    private final EmpPermissionRepository permissionRepository;
    private final EmpLeaveRequestRepository leaveRequestRepository;
    private final com.jeevantech.payroll.repository.employee.EmpJobDetailRepository jobDetailRepository;

    private final PunchDirectionResolver punchDirectionResolver;
    private final AttendanceDayResolver attendanceDayResolver;

    // From the cutover date onward these decide which shift measures a day. Before it, the
    // roster still does — see ShiftInferencePolicy for why the change is dated rather than a flag.
    private final ShiftInferenceService shiftInferenceService;
    private final ActiveShiftProvider activeShiftProvider;
    private final ShiftInferencePolicy shiftInferencePolicy;

    // From its cutover date a day that holds two stints is measured by the stints, so the time
    // between them is neither worked hours nor overtime. See WorkSessions and WorkSessionPolicy.
    private final WorkSessionPolicy workSessionPolicy;

    // From its cutover date only salary categories marked "Overtime applicable" earn overtime on a
    // working day. See OvertimeEligibilityPolicy.
    private final OvertimeEligibilityPolicy overtimeEligibility;
    private final com.jeevantech.payroll.repository.tams.EmpOvertimeRepository overtimeRepository;

    // Lazy injection to avoid circular dependency (AttendanceDecideService → dailySummaryRepo)
    @org.springframework.context.annotation.Lazy
    private final AttendanceDecideService attendanceDecideService;

    // Lazy injection to avoid circular dependency (MonthlyAttendanceConsolidationService → empMasterRepository).
    // Used only to re-consolidate the monthly summary after daily records are written/deleted.
    @org.springframework.context.annotation.Lazy
    private final MonthlyAttendanceConsolidationService consolidationService;

    /**
     * A half day is four hours of actual attendance — a flat floor, not a proportion of the shift,
     * so the same day's work is worth the same on a 7-hour night shift as on an 8-hour general one.
     * Applied together with the ratio band: a day must clear both to be a half day.
     */
    static final int HALF_DAY_MIN_ATTENDED_MINS = 240;

    /**
     * Permission is capped at two hours a day. The monthly slot and hour limits are enforced when the
     * request is raised; this is the per-day ceiling applied when the day is measured, so an
     * approval that predates the cap cannot credit more than a day's worth of permission.
     */
    static final int MAX_PERMISSION_MINS_PER_DAY = 120;

    /**
     * Statuses a manual entry is allowed to write. Anything outside this set is rejected rather than
     * stored: consolidation's status switch has no branch for an unknown value, so a typo would make
     * the day contribute nothing at all — not present, not absent, not loss of pay — while still
     * counting against the month's days.
     */
    static final java.util.Set<String> ASSIGNABLE_STATUSES = java.util.Set.of(
            "PRESENT", "ABSENT", "ANOMALY", "LEAVE", "ON_DUTY",
            "HOLIDAY", "HOLIDAY_WORKED", "WEEK_OFF",
            "HALF_DAY", "HALF_DAY_LEAVE", "HALF_DAY_ON_DUTY", "HALF_DAY_PERMISSION");

    /**
     * HOLIDAY and HOLIDAY_WORKED describe a day on the branch's holiday calendar, so they are refused
     * for any other date. Skipped when the branch or repository is unknown.
     */
    static void assertHolidayStatusOnCalendar(MasterHolidayRepository holidays, String status,
                                              Integer branchId, LocalDate date) {
        if (holidays == null || branchId == null || date == null) return;
        if (!"HOLIDAY".equals(status) && !"HOLIDAY_WORKED".equals(status)) return;
        if (!holidays.isHoliday(branchId, date)) {
            throw new ValidationException(date + " is not on the holiday calendar for this branch, so it cannot be marked "
                    + ("HOLIDAY".equals(status) ? "Holiday" : "Holiday Worked")
                    + ". Add the holiday to the Holiday Calendar first.");
        }
    }

    // ==================== Shift Roster Management ====================

    @Transactional
    public ShiftRosterResponse assignShiftRoster(ShiftRosterRequest request) {
        log.info("Assigning shift roster for employee: {}", request.getEmpNo());

        EmpMaster employee = empMasterRepository.findById(request.getEmpNo())
                .orElseThrow(() -> new ResourceNotFoundException("Employee", "empNo", request.getEmpNo()));

        MasterShift shift = shiftRepository.findById(request.getShiftId())
                .orElseThrow(() -> new ResourceNotFoundException("Shift", "shiftId", request.getShiftId()));

        MasterBranch branch = branchRepository.findById(request.getBranchId())
                .orElseThrow(() -> new ResourceNotFoundException("Branch", "branchId", request.getBranchId()));

        // Close the open-ended roster row so the new one takes over from its start date. Closing it a
        // day before its own start would invert the window into a row that can never match, so that
        // case is refused rather than quietly corrupted.
        Optional<EmpShiftRoster> existingRoster = shiftRosterRepository.findActiveRosterByEmployee(request.getEmpNo());
        if (existingRoster.isPresent()) {
            EmpShiftRoster current = existingRoster.get();
            if (!request.getEffectiveFrom().isAfter(current.getEffectiveFrom())) {
                throw new ValidationException("Employee is already on shift ["
                        + (current.getShift() != null ? current.getShift().getShiftCode() : "?")
                        + "] from " + current.getEffectiveFrom()
                        + ". A new assignment must start after that date; edit the existing roster row instead.");
            }
            current.setEffectiveTo(request.getEffectiveFrom().minusDays(1));
            shiftRosterRepository.save(current);
        }

        // Overlapping rows are what make findCurrentRosterByEmployee ambiguous, and an ambiguous
        // roster used to abort punch recording outright for that employee. The roster CRUD has always
        // guarded this; this second write path did not.
        LocalDate overlapTo = request.getEffectiveTo() != null
                ? request.getEffectiveTo()
                : LocalDate.of(9999, 12, 31);
        if (shiftRosterRepository.existsOverlappingRoster(
                request.getEmpNo(), request.getEffectiveFrom(), overlapTo, null)) {
            throw new ValidationException("Employee already has a shift assignment overlapping "
                    + request.getEffectiveFrom()
                    + (request.getEffectiveTo() != null ? " to " + request.getEffectiveTo() : " onwards")
                    + ". Close or edit that assignment first.");
        }

        EmpShiftRoster roster = EmpShiftRoster.builder()
                .employee(employee)
                .shift(shift)
                .branch(branch)
                .effectiveFrom(request.getEffectiveFrom())
                .effectiveTo(request.getEffectiveTo())
                .isLocked(Boolean.TRUE.equals(request.getIsLocked()))
                .build();

        roster = shiftRosterRepository.save(roster);
        log.info("Shift roster assigned with ID: {}", roster.getRosterId());
        return mapToShiftRosterResponse(roster);
    }

    @Transactional(readOnly = true)
    public ShiftRosterResponse getCurrentShiftRoster(String empNo) {
        return shiftRosterRepository.findCurrentRosterByEmployee(empNo, LocalDate.now())
                .map(this::mapToShiftRosterResponse)
                .orElse(null);
    }

    @Transactional(readOnly = true)
    public List<ShiftRosterResponse> getShiftRosterHistory(String empNo) {
        return shiftRosterRepository.findByEmployeeEmpNo(empNo).stream()
                .map(this::mapToShiftRosterResponse)
                .collect(Collectors.toList());
    }

    // ==================== Punch Recording ====================

    // REQUIRES_NEW so a single punch's failure (e.g. from AttendanceSyncService's batch loop)
    // commits/rolls back on its own instead of marking a caller's shared transaction rollback-only.
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public AttendanceSummaryResponse recordPunch(PunchRequest request) {
        return doRecordPunch(request);
    }

    /**
     * The punch-recording body, callable from inside an existing transaction. Calling the public
     * {@link #recordPunch} from within this class would NOT start a new transaction (a self-call
     * bypasses the Spring proxy), so callers that must stay atomic with other work - the punch
     * overwrite - call this method explicitly and the intent is visible in the code.
     */
    private AttendanceSummaryResponse doRecordPunch(PunchRequest request) {
        log.info("Recording punch for employee: {} - {}", request.getEmpNo(), request.getPunchDirection());

        EmpMaster employee = empMasterRepository.findById(request.getEmpNo())
                .orElseThrow(() -> new ResourceNotFoundException("Employee", "empNo", request.getEmpNo()));

        // A-7: Validate that the employee is currently active before recording any punch
        if (!"ACTIVE".equalsIgnoreCase(employee.getStatus())) {
            throw new ValidationException("Cannot record punch: employee [" + request.getEmpNo() + "] is not active (status: " + employee.getStatus() + ")");
        }

        // Device-originated punches (e.g. eSSL sync) may not know the branch — fall back to the
        // employee's job-detail branch in that case, same resolution validatePunchConflicts() uses.
        MasterBranch branch;
        if (request.getBranchId() != null) {
            branch = branchRepository.findById(request.getBranchId())
                    .orElseThrow(() -> new ResourceNotFoundException("Branch", "branchId", request.getBranchId()));
        } else {
            EmpJobDetail job = employee.getJobDetail();
            branch = job != null ? job.getBranch() : null;
            if (branch == null) {
                throw new ResourceNotFoundException("Branch", "empNo", request.getEmpNo());
            }
        }

        LocalDateTime punchTime = request.getPunchTime() != null ? request.getPunchTime() : LocalDateTime.now();

        // The device's configured type outranks whatever the machine reported. Resolving here means
        // the stored row is already correct for every path into the engine — eSSL sync, spreadsheet
        // import and manual entry alike — and not only for the sync path that used to do it.
        String resolvedDirection = punchDirectionResolver.resolveDirection(
                request.getDeviceId(), request.getPunchDirection());
        if (!resolvedDirection.equalsIgnoreCase(request.getPunchDirection())) {
            log.debug("Punch direction for emp={} at {} recorded as {} but device [{}] is typed {} — stored as {}",
                    request.getEmpNo(), punchTime, request.getPunchDirection(),
                    request.getDeviceId(), punchDirectionResolver.deviceTypeFor(request.getDeviceId()), resolvedDirection);
        }
        // An operator-entered punch names its own day. Working it out from shift windows is right for
        // a device tap, but it could file a typed 08:45 under a neighbouring day, leaving the day the
        // operator chose with no punches to show or delete.
        LocalDate punchDate = request.getAttendDate() != null
                ? request.getAttendDate()
                : attendanceDayResolver.resolve(request.getEmpNo(), punchTime, resolvedDirection);

        // Get or create daily summary
        EmpAttendDailySummary summary = dailySummaryRepository
                .findByEmployeeEmpNoAndAttendDate(request.getEmpNo(), punchDate)
                .orElseGet(() -> createDailySummary(employee, branch, punchDate, punchTime, resolvedDirection));

        // A summary can predate the employee's roster (created by the nightly ABSENT sweep, or by
        // a punch taken while they were unassigned) and then have no shift, which silently falls
        // back to a hardcoded 8-hour day for every threshold. If a roster now covers the date,
        // adopt it. Only the null case is healed — re-stamping a day that already resolved to a
        // shift would rewrite settled attendance.
        if (summary.getShift() == null) {
            MasterShift rostered = shiftRosterRepository
                    .findCurrentRosterByEmployee(request.getEmpNo(), punchDate)
                    .map(EmpShiftRoster::getShift)
                    .orElse(null);
            if (rostered != null) {
                log.info("Adopting rostered shift [{}] for emp={} on {} (summary had none)",
                        rostered.getShiftCode(), request.getEmpNo(), punchDate);
                summary.setShift(rostered);
                if ("UNMATCHED_PUNCH".equals(summary.getActionType())) {
                    summary.setRequiresAction(false);
                    summary.setActionType(null);
                }
            }
        }

        // Resolve punch shift if provided or keep nullable/match summary
        MasterShift punchShift = null;
        if (request.getShiftId() != null) {
            punchShift = shiftRepository.findById(request.getShiftId()).orElse(null);
        } else if (summary.getShift() != null) {
            punchShift = summary.getShift();
        }

        // Create punch record
        EmpAttendRawPunch punch = EmpAttendRawPunch.builder()
                .employee(employee)
                .branch(branch)
                .punchTime(punchTime)
                .punchDirection(resolvedDirection)
                .shift(punchShift)
                .deviceId(request.getDeviceId())
                .punchLocation(request.getPunchLocation())
                .punchSource(request.getPunchSource() != null ? request.getPunchSource() : "MANUAL")
                .dailySummary(summary)
                .build();

        // Add punch to summary's list and update metrics
        summary.getPunches().add(punch);
        updateDailySummary(summary);

        // Save summary (CascadeType.ALL in EmpAttendDailySummary will automatically save the punch)
        summary = dailySummaryRepository.save(summary);

        syncCorrectionsAfterCommit(summary);

        // Map to response using the updated summary
        return mapToAttendanceSummaryResponse(summary);
    }

    @Transactional
    public AttendanceSummaryResponse overwritePunches(com.jeevantech.payroll.dto.request.tams.OverwritePunchRequest request) {
        log.info("Overwriting punches for emp={} on date={}", request.getEmpNo(), request.getAttendDate());
        if (request.getReason() == null || request.getReason().isBlank()) {
            throw new ValidationException("A reason is required to overwrite punches");
        }
        if (request.getReason().length() > 500) {
            throw new ValidationException("Reason must be at most 500 characters");
        }

        EmpMaster employee = empMasterRepository.findByEmpNoWithJobDetail(request.getEmpNo())
                .filter(e -> "ACTIVE".equals(e.getStatus()))
                .orElseThrow(() -> new ResourceNotFoundException("Active Employee", "empNo", request.getEmpNo()));
        
        EmpJobDetail job = employee.getJobDetail();
        MasterBranch branch = job != null ? job.getBranch() : null;
        if (branch == null) {
            throw new ResourceNotFoundException("Branch", "empNo", request.getEmpNo());
        }

        EmpAttendDailySummary summary = dailySummaryRepository
                .findByEmployeeEmpNoAndAttendDate(request.getEmpNo(), request.getAttendDate())
                .orElseGet(() -> dailySummaryRepository.save(
                        createDailySummary(employee, branch, request.getAttendDate(), null, null)));

        // Remember what is being replaced before it is deleted; it goes into the audit row.
        List<EmpAttendRawPunch> existingPunches = new java.util.ArrayList<>(summary.getPunches());
        String removedPunchesJson = describePunches(existingPunches);
        int removedPunchCount = existingPunches.size();

        // Remove existing punches
        for (EmpAttendRawPunch p : existingPunches) {
            summary.getPunches().remove(p);
            punchRepository.delete(p);
        }
        
        // Force an update to clear out times before adding new ones
        updateDailySummary(summary);
        summary = dailySummaryRepository.save(summary);

        // Add IN punch
        if (request.getInTime() != null) {
            doRecordPunch(PunchRequest.builder()
                    .empNo(request.getEmpNo())
                    .branchId(branch.getBranchId())
                    .punchDirection("IN")
                    .punchTime(request.getAttendDate().atTime(request.getInTime()))
                    .punchLocation(request.getRemarks())
                    .punchSource("MANUAL")
                    .attendDate(request.getAttendDate())
                    .build());
        }
        
        // Add OUT punch
        if (request.getOutTime() != null) {
            LocalDateTime out = request.getAttendDate().atTime(request.getOutTime());
            if (request.getInTime() != null && !request.getOutTime().isAfter(request.getInTime())) {
                out = out.plusDays(1);
            }
            doRecordPunch(PunchRequest.builder()
                    .empNo(request.getEmpNo())
                    .branchId(branch.getBranchId())
                    .punchDirection("OUT")
                    .punchTime(out)
                    .punchLocation(request.getRemarks())
                    .punchSource("MANUAL")
                    .attendDate(request.getAttendDate())
                    .build());
        }

        summary = dailySummaryRepository.findByEmployeeEmpNoAndAttendDate(request.getEmpNo(), request.getAttendDate())
                .orElseThrow(() -> new IllegalStateException("Summary not found after overwriting punches"));

        // Written in the same transaction as the delete/insert above: either the whole overwrite
        // and its audit row commit, or none of it does.
        writeOverwriteAudit(request, removedPunchesJson, removedPunchCount);

        if (request.getInTime() == null && request.getOutTime() == null) {
            syncCorrectionsAfterCommit(summary);
        }
        
        scheduleMonthlyReconsolidation(request.getEmpNo(), request.getAttendDate());

        return mapToAttendanceSummaryResponse(summary);
    }

    private String describePunches(List<EmpAttendRawPunch> punches) {
        List<java.util.Map<String, Object>> rows = new java.util.ArrayList<>();
        for (EmpAttendRawPunch p : punches) {
            java.util.Map<String, Object> row = new java.util.LinkedHashMap<>();
            row.put("punchId", p.getPunchId());
            row.put("punchTime", p.getPunchTime() != null ? p.getPunchTime().toString() : null);
            row.put("direction", p.getPunchDirection());
            row.put("source", p.getPunchSource());
            row.put("deviceId", p.getDeviceId());
            rows.add(row);
        }
        try {
            return new com.fasterxml.jackson.databind.ObjectMapper().writeValueAsString(rows);
        } catch (com.fasterxml.jackson.core.JsonProcessingException e) {
            // Never lose the audit row over formatting: fall back to a plain rendering.
            return rows.toString();
        }
    }

    private void writeOverwriteAudit(com.jeevantech.payroll.dto.request.tams.OverwritePunchRequest request,
                                     String removedPunchesJson, int removedPunchCount) {
        String username = null;
        String actorEmpNo = null;
        org.springframework.security.core.Authentication auth =
                org.springframework.security.core.context.SecurityContextHolder.getContext().getAuthentication();
        if (auth != null) {
            username = auth.getName();
            if (auth.getPrincipal() instanceof com.jeevantech.payroll.security.UserPrincipal up) {
                actorEmpNo = up.getEmpNo();
            }
        }
        punchOverwriteAuditRepository.save(PunchOverwriteAudit.builder()
                .empNo(request.getEmpNo())
                .attendDate(request.getAttendDate())
                .actorUsername(username)
                .actorEmpNo(actorEmpNo)
                .actionAt(LocalDateTime.now())
                .reason(request.getReason().trim())
                .oldPunches(removedPunchesJson)
                .oldPunchCount(removedPunchCount)
                .newInTime(request.getInTime())
                .newOutTime(request.getOutTime())
                .build());
        log.info("Punch overwrite audited: emp={} date={} by={} removed={} reason={}",
                request.getEmpNo(), request.getAttendDate(), username, removedPunchCount, request.getReason().trim());
    }

    @Transactional
    public AttendanceSummaryResponse deletePunch(Long punchId) {
        log.info("Deleting punch with ID: {}", punchId);
        EmpAttendRawPunch punch = punchRepository.findById(punchId)
                .orElseThrow(() -> new ResourceNotFoundException("Punch", "punchId", punchId));

        EmpAttendDailySummary summary = punch.getDailySummary();
        summary.getPunches().remove(punch);

        // updateDailySummary skips manually overridden days, so the deletion would leave the old
        // status, times and hours untouched. Removing a raw punch hands the day back to the engine.
        if (Boolean.TRUE.equals(summary.getIsManualOverride())) {
            log.info("Clearing manual override on emp={} date={} after punch {} was deleted",
                    summary.getEmployee().getEmpNo(), summary.getAttendDate(), punchId);
            summary.setIsManualOverride(false);
        }

        updateDailySummary(summary);
        summary = dailySummaryRepository.save(summary);

        syncCorrectionsAfterCommit(summary);

        // Fix 1: re-consolidate monthly summary after a punch is removed, same rationale as
        // recordManualAttendance above — punch deletion changes work hours and possibly status.
        scheduleMonthlyReconsolidation(
                summary.getEmployee().getEmpNo(), summary.getAttendDate());

        return mapToAttendanceSummaryResponse(summary);
    }

    /**
     * Helper to get the applicable shift for an employee on a given date.
     * Checks the roster first, and falls back to the dynamically assigned shift on the daily summary.
     */
    private MasterShift getApplicableShift(String empNo, LocalDate date) {
        return shiftRosterRepository.findCurrentRosterByEmployee(empNo, date)
                .map(EmpShiftRoster::getShift)
                .orElseGet(() -> dailySummaryRepository.findByEmployeeEmpNoAndAttendDate(empNo, date)
                        .map(EmpAttendDailySummary::getShift)
                        .orElse(null));
    }

    /**
     * The attendance date a punch belongs to.
     *
     * <p>Delegated to {@link AttendanceDayResolver}: a rostered shift window claims the punch first,
     * and anything no window claims falls on the 06:00-to-06:00 attendance day. The direction is
     * resolved through the device registry before the decision, so an IN reader that stamps its
     * records OUT does not push an arrival onto the previous day.
     */
    private LocalDate resolvePunchDate(String empNo, LocalDateTime punchTime, String punchDirection, String deviceId) {
        String resolved = punchDirectionResolver.resolveDirection(deviceId, punchDirection);
        return attendanceDayResolver.resolve(empNo, punchTime, resolved);
    }

    @Transactional(readOnly = true)
    public PunchValidationResponse validatePunchConflicts(String empNo, LocalDate punchDate, String punchDirection, LocalDateTime punchTime) {
        if (punchTime == null) {
            punchTime = LocalDateTime.now();
        }

        EmpMaster employee = empMasterRepository.findById(empNo)
                .orElseThrow(() -> new ResourceNotFoundException("Employee", "empNo", empNo));

        EmpJobDetail job = employee.getJobDetail();
        Integer branchId = job != null && job.getBranch() != null ? job.getBranch().getBranchId() : null;

        // 1. Validate Shift Constraints (Early In / Late Out / No Shift)
        MasterShift shift = getApplicableShift(empNo, punchDate);
        
        if (shift == null) {
            return PunchValidationResponse.builder()
                    .valid(true)
                    .conflictType("NO_SHIFT")
                    .message("No shift assigned for this date")
                    .requiresAction(true)
                    .actionType("UNMATCHED_PUNCH")
                    .build();
        }


        LocalDateTime shiftStart = punchDate.atTime(shift.getStartTime());
        LocalDateTime shiftEnd = punchDate.atTime(shift.getEndTime());
        if (Boolean.TRUE.equals(shift.getIsNextDay())) {
            shiftEnd = shiftEnd.plusDays(1);
        }

        if ("IN".equalsIgnoreCase(punchDirection)) {
            int earlyInMins = earlyInMinsOf(shift);
            if (punchTime.isBefore(shiftStart.minusMinutes(earlyInMins))) {
                return PunchValidationResponse.builder()
                        .valid(true)
                        .conflictType("EARLY_IN")
                        .message("Punching in earlier than allowed buffer")
                        .requiresAction(true)
                        .actionType("EARLY_PUNCH_IN")
                        .build();
            }
        } else if ("OUT".equalsIgnoreCase(punchDirection)) {
            int lateOutMins = lateOutMinsOf(shift);
            if (punchTime.isAfter(shiftEnd.plusMinutes(lateOutMins))) {
                return PunchValidationResponse.builder()
                        .valid(true)
                        .conflictType("LATE_OUT")
                        .message("Punching out later than allowed buffer")
                        .requiresAction(true)
                        .actionType("LATE_PUNCH_OUT")
                        .build();
            }
            
            // For OUT punches that pass shift limits, no further conflict checks (leave/holiday) are needed
            return PunchValidationResponse.builder()
                    .valid(true)
                    .conflictType("NONE")
                    .message("OUT punch allowed")
                    .requiresAction(false)
                    .build();
        }

        // 2. Validate Leaves, Holidays, and Week-offs (Only for IN punches)

        // Priority 1: Approved leave
        Optional<EmpLeaveRequest> leaveOpt = leaveRequestRepository.findApprovedLeaveOnDate(empNo, punchDate);
        if (leaveOpt.isPresent()) {
            EmpLeaveRequest leave = leaveOpt.get();
            return PunchValidationResponse.builder()
                    .valid(true)
                    .conflictType("APPROVED_LEAVE")
                    .message("Employee has approved leave on this date")
                    .requiresAction(true)
                    .actionType("WORKED_ON_LEAVE")
                    .conflictDetails(PunchValidationResponse.ConflictDetails.builder()
                            .conflictName("Approved Leave")
                            .details(leave.getLeaveType() != null ? leave.getLeaveType().getLeaveName() : null)
                            .leaveRequestId(leave.getLeaveRequestId())
                            .build())
                    .build();
        }

        // Priority 2: Holiday
        if (branchId != null && holidayRepository.isHoliday(branchId, punchDate)) {
            return PunchValidationResponse.builder()
                    .valid(true)
                    .conflictType("HOLIDAY")
                    .message("Punch date is a holiday")
                    .requiresAction(true)
                    .actionType("WORKED_ON_HOLIDAY")
                    .build();
        }

        // Priority 3: Week off
        String weekOffVal = job != null ? job.getWeekOffDay() : null;
        if (isWeekOff(punchDate, weekOffVal)) {
            return PunchValidationResponse.builder()
                    .valid(true)
                    .conflictType("WEEKOFF")
                    .message("Punch date is employee week off")
                    .requiresAction(true)
                    .actionType("WORKED_ON_WEEKOFF")
                    .build();
        }

        return PunchValidationResponse.builder()
                .valid(true)
                .conflictType("NONE")
                .message("No conflicts")
                .requiresAction(false)
                .build();
    }


    @Transactional
    public AttendanceSummaryResponse confirmPunch(ConfirmPunchRequest request) {
        // A-10: Resolve the logical attendance date FIRST using the same resolvePunchDate() logic
        // that recordPunch() uses internally. Using raw punchTime.toLocalDate() here would cause
        // validatePunchConflicts() and the requiresAction write-back to target the wrong date for
        // night-shift OUT punches that fall after midnight (e.g. 05:30 AM belongs to yesterday).
        LocalDateTime punchTime = request.getPunchTime() != null
                ? request.getPunchTime()
                : LocalDateTime.now();
        LocalDate logicalDate = resolvePunchDate(
                request.getEmpNo(), punchTime, request.getPunchDirection(), request.getDeviceId());

        PunchValidationResponse validation = validatePunchConflicts(
                request.getEmpNo(), logicalDate, request.getPunchDirection(), punchTime);

        PunchRequest punchRequest = PunchRequest.builder()
                .empNo(request.getEmpNo())
                .branchId(request.getBranchId())
                .punchDirection(request.getPunchDirection())
                .punchTime(punchTime)
                .deviceId(request.getDeviceId())
                .punchLocation(request.getPunchLocation())
                .build();

        AttendanceSummaryResponse summary = recordPunch(punchRequest);

        if (validation.isRequiresAction()) {
            // Write the flag back to the correct logical date's summary record
            dailySummaryRepository.findByEmployeeEmpNoAndAttendDate(request.getEmpNo(), logicalDate)
                    .ifPresent(summaryEntity -> {
                        summaryEntity.setRequiresAction(true);
                        summaryEntity.setActionType(validation.getActionType());
                        summaryEntity = dailySummaryRepository.save(summaryEntity);
                        
                        syncCorrectionsAfterCommit(summaryEntity);
                    });
        }

        return summary;
    }

    /**
     * The rules a manual entry must satisfy, returning its normalised status. Shared by
     * {@link #recordManualAttendance} and the manual punch approval request, so an entry that
     * would fail on approval is refused when it is raised instead of after somebody approves it.
     */
    public String validateManualAttendance(ManualAttendanceRequest request) {
        String status = request.getStatus() != null ? request.getStatus().trim().toUpperCase() : null;
        if (status == null || !ASSIGNABLE_STATUSES.contains(status)) {
            throw new ValidationException("Unknown attendance status [" + request.getStatus()
                    + "]. Allowed: " + ASSIGNABLE_STATUSES.stream().sorted().collect(Collectors.joining(", ")));
        }

        LocalDate attendDate = request.getAttendDate();
        if (attendDate.isAfter(LocalDate.now())) {
            throw new ValidationException("Attendance cannot be entered for a future date");
        }
        assertNoAttendanceYet(request.getEmpNo(), attendDate);

        Integer holidayBranchId = request.getBranchId();
        if (holidayBranchId == null && request.getEmpNo() != null) {
            holidayBranchId = empMasterRepository.findById(request.getEmpNo())
                    .map(EmpMaster::getJobDetail)
                    .map(EmpJobDetail::getBranch)
                    .map(MasterBranch::getBranchId)
                    .orElse(null);
        }
        assertHolidayStatusOnCalendar(holidayRepository, status, holidayBranchId, attendDate);

        if (request.getInTime() != null && request.getOutTime() != null
                && !"WEEK_OFF".equals(status) && !"HOLIDAY".equals(status)) {
            if (request.getInTime().equals(request.getOutTime())) {
                throw new ValidationException("In time and out time cannot be identical");
            }
            if (!request.getOutTime().isAfter(request.getInTime())) {
                // Overnight span: out time is on the next calendar day (night shift)
                Duration span = Duration.between(
                        attendDate.atTime(request.getInTime()),
                        attendDate.plusDays(1).atTime(request.getOutTime()));
                if (span.toHours() > 16) {
                    throw new ValidationException("Shift duration cannot exceed 16 hours; check in and out times");
                }
            }
        }

        if (request.getOvertimeMins() != null && request.getOvertimeMins() < 0) {
            throw new ValidationException("Overtime minutes cannot be negative");
        }
        return status;
    }

    /**
     * One attendance per employee per day, whichever shift the second entry names. A day that already
     * has both an in and an out time is complete: extra work on it is overtime. A day missing one of
     * them can still be filled in.
     */
    private void assertNoAttendanceYet(String empNo, LocalDate date) {
        dailySummaryRepository.findByEmployeeEmpNoAndAttendDate(empNo, date)
                .filter(d -> d.getFirstInTime() != null && d.getLastOutTime() != null)
                .ifPresent(d -> {
                    String shiftName = d.getShift() != null ? d.getShift().getShiftName() + ", " : "";
                    throw new ValidationException(String.format(
                            "Attendance is already recorded for %s on %s (%s%s to %s). "
                                    + "For extra work on the same day, add it as overtime.",
                            empNo, date, shiftName,
                            d.getFirstInTime().truncatedTo(ChronoUnit.MINUTES),
                            d.getLastOutTime().truncatedTo(ChronoUnit.MINUTES)));
                });
    }

    /** The branch a manual entry is booked against: the one given, else the employee's own. */
    public MasterBranch resolveManualEntryBranch(ManualAttendanceRequest request, EmpMaster employee) {
        if (request.getBranchId() != null) {
            return branchRepository.findById(request.getBranchId())
                    .orElseThrow(() -> new ResourceNotFoundException("Branch", "branchId", request.getBranchId()));
        }
        EmpJobDetail job = employee.getJobDetail();
        MasterBranch branch = job != null ? job.getBranch() : null;
        if (branch == null) {
            throw new ResourceNotFoundException("Branch", "empNo", request.getEmpNo());
        }
        return branch;
    }

    /**
     * Writes a day by hand, for the cases a device cannot cover — a site with no terminal, a
     * correction agreed after the fact, an employee whose finger never reads.
     *
     * <p>The punches are recorded <em>first</em> and the override applied afterwards. Doing it the
     * other way round meant {@code isManualOverride} was already set when the punches arrived, so
     * {@link #updateDailySummary} returned before reading them: the raw punches were stored but
     * {@code first_in_time}, {@code last_out_time} and {@code total_work_hours} stayed null. The
     * register showed a status against a blank row, and because the anomaly detector tests those same
     * null columns, every flag that guards a manual day — worked on a holiday, late in, early out,
     * overtime above the threshold — was skipped and the day auto-resolved.
     */
    @Transactional
    public AttendanceSummaryResponse recordManualAttendance(ManualAttendanceRequest request) {
        String status = validateManualAttendance(request);
        LocalDate attendDate = request.getAttendDate();

        // Before anything is written: a Staff or Trainee working day carries no overtime.
        if (request.getOvertimeMins() != null && request.getOvertimeMins() > 0 && overtimeEligibility != null
                && !overtimeEligibility.earnsOvertime(request.getEmpNo(), attendDate, status)) {
            throw new ValidationException(overtimeEligibility.notApplicableMessage(request.getEmpNo()));
        }

        EmpMaster employee = empMasterRepository.findById(request.getEmpNo())
                .orElseThrow(() -> new ResourceNotFoundException("Employee", "empNo", request.getEmpNo()));
        MasterBranch branch = resolveManualEntryBranch(request, employee);

        LocalTime inForOutCheck = request.getInTime();
        if (inForOutCheck == null) {
            Optional<EmpAttendDailySummary> preExisting = dailySummaryRepository
                    .findByEmployeeEmpNoAndAttendDate(request.getEmpNo(), attendDate);
            if (preExisting.isPresent()) {
                inForOutCheck = preExisting.get().getFirstInTime();
            }
        }

        // 1. Record the punches while the day is still computed normally, so the pair, the work hours
        //    and the late/early flags are all derived from them exactly as a device punch would be.
        //    recordPunch resolves the attendance date itself, and for a manual entry the date the
        //    operator typed is the one that must be used — so anchor both punches to it explicitly.
        if (request.getInTime() != null) {
            recordManualPunch(request, branch, "IN", attendDate.atTime(request.getInTime()));
        }
        if (request.getOutTime() != null) {
            LocalDateTime out = attendDate.atTime(request.getOutTime());
            // An out time earlier in the clock than the in time is the next morning, not a mistake:
            // that is what a night shift looks like.
            if (inForOutCheck != null && !request.getOutTime().isAfter(inForOutCheck)) {
                out = out.plusDays(1);
            }
            recordManualPunch(request, branch, "OUT", out);
        }

        EmpAttendDailySummary summary = dailySummaryRepository
                .findByEmployeeEmpNoAndAttendDate(request.getEmpNo(), attendDate)
                .orElseGet(() -> dailySummaryRepository.save(
                        createDailySummary(employee, branch, attendDate, null, null)));

        // Resolve and assign shift if missing or explicitly selected
        if (request.getShiftId() != null) {
            shiftRepository.findById(request.getShiftId()).ifPresent(summary::setShift);
        } else if (summary.getShift() == null) {
            MasterShift matchedShift = shiftRosterRepository.findCurrentRosterByEmployee(request.getEmpNo(), attendDate)
                    .map(EmpShiftRoster::getShift)
                    .orElse(null);
            if (matchedShift == null && request.getInTime() != null) {
                matchedShift = matchActiveShift(attendDate, attendDate.atTime(request.getInTime()));
            }
            if (matchedShift != null) {
                summary.setShift(matchedShift);
            }
        }

        if (summary.getShift() != null && "UNMATCHED_PUNCH".equals(summary.getActionType())) {
            summary.setRequiresAction(false);
            summary.setActionType(null);
        }

        // 2. Now stamp the operator's decision over the computed result and lock the day against
        //    recomputation. Times the punches produced are kept — they are what the operator entered.
        summary.setIsManualOverride(true);
        summary.setApprovedStints(null);
        summary.setStatus(status);

        if (request.getInTime()  != null) summary.setFirstInTime(request.getInTime());
        if (request.getOutTime() != null) summary.setLastOutTime(request.getOutTime());

        // Overtime is taken as given. It used to be silently zeroed below 60 minutes on one write path
        // and left untouched on the other, so 45 minutes entered by hand became 0 with no explanation.
        if (request.getOvertimeMins() != null) {
            if (request.getOvertimeMins() < 0) {
                throw new ValidationException("Overtime minutes cannot be negative");
            }
            summary.setOvertimeMins(request.getOvertimeMins());
        }
        if (request.getPermissionMins() != null) {
            summary.setPermissionMins(Math.min(request.getPermissionMins(), MAX_PERMISSION_MINS_PER_DAY));
        }
        if (request.getOnDutyMins() != null) {
            summary.setOnDutyMins(request.getOnDutyMins());
        }

        // Work hours follow from the pair the operator gave, so the register never shows a status
        // against an empty row.
        recomputeManualWorkHours(summary, attendDate, request);

        summary = dailySummaryRepository.save(summary);

        syncCorrectionsAfterCommit(summary);

        log.info("Manual attendance recorded for emp={} on {} as {} by hand",
                request.getEmpNo(), attendDate, status);

        // Fix 1: Kick off an async monthly re-consolidation so the monthly summary table stays in
        // sync with the daily records the operator just wrote. This runs in a separate thread so
        // it never blocks the HTTP response and never rolls back the main transaction even if the
        // monthly record is already FINALIZED (in which case the attempt is simply logged + dropped).
        scheduleMonthlyReconsolidation(request.getEmpNo(), attendDate);

        return mapToAttendanceSummaryResponse(summary);
    }

    private void recordManualPunch(ManualAttendanceRequest request, MasterBranch branch,
                                   String direction, LocalDateTime at) {
        boolean alreadyStored = dailySummaryRepository
                .findByEmployeeEmpNoAndAttendDate(request.getEmpNo(), request.getAttendDate())
                .map(EmpAttendDailySummary::getPunches)
                .map(punches -> punches.stream().anyMatch(p -> direction.equalsIgnoreCase(p.getPunchDirection())
                        && p.getPunchTime() != null
                        && p.getPunchTime().truncatedTo(ChronoUnit.MINUTES)
                                .equals(at.truncatedTo(ChronoUnit.MINUTES))))
                .orElse(false);
        if (alreadyStored) return;
        try {
            recordPunch(PunchRequest.builder()
                    .empNo(request.getEmpNo())
                    .branchId(branch.getBranchId())
                    .punchDirection(direction)
                    .punchTime(at)
                    .punchLocation(request.getRemarks())
                    .punchSource("MANUAL")
                    .shiftId(request.getShiftId())
                    .attendDate(request.getAttendDate())
                    .build());
        } catch (Exception ex) {
            // A duplicate or out-of-window punch must not lose the operator's entry; the override
            // below still records the day.
            log.warn("Manual {} punch for emp={} at {} was not stored: {}",
                    direction, request.getEmpNo(), at, ex.getMessage());
        }
    }

    private void recomputeManualWorkHours(EmpAttendDailySummary summary, LocalDate attendDate,
                                          ManualAttendanceRequest request) {
        if (summary.getFirstInTime() == null || summary.getLastOutTime() == null) {
            return;
        }
        LocalDateTime in  = attendDate.atTime(summary.getFirstInTime());
        LocalDateTime out = attendDate.atTime(summary.getLastOutTime());
        if (!out.isAfter(in)) {
            out = out.plusDays(1);
        }
        long mins = Duration.between(in, out).toMinutes();
        MasterShift shift = summary.getShift();
        if (shift != null && shift.getBreakDurationMins() != null) {
            mins = Math.max(0, mins - shift.getBreakDurationMins());
        }
        int perm = summary.getPermissionMins() != null ? summary.getPermissionMins() : 0;
        int od   = summary.getOnDutyMins()     != null ? summary.getOnDutyMins()     : 0;
        summary.setTotalWorkHours(BigDecimal.valueOf(mins + perm + od)
                .divide(BigDecimal.valueOf(60), 2, RoundingMode.HALF_UP));
    }

    MasterShift matchActiveShift(LocalDate date, LocalDateTime punchTime) {
        if (punchTime == null) return null;
        List<MasterShift> activeShifts = shiftRepository.findByIsActiveTrue();
        MasterShift bestMatch = null;
        long minDiff = Long.MAX_VALUE;

        for (MasterShift s : activeShifts) {
            if (s.getStartTime() == null) continue;
            int earlyIn = earlyInMinsOf(s);
            int halfDuration = s.getWorkDurationMins() != null ? (s.getWorkDurationMins() / 2) : 240;

            LocalDateTime windowStart = date.atTime(s.getStartTime()).minusMinutes(earlyIn);
            LocalDateTime windowEnd = date.atTime(s.getStartTime()).plusMinutes(halfDuration);
            if (Boolean.TRUE.equals(s.getIsNextDay()) && windowEnd.toLocalTime().isBefore(s.getStartTime())) {
                windowEnd = windowEnd.plusDays(1);
            }

            if (!punchTime.isBefore(windowStart) && !punchTime.isAfter(windowEnd)) {
                long diff = Math.abs(Duration.between(date.atTime(s.getStartTime()), punchTime).toMinutes());
                if (diff < minDiff) {
                    minDiff = diff;
                    bestMatch = s;
                }
            }
        }
        return bestMatch;
    }

    private EmpAttendDailySummary createDailySummary(EmpMaster employee, MasterBranch branch, LocalDate date, LocalDateTime punchTime, String punchDirection) {
        // The rostered shift is the source of truth for the day.
        //
        // This used to be the other way round: every active shift was matched against the punch
        // and the roster was only a fallback. With one General shift that happened to give the
        // right answer, but the matching windows (start - earlyIn .. start + workDuration/2)
        // overlap heavily once several shifts exist, and the tie-break is "closest start time" —
        // so an employee rostered on Shift-1 (06:00) who punched in at 08:35 matched General-1
        // (08:30) instead. The day was then stamped General-1: 510 expected minutes instead of
        // 480, and the late check ran against General-1's grace, recording a 2 h 35 m late
        // arrival as on time. Every downstream rule (grace in/out, break, OT, half-day ratio)
        // reads its thresholds off summary.shift, so picking the shift correctly here is what
        // makes all of them shift-driven.
        //
        // Shift rotation depends on this ordering absolutely: rotation's only job is to write
        // roster rows, which is worth nothing while the engine is free to ignore them.
        MasterShift shift = shiftRosterRepository.findCurrentRosterByEmployee(employee.getEmpNo(), date)
                .map(EmpShiftRoster::getShift)
                .orElse(null);

        // Fallback only for employees with no roster at all: match the punch against the active
        // shifts and take the closest start. This keeps punches usable for staff who have never
        // been assigned a shift, instead of dropping them into UNMATCHED_PUNCH.
        if (shift == null && "IN".equalsIgnoreCase(punchDirection) && punchTime != null) {
            MasterShift bestMatch = matchActiveShift(date, punchTime);
            if (bestMatch != null) {
                shift = bestMatch;
                log.debug("No roster for emp={} on {}; matched shift [{}] dynamically from the punch at {}",
                        employee.getEmpNo(), date, bestMatch.getShiftCode(), punchTime);
            }
        }

        // Check for approved Permission or On Duty
        List<EmpPermission> approvedRequests = permissionRepository.findByEmployeeEmpNoAndReqDateAndStatus(
                employee.getEmpNo(), date, "APPROVED");

        int totalPermMins = 0;
        int totalOdMins = 0;
        String odLocation = null;

        for (EmpPermission p : approvedRequests) {
            if ("PERMISSION".equals(p.getReqType())) {
                totalPermMins += p.getDurationMins();
            } else if ("ON_DUTY".equals(p.getReqType())) {
                totalOdMins += p.getDurationMins();
                odLocation = p.getClientLocation();
            }
        }

        boolean isHoliday = holidayRepository.isHoliday(branch.getBranchId(), date);
        String weekOffDay = jobDetailRepository.findByEmployee_EmpNo(employee.getEmpNo())
                .map(jd -> jd.getWeekOffDay())
                .orElse(null);
        boolean weekOff = isWeekOff(date, weekOffDay);

        String status;
        if (isHoliday) {
            status = "HOLIDAY";
        } else if (weekOff) {
            status = "WEEK_OFF";
        } else if (isApprovedFullDayLeave(employee.getEmpNo(), date)) {
            status = "LEAVE";
        } else if (totalOdMins > 0) {
            status = "ON_DUTY";
        } else {
            status = "ABSENT";
        }

        EmpAttendDailySummary newSummary = EmpAttendDailySummary.builder()
                .employee(employee)
                .branch(branch)
                .attendDate(date)
                .shift(shift)
                .status(status)
                .isLateEntry(false)
                .isEarlyExit(false)
                .overtimeMins(0)
                .permissionMins(totalPermMins)
                .onDutyMins(totalOdMins)
                .onDutyLocation(odLocation)
                .build();

        // A punch no shift can account for is worth a human's time. A date with no punch at all
        // is not: there is nothing to match, and nothing an admin could possibly correct.
        //
        // This used to fire on every shift-less day however the row was created, and the daily
        // seeder creates a row per employee per date whether or not anybody turned up. On staging
        // that produced 14,709 pending UNMATCHED_PUNCH rows — 99% of the entire correction queue —
        // every one of them with first_in_time AND last_out_time null, spread over 568 employees
        // of whom 548 have no roster row at all. The queue stopped being usable, and the flag's
        // name described the opposite of what had happened: there was no punch to match.
        if (shift == null && punchTime != null) {
            newSummary.setRequiresAction(true);
            newSummary.setActionType("UNMATCHED_PUNCH");
        }

        return newSummary;
    }

    /**
     * Brings the day's corrections up to date once this transaction has committed.
     *
     * <p>The correction sync runs in a transaction of its own, and it used to run straight away,
     * inside the punch's still-open transaction. It could not see the punch just recorded — nor, on
     * the first punch of a day, the day itself — so saving the day there failed with "Row was already
     * updated or deleted by another transaction" on every recorded punch, and corrections only
     * appeared when the day was reprocessed later. Deferring it to after the commit, and reloading
     * the day there by id, means it sees exactly what was committed.
     *
     * <p>Outside a transaction (a caller with none, or a unit test) it runs immediately, as before.
     */
    private void syncCorrectionsAfterCommit(EmpAttendDailySummary summary) {
        if (summary == null) return;
        Long summaryId = summary.getSummaryId();
        String empNo = summary.getEmployee() != null ? summary.getEmployee().getEmpNo() : null;
        java.time.LocalDate date = summary.getAttendDate();

        Runnable sync = () -> {
            try {
                if (summaryId != null) {
                    attendanceDecideService.syncStagingForSummaryId(summaryId);
                } else {
                    attendanceDecideService.syncStagingForSummary(summary);
                }
            } catch (Exception ex) {
                log.error("Correction sync FAILED - stale flags may survive on this day. Investigate rather than ignore: "
                        + "failed to sync decide staging for emp={} date={}: {}", empNo, date, ex.getMessage());
            }
        };

        if (org.springframework.transaction.support.TransactionSynchronizationManager.isSynchronizationActive()) {
            org.springframework.transaction.support.TransactionSynchronizationManager.registerSynchronization(
                    new org.springframework.transaction.support.TransactionSynchronization() {
                        @Override
                        public void afterCommit() {
                            sync.run();
                        }
                    });
        } else {
            sync.run();
        }
    }

    /**
     * The overtime the day may carry: none on a working day for an employee whose salary category
     * earns no overtime (Staff, Trainee). Their hours and status are still measured in full, and a
     * short day is still flagged — only the overtime is withheld.
     */
    private int overtimeTheDayEarns(EmpAttendDailySummary summary, long otMins) {
        if (otMins <= 0) return 0;
        if (overtimeEligibility != null && !overtimeEligibility.earnsOvertime(
                summary.getEmployee().getEmpNo(), summary.getAttendDate(), summary.getStatus())) {
            return 0;
        }
        return (int) otMins;
    }

    private boolean sessionsApply(EmpAttendDailySummary summary) {
        return workSessionPolicy != null && workSessionPolicy.appliesTo(summary.getAttendDate());
    }

    /**
     * Records the day's work sessions on the summary and returns the minutes of its first-in to
     * last-out span that were not spent at work. Zero for a day that is one session, and for any
     * day before the work-sessions cutover.
     */
    private long recordWorkSessions(EmpAttendDailySummary summary, WorkSessions.Day day, long spanMins) {
        if (!sessionsApply(summary)) return 0;

        long gap = day.isSplit() ? Math.max(0, spanMins - day.workedMinutes()) : 0;
        summary.setSessionCount(day.sessions().size());
        summary.setUnworkedGapMins((int) gap);
        return gap;
    }

    /**
     * Re-derives the day from its punches, then adds back the overtime a manual or employee request
     * has had approved for it. The derivation starts from zero, so without this step a recompute
     * would drop minutes that were approved and are being paid. A manually overridden day keeps the
     * value it was approved with, so it is left alone.
     */
    private void updateDailySummary(EmpAttendDailySummary summary) {
        boolean locked = Boolean.TRUE.equals(summary.getIsManualOverride());
        computeDailySummary(summary);
        if (!locked) {
            addApprovedManualOvertime(summary);
        }
    }

    private void addApprovedManualOvertime(EmpAttendDailySummary summary) {
        if (overtimeRepository == null || summary.getEmployee() == null || summary.getAttendDate() == null) return;

        String empNo = summary.getEmployee().getEmpNo();
        Long approved = overtimeRepository.sumApprovedManualMinutes(empNo, summary.getAttendDate());
        if (approved == null || approved <= 0) return;
        if (overtimeEligibility != null
                && !overtimeEligibility.earnsOvertime(empNo, summary.getAttendDate(), summary.getStatus())) {
            return;
        }

        int current = summary.getOvertimeMins() != null ? summary.getOvertimeMins() : 0;
        summary.setOvertimeMins(current + approved.intValue());
    }

    private void computeDailySummary(EmpAttendDailySummary summary) {
        if (Boolean.TRUE.equals(summary.getIsManualOverride())) {
            // Bypass automatic status and hours recalculation for manually overridden records
            return;
        }

        // Obey the roster on every recompute, not only when the shift happens to be null. Rotation's
        // whole job is to write roster rows; a day that keeps a shift the roster no longer says would
        // be measured against the wrong grace times, break and expected minutes for good.
        reResolveShiftFromRoster(summary);

        List<EmpPermission> approvedRequests = refreshPermissionAndOdFields(summary);
        List<EmpAttendRawPunch> punches = summary.getPunches();

        summary.setFirstInTime(null);
        summary.setLastOutTime(null);
        summary.setTotalWorkHours(null);
        summary.setIsLateEntry(false);
        summary.setIsEarlyExit(false);
        summary.setOvertimeMins(0);
        summary.setSessionCount(null);
        summary.setUnworkedGapMins(null);
        summary.setMiddayShortMins(null);
        summary.setApprovedStints(null); // put back with the approved times by the correction sync

        if (punches == null || punches.isEmpty()) {
            settleStatusWithoutPunches(summary);
            return;
        }

        punches.sort((p1, p2) -> p1.getPunchTime().compareTo(p2.getPunchTime()));

        // Device type outranks the recorded direction, and a day whose two-way terminal reported one
        // direction for every tap is read as first-tap-in / last-tap-out. Resolving at measurement
        // time rather than trusting the stored column also fixes rows written before the device was
        // registered, and rows whose direction was stored in the wrong case.
        PunchDirectionResolver.PunchPair pair = punchDirectionResolver.resolvePair(punches);
        LocalDateTime firstInTime = pair.firstIn();
        LocalDateTime lastOutTime = pair.lastOut();
        if (pair.derived()) {
            log.debug("emp={} on {}: punch pair derived from ordering (IN {} / OUT {})",
                    summary.getEmployee().getEmpNo(), summary.getAttendDate(), firstInTime, lastOutTime);
        }

        // Write LocalTime values to entity fields (DB column type is LocalTime — schema unchanged).
        // All threshold comparisons below use the full LocalDateTime to be midnight-safe.
        summary.setFirstInTime(firstInTime != null ? firstInTime.toLocalTime() : null);
        summary.setLastOutTime(lastOutTime != null ? lastOutTime.toLocalTime() : null);

        // The shift that measures this day is decided HERE, from the pair that was just resolved,
        // and not from the roster. It has to happen at this exact point: every threshold below —
        // the break, the expected minutes, grace in, grace out — is read off summary.shift, and
        // none of them has been read yet.
        applyInferredShift(summary);

        // The stints the readers show. Only the time inside them is work; for a day that is one
        // stint — nearly every day — this changes nothing.
        WorkSessions.Day workSessions = sessionsApply(summary)
                ? WorkSessions.of(punchDirectionResolver.tapsOf(punches))
                : WorkSessions.Day.empty();

        int rawPermMins   = summary.getPermissionMins() != null ? summary.getPermissionMins() : 0;
        int totalPermMins = Math.min(rawPermMins, MAX_PERMISSION_MINS_PER_DAY);
        if (rawPermMins > totalPermMins) {
            log.warn("emp={} on {}: {} approved permission minutes exceed the {}-minute daily cap; crediting {}",
                    summary.getEmployee().getEmpNo(), summary.getAttendDate(),
                    rawPermMins, MAX_PERMISSION_MINS_PER_DAY, totalPermMins);
        }
        int totalOdMins   = summary.getOnDutyMins()     != null ? summary.getOnDutyMins()     : 0;

        Optional<EmpLeaveRequest> leaveOpt = leaveRequestRepository.findApprovedLeaveOnDate(
                summary.getEmployee().getEmpNo(), summary.getAttendDate());
        boolean fullDayLeave = leaveOpt.map(lr -> isFullDayLeaveOnDate(lr, summary.getAttendDate())).orElse(false);

        // Re-derived from the calendar every time, never read back from summary.status.
        //
        // Reading it back was silently fatal: the first punch of the day arrives alone, and the
        // single-punch branches below overwrite the status with PRESENT or ANOMALY. By the time the
        // second punch triggered the recompute that actually looks at this flag, the HOLIDAY the day
        // was seeded with was already gone — so a holiday anybody worked lost its holiday status for
        // good, HOLIDAY_PUNCH never fired, and the day was paid as an ordinary present day.
        String preserveHolidayOrWeekOff = resolveCalendarStatus(summary);

        if (firstInTime != null && lastOutTime != null) {
            // Whole minutes, as the register shows the punches. Measured to the second, a day reading
            // 08:33 to 17:33 could come out one minute short and be called a half day.
            Duration duration = Duration.between(firstInTime.truncatedTo(ChronoUnit.MINUTES),
                    lastOutTime.truncatedTo(ChronoUnit.MINUTES));
            long leaveCreditMins = 0;
            if (leaveOpt.isPresent() && !fullDayLeave) {
                leaveCreditMins = resolveExpectedWorkMins(summary.getShift()) / 2;
            }
            long actualWorkMins = duration.toMinutes();
            long unworkedGapMins = recordWorkSessions(summary, workSessions, actualWorkMins);

            // Guard: a negative raw duration means the punch pair is inverted — lastOut < firstIn.
            // This can happen on historical rows where Fix 2a (PunchDirectionResolver) was not yet
            // active, or via the derived-pair path if all punches share the same direction.
            // Writing negative work hours to the DB produces a negative monthly total_work_hours and
            // a cascade of wrong salary-engine inputs. Treat the day as an anomaly instead.
            if (actualWorkMins < 0) {
                log.warn("emp={} on {}: raw punch duration is {}min (negative). " +
                         "firstIn={} lastOut={} — punch pair is inverted. " +
                         "Setting ANOMALY. Assign a shift roster to fix night-shift attribution.",
                         summary.getEmployee().getEmpNo(), summary.getAttendDate(),
                         actualWorkMins, firstInTime, lastOutTime);
                summary.setTotalWorkHours(null);
                summary.setStatus("ANOMALY");
                summary.setRequiresAction(true);
                summary.setActionType("INSUFFICIENT_HOURS");
                summary.setOvertimeMins(0);
                return;
            }

            if (summary.getShift() != null && summary.getShift().getBreakDurationMins() != null) {
                actualWorkMins -= summary.getShift().getBreakDurationMins();
                if (actualWorkMins < 0) actualWorkMins = 0;
            }
            // Attendance the employee actually gave: hours at work, approved external duty, and the
            // sanctioned half a shift a half-day leave stands for. Permission is excluded on purpose —
            // it tops a short day up towards a full one but must never be what lifts a day over the
            // half-day line, or two hours of sanctioned absence would buy half a day's wage.
            long attendedMins  = actualWorkMins + totalOdMins + leaveCreditMins;
            long effectiveMins = attendedMins + totalPermMins;

            // What the day is worth in hours and overtime is the time actually at work. Its STATUS
            // is still measured on the whole span: a mid-day gap may be work done away from any
            // reader, so it is left to the reviewer the SPLIT_SESSIONS flag sends the day to, and
            // never silently turns a present day into a half day.
            long workedMins = Math.max(0, effectiveMins - unworkedGapMins);

            BigDecimal hours = BigDecimal.valueOf(workedMins)
                    .divide(BigDecimal.valueOf(60), 2, RoundingMode.HALF_UP);
            summary.setTotalWorkHours(hours);

            int expectedWorkMins = resolveExpectedWorkMins(summary.getShift());
            double ratio = expectedWorkMins > 0 ? (double) effectiveMins / expectedWorkMins : 1.0;

            summary.setIsLateEntry(false);
            summary.setIsEarlyExit(false);
            summary.setOvertimeMins(0);

            if (summary.getShift() != null) {
                MasterShift shift = summary.getShift();

                // A-9: Use LocalDateTime for late-entry and early-exit threshold comparisons.
                // LocalTime comparison is broken for night shifts — e.g. a punch-out at 22:30 for a shift
                // ending at 06:00 would pass "22:30.isBefore(06:00) = false" and never be flagged.
                // Anchor all thresholds to attendDate; add 1 day for the shift end when isNextDay=true.
                LocalDate attendDate = summary.getAttendDate();

                evaluateLateEntry(summary, firstInTime, approvedRequests);

                // --- Early Exit ---
                LocalTime earlyExitThresholdTime = shift.getGraceOutTime() != null
                        ? shift.getGraceOutTime()
                        : shift.getEndTime();
                LocalDateTime earlyExitThresholdDt = attendDate.atTime(earlyExitThresholdTime);
                // For next-day shifts, the exit threshold is on the following calendar day
                if (Boolean.TRUE.equals(shift.getIsNextDay())) {
                    earlyExitThresholdDt = earlyExitThresholdDt.plusDays(1);
                } else if (earlyExitThresholdDt.toLocalTime().isBefore(shift.getStartTime())) {
                    // Legacy guard: endTime < startTime but isNextDay not set — treat end as next day
                    earlyExitThresholdDt = earlyExitThresholdDt.plusDays(1);
                }

                // Allow earlier exit if an approved Permission covers the departure window
                for (EmpPermission p : approvedRequests) {
                    if ("PERMISSION".equals(p.getReqType())
                            && p.getFromTime() != null && p.getToTime() != null) {
                        // Anchor permission times to attendDate; permission times may also be next-day
                        LocalDateTime permTo   = attendDate.atTime(p.getToTime());
                        LocalDateTime permFrom = attendDate.atTime(p.getFromTime());
                        if (Boolean.TRUE.equals(shift.getIsNextDay()) || earlyExitThresholdDt.toLocalDate().isAfter(attendDate)) {
                            if (p.getToTime().isBefore(shift.getStartTime())) {
                                permTo = permTo.plusDays(1);
                            }
                            if (p.getFromTime().isBefore(shift.getStartTime())) {
                                permFrom = permFrom.plusDays(1);
                            }
                        }
                        if (!permTo.isBefore(earlyExitThresholdDt) && permFrom.isBefore(earlyExitThresholdDt)) {
                            earlyExitThresholdDt = permFrom;
                        }
                    }
                }
                if (lastOutTime.isBefore(earlyExitThresholdDt)) {
                    summary.setIsEarlyExit(true);
                }
            }

            // A half day has to clear both tests: four hours of real attendance, and half the rostered
            // shift. The flat floor is what stops a short shift from making a half day cheap; the ratio
            // is what stops a long one from putting it out of reach.
            boolean clearsHalfDay = attendedMins >= HALF_DAY_MIN_ATTENDED_MINS && ratio >= 0.5;

            if (preserveHolidayOrWeekOff != null) {
                // A worked holiday is paid at twice the day rate, and the salary engine reads that
                // entitlement off HOLIDAY_WORKED. Nothing ever wrote that status, so the premium was
                // computed from a column that was permanently zero. Promoting the day here makes it
                // payable, and HOLIDAY_PUNCH still fires — so the day stays locked until HR approves it
                // and no premium is paid without a human deciding it was earned.
                if ("HOLIDAY".equals(preserveHolidayOrWeekOff) && clearsHalfDay) {
                    summary.setStatus("HOLIDAY_WORKED");
                    // The 2x premium already covers the day; paying overtime on top of it would charge
                    // the same hours to payroll twice.
                    summary.setOvertimeMins(0);
                } else {
                    summary.setStatus(preserveHolidayOrWeekOff);
                }
            } else if (fullDayLeave) {
                summary.setStatus("LEAVE");
            } else if (ratio >= 1.0 || effectiveMins
                    + graceForgivenMins(summary.getShift(), summary.getAttendDate(), firstInTime, lastOutTime)
                    >= expectedWorkMins) {
                summary.setStatus(totalOdMins > 0 ? "ON_DUTY" : "PRESENT");
                if (sessionsApply(summary) && !workSessions.isSplit()) {
                    long shortBy = shortAfterMiddayExit(summary.getShift(), punchDirectionResolver.tapsOf(punches),
                            effectiveMins + graceForgivenMins(summary.getShift(), summary.getAttendDate(),
                                    firstInTime, lastOutTime),
                            expectedWorkMins);
                    if (shortBy > 0) summary.setMiddayShortMins((int) shortBy);
                }
                long otMins = workedMins > expectedWorkMins ? (workedMins - expectedWorkMins) : 0;
                otMins = (otMins >= 60) ? otMins : 0;
                summary.setOvertimeMins(overtimeTheDayEarns(summary, otMins));
            } else if (clearsHalfDay) {
                // HALF_DAY_PERMISSION is deliberately no longer produced. Permission caps at two hours
                // and a half day starts at four, so permission can never be what accounts for the
                // missing half — naming the day after it only obscured why the time was short, and it
                // was the one half-day status that paid a full day. Such a day is a plain HALF_DAY. The
                // status stays in the enum and in consolidation for rows written before this change.
                if (leaveOpt.isPresent()) {
                    summary.setStatus("HALF_DAY_LEAVE");
                } else if (totalOdMins > 0) {
                    summary.setStatus("HALF_DAY_ON_DUTY");
                } else {
                    summary.setStatus("HALF_DAY");
                }

                long otMins = 0;
                if ("HALF_DAY".equals(summary.getStatus())) {
                    // A half day is a short day; it earns no overtime from the work-sessions cutover.
                    // Before it, time past the half-day line was paid as overtime — 237 half days
                    // and about 800 hours of it in September 2026.
                    long halfExpected = expectedWorkMins / 2;
                    if (!sessionsApply(summary) && effectiveMins > halfExpected) {
                        otMins = effectiveMins - halfExpected;
                    }
                } else {
                    otMins = workedMins > expectedWorkMins ? (workedMins - expectedWorkMins) : 0;
                }
                otMins = (otMins >= 60) ? otMins : 0;
                summary.setOvertimeMins(overtimeTheDayEarns(summary, otMins));
            } else {
                summary.setStatus("ANOMALY");
                summary.setRequiresAction(true);
                summary.setActionType("INSUFFICIENT_HOURS");
                summary.setOvertimeMins(0); // Employee worked less than half-shift, do not award overtime
            }
        } else if (summary.getFirstInTime() != null) {
            // Late arrival is knowable from the IN punch alone — it does not depend on the employee
            // having punched out. This used to be evaluated only on the both-punches path, so for
            // the whole of a working day (and permanently, on any day that ended up an anomaly)
            // isLateEntry stayed false and the shift's grace-in time was never applied.
            evaluateLateEntry(summary, firstInTime, approvedRequests);

            if (preserveHolidayOrWeekOff != null) {
                // A holiday or week off has no shift to be missing from, so a lone punch on one is not
                // an anomaly. The status holds and detectFlags raises HOLIDAY_PUNCH / WEEKOFF_PUNCH.
                summary.setStatus(preserveHolidayOrWeekOff);
            } else if (isShiftOngoing(summary)) {
                // Shift is still ongoing, do not flag as an anomaly yet.
                summary.setStatus("PRESENT");
            } else {
                summary.setStatus("ANOMALY");
                summary.setRequiresAction(true);
                summary.setActionType("MISSING_OUT_PUNCH");
            }
        } else if (summary.getLastOutTime() != null) {
            if (preserveHolidayOrWeekOff != null) {
                summary.setStatus(preserveHolidayOrWeekOff);
            } else {
                summary.setStatus("ANOMALY");
                summary.setRequiresAction(true);
                summary.setActionType("MISSING_IN_PUNCH");
            }
        } else if (totalOdMins > 0) {
            summary.setStatus("ON_DUTY");
            summary.setTotalWorkHours(BigDecimal.valueOf(totalOdMins)
                    .divide(BigDecimal.valueOf(60), 2, RoundingMode.HALF_UP));
            // A-6: Evaluate late/early flags for OD-only days when shift info is available.
            // Fix: use LocalDateTime anchored to attendDate+isNextDay for the shift end comparison
            // to correctly handle night shifts where shift.endTime < shift.startTime.
            if (summary.getShift() != null) {
                MasterShift shift = summary.getShift();
                LocalDate attendDate = summary.getAttendDate();

                LocalDateTime shiftStartDt = attendDate.atTime(shift.getStartTime());
                LocalDateTime shiftEndDt   = attendDate.atTime(shift.getEndTime());
                if (Boolean.TRUE.equals(shift.getIsNextDay())) {
                    shiftEndDt = shiftEndDt.plusDays(1);
                } else if (shiftEndDt.toLocalTime().isBefore(shift.getStartTime())) {
                    shiftEndDt = shiftEndDt.plusDays(1); // legacy guard
                }

                final LocalDateTime finalShiftStartDt = shiftStartDt;
                final LocalDateTime finalShiftEndDt   = shiftEndDt;

                // If any single approved OD request covers the full shift window, no late/early flags
                boolean fullOdCoversShift = approvedRequests.stream()
                        .filter(p -> "ON_DUTY".equals(p.getReqType()))
                        .anyMatch(p -> p.getFromTime() != null && p.getToTime() != null
                                && !attendDate.atTime(p.getFromTime()).isAfter(finalShiftStartDt)
                                && !attendDate.atTime(p.getToTime()).isBefore(finalShiftEndDt));
                if (!fullOdCoversShift) {
                    // Partial OD: check if all OD requests start after the grace-in time
                    LocalTime graceIn = shift.getGraceInTime() != null
                            ? shift.getGraceInTime() : shift.getStartTime();
                    LocalDateTime graceInDt = attendDate.atTime(graceIn);
                    boolean odStartsLate = approvedRequests.stream()
                            .filter(p -> "ON_DUTY".equals(p.getReqType()) && p.getFromTime() != null)
                            .allMatch(p -> attendDate.atTime(p.getFromTime()).isAfter(graceInDt));
                    summary.setIsLateEntry(odStartsLate);
                }
            }
        }
    }

    /**
     * The minutes a day lost inside the shift's grace windows: an arrival after the start but no later
     * than grace in, and a departure before the end but no earlier than grace out. They count towards
     * a full day only. Worked hours, overtime and the half-day line are measured on the real punches.
     *
     * <p>Each side stands alone, and a punch outside its window forgives nothing on that side.
     */
    static long graceForgivenMins(MasterShift shift, LocalDate date, LocalDateTime in, LocalDateTime out) {
        if (shift == null || shift.getStartTime() == null || in == null || out == null) return 0;
        long forgiven = 0;
        in = in.truncatedTo(ChronoUnit.MINUTES);
        out = out.truncatedTo(ChronoUnit.MINUTES);

        LocalDateTime start = date.atTime(shift.getStartTime());
        if (shift.getGraceInTime() != null && in.isAfter(start)
                && !in.isAfter(date.atTime(shift.getGraceInTime()))) {
            forgiven += Duration.between(start, in).toMinutes();
        }

        if (shift.getEndTime() != null && shift.getGraceOutTime() != null) {
            boolean nextDay = Boolean.TRUE.equals(shift.getIsNextDay())
                    || shift.getEndTime().isBefore(shift.getStartTime());
            LocalDate endDate = nextDay ? date.plusDays(1) : date;
            LocalDateTime end = endDate.atTime(shift.getEndTime());
            if (out.isBefore(end) && !out.isBefore(endDate.atTime(shift.getGraceOutTime()))) {
                forgiven += Duration.between(out, end).toMinutes();
            }
        }
        return forgiven;
    }

    /**
     * How many minutes short a full-looking day is once the time out in the middle of it is taken
     * off. The day is still measured first punch to last, so its status does not change; this only
     * sends it to a reviewer. The shift's break is allowed for, so an ordinary punched lunch counts
     * nothing. Only an OUT reader followed by an IN reader shows a departure.
     */
    static long shortAfterMiddayExit(MasterShift shift, List<WorkSessions.Tap> taps,
                                     long creditedMins, int expectedMins) {
        if (taps == null) return 0;
        List<WorkSessions.Tap> ordered = taps.stream().filter(t -> t.at() != null)
                .sorted(java.util.Comparator.comparing(WorkSessions.Tap::at)).toList();
        long away = 0;
        for (int i = 1; i < ordered.size(); i++) {
            WorkSessions.Tap left = ordered.get(i - 1);
            WorkSessions.Tap back = ordered.get(i);
            if (left.kind() == WorkSessions.Kind.OUT && back.kind() == WorkSessions.Kind.IN) {
                away += Duration.between(left.at().truncatedTo(ChronoUnit.MINUTES),
                        back.at().truncatedTo(ChronoUnit.MINUTES)).toMinutes();
            }
        }
        int breakMins = shift != null && shift.getBreakDurationMins() != null ? shift.getBreakDurationMins() : 0;
        long beyondBreak = Math.max(0, away - breakMins);
        if (beyondBreak == 0) return 0;
        return Math.max(0, expectedMins - (creditedMins - beyondBreak));
    }

    /**
     * Re-stamps the day with the shift the roster names for that date.
     *
     * <p>Every threshold the engine applies — grace in, grace out, break, expected minutes, the
     * late-out tolerance — is read off {@code summary.shift}, so the roster has to win here or it wins
     * nowhere. Rotation depends on this absolutely: rotation only writes roster rows, and a day that
     * kept a superseded shift would be judged against the wrong times for good.
     *
     * <p>A day whose roster row has since been deleted keeps the shift it already resolved to, rather
     * than losing its thresholds and silently falling back to a hardcoded eight-hour day.
     */
    private void reResolveShiftFromRoster(EmpAttendDailySummary summary) {
        MasterShift rostered = shiftRosterRepository
                .findCurrentRosterByEmployee(summary.getEmployee().getEmpNo(), summary.getAttendDate())
                .map(EmpShiftRoster::getShift)
                .orElse(null);

        // Recorded here because this is the one place the roster is already being read. The
        // divergence report needs what was ALLOCATED even on days the allocation did not change
        // the shift, and after the cutover shift_id will no longer be carrying it.
        summary.setRosteredShiftId(rostered != null ? rostered.getShiftId() : null);

        if (rostered == null) {
            return;
        }
        MasterShift current = summary.getShift();
        if (current != null && java.util.Objects.equals(current.getShiftId(), rostered.getShiftId())) {
            return;
        }
        log.info("emp={} on {}: shift re-resolved from roster, [{}] -> [{}]",
                summary.getEmployee().getEmpNo(), summary.getAttendDate(),
                current != null ? current.getShiftCode() : "none", rostered.getShiftCode());
        summary.setShift(rostered);
        summary.setShiftSource(ShiftInferenceService.Source.ROSTER.name());
        if ("UNMATCHED_PUNCH".equals(summary.getActionType())) {
            summary.setRequiresAction(false);
            summary.setActionType(null);
        }
    }

    /**
     * Decides which shift measures this day, from the punches rather than the roster.
     *
     * <p>Called once the IN/OUT pair is resolved and before any threshold is read. The mill moves
     * people between shifts to hold a minimum crew, and the roster does not follow them. Measuring
     * such a day against the shift somebody was <em>allocated</em> to is not a labelling problem:
     * a Shift-1 worker who works nights is recorded as fifteen hours late and the day lands in the
     * correction grid, even though the hours themselves were fine.
     *
     * <p>The roster takes no part in the choice — not even as a tie-break. It stays on the row as
     * {@code rostered_shift_id} so the divergence can be reported, which is what makes the
     * allocation useful, but it no longer measures anything.
     *
     * <p>Three outcomes, each recorded in {@code shift_source}:</p>
     * <ul>
     *   <li><b>INFERRED</b> — the punches matched a shift. That shift now measures the day.</li>
     *   <li><b>ROSTER</b> — before the cutover date, or no punch to match, so the roster stands.</li>
     *   <li><b>FALLBACK</b> — inference applied but produced nothing, e.g. no active shift exists
     *       at all. Whatever shift the day already had is kept rather than dropped, because a day
     *       with no shift silently falls back to a hardcoded eight hours.</li>
     * </ul>
     *
     * <p>Never throws into the caller. A day's attendance must not fail to save because the
     * matcher could not run; leaving the rostered shift in place is the safe outcome.
     */
    private void applyInferredShift(EmpAttendDailySummary summary) {
        try {
            if (!shiftInferencePolicy.appliesTo(summary.getAttendDate())) {
                // Before the cutover the roster measures the day, so re-running a closed month
                // reproduces exactly what it was paid on. reResolveShiftFromRoster already set
                // the shift and stamped ROSTER.
                return;
            }

            java.util.Optional<ShiftInferenceService.Inference> opt = shiftInferenceService.infer(
                    summary.getAttendDate(), summary.getFirstInTime(), summary.getLastOutTime(),
                    activeShiftProvider.activeShifts());

            if (opt.isEmpty()) {
                // No punch to match, or no active shift to match against. A day with no punches
                // does not need a shift at all: absence is settled by the calendar, leave and
                // on-duty, none of which read one.
                summary.setInferredShiftId(null);
                summary.setInferenceScore(null);
                if (summary.getShiftSource() == null) {
                    summary.setShiftSource(summary.getShift() != null
                            ? ShiftInferenceService.Source.FALLBACK.name()
                            : null);
                }
                return;
            }

            ShiftInferenceService.Inference inf = opt.get();
            MasterShift chosen = inf.shift();
            MasterShift previous = summary.getShift();

            summary.setInferredShiftId(chosen.getShiftId());
            summary.setInferenceScore(inf.score());
            summary.setShift(chosen);
            summary.setShiftSource(ShiftInferenceService.Source.INFERRED.name());

            boolean changed = previous == null
                    || !java.util.Objects.equals(previous.getShiftId(), chosen.getShiftId());
            if (changed) {
                log.info("emp={} on {}: shift taken from punches, [{}] -> [{}] (score {} min, {}); "
                                + "roster said [{}]",
                        summary.getEmployee().getEmpNo(), summary.getAttendDate(),
                        previous != null ? previous.getShiftCode() : "none",
                        chosen.getShiftCode(), inf.score(), inf.basis(),
                        summary.getRosteredShiftId());
            }
        } catch (Exception ex) {
            log.warn("Non-critical: shift inference failed for emp={} date={}; keeping the rostered "
                            + "shift. {}",
                    summary.getEmployee() != null ? summary.getEmployee().getEmpNo() : "?",
                    summary.getAttendDate(), ex.getMessage());
        }
    }

    /**
     * The calendar's own verdict on the date — {@code HOLIDAY}, {@code WEEK_OFF}, or null for an
     * ordinary working day. A branch holiday outranks a week off, matching the seeding order.
     */
    private String resolveCalendarStatus(EmpAttendDailySummary summary) {
        Integer branchId = summary.getBranch() != null ? summary.getBranch().getBranchId() : null;
        if (branchId != null && holidayRepository.isHoliday(branchId, summary.getAttendDate())) {
            return "HOLIDAY";
        }
        String weekOffDay = jobDetailRepository.findByEmployee_EmpNo(summary.getEmployee().getEmpNo())
                .map(EmpJobDetail::getWeekOffDay)
                .orElse(null);
        return isWeekOff(summary.getAttendDate(), weekOffDay) ? "WEEK_OFF" : null;
    }

    private List<EmpPermission> refreshPermissionAndOdFields(EmpAttendDailySummary summary) {
        List<EmpPermission> approvedRequests = permissionRepository.findByEmployeeEmpNoAndReqDateAndStatus(
                summary.getEmployee().getEmpNo(), summary.getAttendDate(), "APPROVED");
        int totalPermMins = 0;
        int totalOdMins = 0;
        String odLocation = null;
        for (EmpPermission p : approvedRequests) {
            if ("PERMISSION".equals(p.getReqType())) {
                totalPermMins += p.getDurationMins();
            } else if ("ON_DUTY".equals(p.getReqType())) {
                totalOdMins += p.getDurationMins();
                odLocation = p.getClientLocation();
            }
        }
        summary.setPermissionMins(totalPermMins);
        summary.setOnDutyMins(totalOdMins);
        summary.setOnDutyLocation(odLocation);
        return approvedRequests;
    }

    private void settleStatusWithoutPunches(EmpAttendDailySummary summary) {
        // A day holding no punches cannot have an unmatched one, so drop the flag if an earlier
        // run left it here.
        //
        // This is also what drains the rows already sitting in the queue, without a mass delete:
        // syncStagingForSummary removes any PENDING staging row whose flag detectFlags no longer
        // reports, and detectFlags only reports UNMATCHED_PUNCH while requiresAction and actionType
        // still say so. Clearing them here means the backlog resolves itself as those days are
        // next recomputed. Only this one flag is cleared — the missing-punch and insufficient-hours
        // action types describe days that do have punches, so they can never be stale here.
        if ("UNMATCHED_PUNCH".equals(summary.getActionType())) {
            summary.setRequiresAction(false);
            summary.setActionType(null);
        }

        // Same reasoning as the punched path: derive the calendar rather than trusting a status an
        // earlier recompute may have overwritten, so a holiday stays a holiday however often the day
        // is reprocessed.
        String calendar = resolveCalendarStatus(summary);
        if (calendar != null) {
            summary.setStatus(calendar);
            return;
        }
        if ("LEAVE".equals(summary.getStatus())
                || isApprovedFullDayLeave(summary.getEmployee().getEmpNo(), summary.getAttendDate())) {
            summary.setStatus("LEAVE");
            return;
        }
        if (summary.getOnDutyMins() != null && summary.getOnDutyMins() > 0) {
            summary.setStatus("ON_DUTY");
            summary.setTotalWorkHours(BigDecimal.valueOf(summary.getOnDutyMins())
                    .divide(BigDecimal.valueOf(60), 2, RoundingMode.HALF_UP));
        } else {
            summary.setStatus("ABSENT");
        }
    }

    /**
     * Late-entry flag, from the shift's {@code graceInTime} (falling back to {@code startTime}).
     *
     * <p>An approved permission covering the arrival window pushes the threshold out to the end of
     * the permission, so somebody with a sanctioned late start is not also marked late.
     *
     * <p>No shift means no threshold to compare against, so the flag is left alone rather than
     * guessed at.
     */
    private void evaluateLateEntry(EmpAttendDailySummary summary,
                                   LocalDateTime firstInTime,
                                   List<EmpPermission> approvedRequests) {
        MasterShift shift = summary.getShift();
        if (shift == null || firstInTime == null) {
            return;
        }
        LocalDate attendDate = summary.getAttendDate();

        LocalTime lateThresholdTime = shift.getGraceInTime() != null
                ? shift.getGraceInTime()
                : shift.getStartTime();
        LocalDateTime lateThresholdDt = attendDate.atTime(lateThresholdTime);

        // Extend the threshold if an approved Permission covers the late-arrival window
        for (EmpPermission p : approvedRequests) {
            if ("PERMISSION".equals(p.getReqType())
                    && p.getFromTime() != null && p.getToTime() != null) {
                LocalDateTime permFrom = attendDate.atTime(p.getFromTime());
                LocalDateTime permTo   = attendDate.atTime(p.getToTime());
                if (!permFrom.isAfter(lateThresholdDt) && permTo.isAfter(lateThresholdDt)) {
                    lateThresholdDt = permTo;
                }
            }
        }

        summary.setIsLateEntry(firstInTime.isAfter(lateThresholdDt));
    }

    private boolean isShiftOngoing(EmpAttendDailySummary summary) {
        MasterShift shift = summary.getShift();
        if (shift == null) {
            return false; // Cannot determine if shift is ongoing without a shift assignment
        }

        LocalDate attendDate = summary.getAttendDate();
        int lateOutMins = lateOutMinsOf(shift);

        LocalDateTime shiftEndDt = attendDate.atTime(shift.getEndTime());
        if (Boolean.TRUE.equals(shift.getIsNextDay())) {
            shiftEndDt = shiftEndDt.plusDays(1);
        } else if (shiftEndDt.toLocalTime().isBefore(shift.getStartTime())) {
            shiftEndDt = shiftEndDt.plusDays(1); // legacy guard
        }

        LocalDateTime maxValidOutTime = shiftEndDt.plusMinutes(lateOutMins);
        return !LocalDateTime.now().isAfter(maxValidOutTime);
    }

    /**
     * A-2: Determines if a given date is a week-off for the employee.
     * Supports comma-separated multiple week-off days stored in weekOffDay field,
     * e.g. "SUNDAY", "SATURDAY,SUNDAY", or "SATURDAY, SUNDAY".
     *
     * Fix: previously used equalsIgnoreCase on the full string, which silently ignored
     * the second day for multi-day values like "SATURDAY,SUNDAY".
     */
    private static boolean isWeekOff(LocalDate date, String weekOffDay) {
        if (weekOffDay == null || weekOffDay.isBlank()) {
            return false;
        }
        String dayName = date.getDayOfWeek().name();
        return Arrays.stream(weekOffDay.split(","))
                     .map(String::trim)
                     .anyMatch(day -> day.equalsIgnoreCase(dayName));
    }

    private boolean isApprovedFullDayLeave(String empNo, LocalDate date) {
        return leaveRequestRepository.findApprovedLeaveOnDate(empNo, date)
                .map(lr -> isFullDayLeaveOnDate(lr, date))
                .orElse(false);
    }

    private static boolean isFullDayLeaveOnDate(EmpLeaveRequest lr, LocalDate date) {
        if (date.isBefore(lr.getFromDate()) || date.isAfter(lr.getToDate())) {
            return false;
        }
        if (lr.getFromDate().equals(lr.getToDate()) && lr.getFromDate().equals(date)) {
            return "FULL".equals(lr.getFromDayPortion()) && "FULL".equals(lr.getToDayPortion());
        }
        if (date.isAfter(lr.getFromDate()) && date.isBefore(lr.getToDate())) {
            return true;
        }
        if (date.equals(lr.getFromDate())) {
            return "FULL".equals(lr.getFromDayPortion());
        }
        if (date.equals(lr.getToDate())) {
            return "FULL".equals(lr.getToDayPortion());
        }
        return false;
    }

    /**
     * Resolves the expected work duration in minutes for a shift.
     *
     * <p>Primary path: uses the pre-computed {@code workDurationMins} stored on the shift entity.</p>
     * <p>Fallback path: recomputes from start/end times using a stable reference date (Jan 1, 2000)
     * to correctly handle next-day shifts (e.g., 22:00 → 06:00). This avoids the negative-duration
     * bug that occurs when {@code Duration.between(LocalTime, LocalTime)} is used directly for
     * shifts that span midnight.</p>
     */
    // Fallbacks for the two punch-window thresholds, used ONLY when the shift leaves them unset.
    // They live here as named constants rather than as repeated literals because they used to be
    // spelled out at five call sites, where they read like deliberate rules instead of the "no
    // value configured" backstop they actually are.
    // 180, not 120: raised on deploy/staging so a night-shift punch-in up to three hours before
    // the shift starts still resolves to that shift. Kept at the value staging chose — this
    // constant only replaced the literal, it did not change the number.
    private static final int DEFAULT_EARLY_IN_MINS  = 180;  // 3h before shift start
    private static final int DEFAULT_LATE_OUT_MINS  = 360;  // 6h after shift end
    private static final int DEFAULT_EXPECTED_WORK_MINS = 8 * 60;

    /**
     * How early before {@code startTime} a punch still belongs to this shift.
     * Always the shift's own {@code earlyInMins} when set; the fallback is logged so a shift
     * missing the value shows up instead of quietly behaving differently from its neighbours.
     */
    private static int earlyInMinsOf(MasterShift shift) {
        if (shift.getEarlyInMins() != null) {
            return shift.getEarlyInMins();
        }
        log.debug("Shift [{}] has no earlyInMins configured; falling back to {} min",
                shift.getShiftCode(), DEFAULT_EARLY_IN_MINS);
        return DEFAULT_EARLY_IN_MINS;
    }

    /** How late after {@code endTime} a punch still belongs to this shift. See {@link #earlyInMinsOf}. */
    private static int lateOutMinsOf(MasterShift shift) {
        if (shift.getLateOutMins() != null) {
            return shift.getLateOutMins();
        }
        log.debug("Shift [{}] has no lateOutMins configured; falling back to {} min",
                shift.getShiftCode(), DEFAULT_LATE_OUT_MINS);
        return DEFAULT_LATE_OUT_MINS;
    }

    private static int resolveExpectedWorkMins(MasterShift shift) {
        if (shift == null) {
            // A-4: Log a warning when no shift is assigned — defaulting to 8 hours
            // may skew late-entry and status ratio calculations.
            org.slf4j.LoggerFactory.getLogger(AttendanceService.class)
                    .debug("No shift assigned for daily summary — defaulting expected work mins to {} (8h)",
                            DEFAULT_EXPECTED_WORK_MINS);
            return DEFAULT_EXPECTED_WORK_MINS;
        }
        if (shift.getWorkDurationMins() != null && shift.getWorkDurationMins() > 0) {
            return shift.getWorkDurationMins();
        }
        // A-8: Fallback — workDurationMins is null/0 (e.g. legacy data or failed migration).
        // Must use LocalDateTime with a stable reference date to correctly compute next-day shift duration.
        // Duration.between(LocalTime, LocalTime) gives negative minutes for night shifts like 22:00→06:00.
        LocalDate refDate = LocalDate.of(2000, 1, 1);
        LocalDateTime startDt = refDate.atTime(shift.getStartTime());
        LocalDateTime endDt   = refDate.atTime(shift.getEndTime());
        if (Boolean.TRUE.equals(shift.getIsNextDay())) {
            endDt = endDt.plusDays(1);
        } else if (startDt.isAfter(endDt)) {
            // Legacy guard: startTime > endTime but isNextDay was not set — treat as next-day
            org.slf4j.LoggerFactory.getLogger(AttendanceService.class)
                    .warn("Shift [{}] has startTime {} after endTime {} but isNextDay=false. " +
                          "Treating as next-day for workDurationMins fallback calculation.",
                            shift.getShiftId(), shift.getStartTime(), shift.getEndTime());
            endDt = endDt.plusDays(1);
        }
        int gross = (int) Duration.between(startDt, endDt).toMinutes();
        int br    = shift.getBreakDurationMins() != null ? shift.getBreakDurationMins() : 0;
        int net   = gross - br;
        return net > 0 ? net : DEFAULT_EXPECTED_WORK_MINS;
    }

    /**
     * Ensures a daily summary exists and recomputes status from punches, leave, holiday, week-off, permission, and OD.
     */
    @Transactional
    public AttendanceSummaryResponse refreshDailyAttendance(String empNo, LocalDate date) {
        EmpMaster employee = empMasterRepository.findByEmpNoWithJobDetail(empNo)
                .orElseThrow(() -> new ResourceNotFoundException("Employee", "empNo", empNo));
        if (!"ACTIVE".equalsIgnoreCase(employee.getStatus())) {
            throw new ValidationException("Employee is not active");
        }
        EmpJobDetail job = employee.getJobDetail();
        if (job == null || job.getBranch() == null) {
            throw new ValidationException("Employee has no job detail or branch");
        }
        if (job.getDateOfJoining() != null && date.isBefore(job.getDateOfJoining())) {
            throw new ValidationException("Date is before employee date of joining");
        }
        MasterBranch branch = job.getBranch();
        EmpAttendDailySummary summary = dailySummaryRepository
                .findByEmployeeEmpNoAndAttendDate(empNo, date)
                .orElseGet(() -> createDailySummary(employee, branch, date, null, null));
        updateDailySummary(summary);
        summary = dailySummaryRepository.save(summary);

        // Sync flagged records to the decide staging table
        syncCorrectionsAfterCommit(summary);

        return mapToAttendanceSummaryResponse(summary);
    }

    // ==================== Attendance Summary ====================

    @Transactional(readOnly = true)
    public AttendanceSummaryResponse getDailySummary(String empNo, LocalDate date) {
        EmpAttendDailySummary summary = dailySummaryRepository.findByEmployeeEmpNoAndAttendDate(empNo, date)
                .orElseThrow(() -> new ResourceNotFoundException("AttendanceSummary", "empNo-date", empNo + "-" + date));
        return mapToAttendanceSummaryResponse(summary);
    }

    @Transactional(readOnly = true)
    public List<AttendanceSummaryResponse> getMonthlyAttendance(String empNo, Integer year, Integer month) {
        // No isReadyForRegister gate: the calendar is where HR deletes punches. Hiding a day that
        // needs action (e.g. after one punch of a pair is deleted) or today's day would strand the
        // remaining punches with no menu to remove them.
        return dailySummaryRepository.findByEmployeeAndMonth(empNo, year, month).stream()
                .map(this::mapToAttendanceSummaryResponse)
                .collect(Collectors.toList());
    }

    @Transactional(readOnly = true)
    public List<AttendanceSummaryResponse> getAttendanceByDateRange(String empNo, LocalDate startDate, LocalDate endDate) {
        return dailySummaryRepository.findByEmployeeAndDateRange(empNo, startDate, endDate).stream()
                .filter(this::isReadyForRegister)
                .map(this::mapToAttendanceSummaryResponse)
                .collect(Collectors.toList());
    }

    @Transactional(readOnly = true)
    public List<AttendanceSummaryResponse> getAllEmployeeAttendanceByDateRange(LocalDate startDate, LocalDate endDate) {
        LocalDate lastReady = lastRegisterDate(endDate);
        if (startDate.isAfter(lastReady)) {
            return List.of();
        }
        return summariesWithPunches(startDate, lastReady).stream()
                .filter(this::isReadyForRegister)
                .map(this::mapToAttendanceSummaryResponse)
                .collect(Collectors.toList());
    }

    @Transactional(readOnly = true)
    public List<AttendanceSummaryResponse> getAttendanceForReportingEmployeesByDateRange(String managerEmpNo, LocalDate startDate, LocalDate endDate) {
        // Fetch all employees reporting to this manager
        List<String> reportingEmpNos = jobDetailRepository.findByReportsTo(managerEmpNo).stream()
                .map(job -> job.getEmployee().getEmpNo())
                .collect(Collectors.toList());
        
        // Also include the manager's own attendance
        reportingEmpNos.add(managerEmpNo);

        return dailySummaryRepository.findByEmployeeInAndDateRange(reportingEmpNos, startDate, endDate).stream()
                .filter(this::isReadyForRegister)
                .map(this::mapToAttendanceSummaryResponse)
                .collect(Collectors.toList());
    }

    @Transactional(readOnly = true)
    public List<AttendanceSummaryResponse> getAttendanceForEmployeesByDateRange(List<String> empNos, LocalDate startDate, LocalDate endDate) {
        if (empNos == null || empNos.isEmpty()) return List.of();
        return dailySummaryRepository.findByEmployeeInAndDateRange(empNos, startDate, endDate).stream()
                .filter(this::isReadyForRegister)
                .map(this::mapToAttendanceSummaryResponse)
                .collect(Collectors.toList());
    }

    @Transactional(readOnly = true)
    public List<AttendanceSummaryResponse> getAllEmployeeAttendanceByDateRange(
            LocalDate startDate, LocalDate endDate,
            Integer departmentId, Integer designationId, Integer categoryId, Integer branchId) {
        return getAllEmployeeAttendanceByDateRange(startDate, endDate, departmentId, designationId, categoryId, branchId, null);
    }

    @Transactional(readOnly = true)
    public List<AttendanceSummaryResponse> getAllEmployeeAttendanceByDateRange(
            LocalDate startDate, LocalDate endDate,
            Integer departmentId, Integer designationId, Integer categoryId, Integer branchId, Integer divisionId) {
        LocalDate lastReady = lastRegisterDate(endDate);
        if (startDate.isAfter(lastReady)) {
            return List.of();
        }
        return summariesWithPunches(startDate, lastReady).stream()
                .filter(summary -> matchesAttendanceFilters(summary, departmentId, designationId, categoryId, branchId, divisionId))
                .filter(this::isReadyForRegister)
                .map(this::mapToAttendanceSummaryResponse)
                .collect(Collectors.toList());
    }

    @Transactional(readOnly = true)
    public List<AttendanceSummaryResponse> getAttendanceForReportingEmployeesByDateRange(
            String managerEmpNo, LocalDate startDate, LocalDate endDate,
            Integer departmentId, Integer designationId, Integer categoryId, Integer branchId) {
        return getAttendanceForReportingEmployeesByDateRange(managerEmpNo, startDate, endDate, departmentId, designationId, categoryId, branchId, null);
    }

    @Transactional(readOnly = true)
    public List<AttendanceSummaryResponse> getAttendanceForReportingEmployeesByDateRange(
            String managerEmpNo, LocalDate startDate, LocalDate endDate,
            Integer departmentId, Integer designationId, Integer categoryId, Integer branchId, Integer divisionId) {
        List<String> reportingEmpNos = jobDetailRepository.findByReportsTo(managerEmpNo).stream()
                .map(job -> job.getEmployee().getEmpNo())
                .collect(Collectors.toList());
        reportingEmpNos.add(managerEmpNo);

        return dailySummaryRepository.findByEmployeeInAndDateRange(reportingEmpNos, startDate, endDate).stream()
                .filter(summary -> matchesAttendanceFilters(summary, departmentId, designationId, categoryId, branchId, divisionId))
                .filter(this::isReadyForRegister)
                .map(this::mapToAttendanceSummaryResponse)
                .collect(Collectors.toList());
    }

    private List<EmpAttendDailySummary> summariesWithPunches(LocalDate startDate, LocalDate endDate) {
        List<EmpAttendDailySummary> summaries = dailySummaryRepository.findAllByDateRange(startDate, endDate);
        dailySummaryRepository.loadPunchesByDateRange(startDate, endDate);
        return summaries;
    }

    private boolean matchesAttendanceFilters(EmpAttendDailySummary summary,
                                             Integer departmentId, Integer designationId,
                                             Integer categoryId, Integer branchId, Integer divisionId) {
        EmpJobDetail job = summary.getEmployee().getJobDetail();
        if (job == null) {
            return departmentId == null && designationId == null && categoryId == null && branchId == null && divisionId == null;
        }
        if (branchId != null && (job.getBranch() == null || !branchId.equals(job.getBranch().getBranchId()))) {
            return false;
        }
        if (divisionId != null && (job.getDivision() == null || !divisionId.equals(job.getDivision().getLookupId()))) {
            return false;
        }
        if (departmentId != null && (job.getDepartment() == null || !departmentId.equals(job.getDepartment().getLookupId()))) {
            return false;
        }
        if (designationId != null && (job.getDesignation() == null || !designationId.equals(job.getDesignation().getLookupId()))) {
            return false;
        }
        if (categoryId != null) {
            boolean matchesSalaryCategory = job.getSalaryCategory() != null && categoryId.equals(job.getSalaryCategory().getId());
            boolean matchesCommonCategory = job.getCategory() != null && categoryId.equals(job.getCategory().getLookupId());
            if (!matchesSalaryCategory && !matchesCommonCategory) {
                return false;
            }
        }
        return true;
    }

    @Transactional
    public AttendanceSummaryResponse processDailySummary(String empNo, LocalDate date) {
        log.info("Processing daily summary for employee: {} on {}", empNo, date);
        return refreshDailyAttendance(empNo, date);
    }

    @Transactional
    public void reprocessDailySummaryIfExists(String empNo, LocalDate date) {
        dailySummaryRepository.findByEmployeeEmpNoAndAttendDate(empNo, date)
                .ifPresent(summary -> refreshDailyAttendance(empNo, date));
    }

    // ==================== Helper Methods ====================

    /**
     * The register only shows finalised days (see {@link #isReadyForRegister}), so there is no point
     * reading today or later from the database just to throw those rows away.
     */
    private LocalDate lastRegisterDate(LocalDate requestedEnd) {
        LocalDate yesterday = LocalDate.now().minusDays(1);
        return requestedEnd.isAfter(yesterday) ? yesterday : requestedEnd;
    }

    private boolean isReadyForRegister(EmpAttendDailySummary summary) {
        // Do not return records that still require HR action (unresolved anomalies)
        if (Boolean.TRUE.equals(summary.getRequiresAction()) && !Boolean.TRUE.equals(summary.getIsResolved())) {
            return false;
        }

        // The register should only show finalized dates (yesterday and prior).
        // Today's records are still ongoing and haven't been finalized by the cron job.
        if (!summary.getAttendDate().isBefore(LocalDate.now())) {
            return false;
        }

        return true;
    }

    private ShiftRosterResponse mapToShiftRosterResponse(EmpShiftRoster roster) {
        com.jeevantech.payroll.entity.employee.EmpJobDetail job =
                roster.getEmployee() != null ? roster.getEmployee().getJobDetail() : null;
        String deptName = (job != null && job.getDepartment() != null) ? job.getDepartment().getLookupValue() : null;
        String divName = (job != null && job.getDivision() != null) ? job.getDivision().getLookupValue() : null;
        String desgName = (job != null && job.getDesignation() != null) ? job.getDesignation().getLookupValue() : null;
        String catName = (job != null && job.getSalaryCategory() != null) ? job.getSalaryCategory().getCategoryName() : null;

        return ShiftRosterResponse.builder()
                .rosterId(roster.getRosterId())
                .empNo(roster.getEmployee().getEmpNo())
                .empName(roster.getEmployee().getEmpName())
                .shiftId(roster.getShift().getShiftId())
                .shiftCode(roster.getShift().getShiftCode())
                .shiftName(roster.getShift().getShiftName())
                .shiftStartTime(roster.getShift().getStartTime())
                .shiftEndTime(roster.getShift().getEndTime())
                .branchId(roster.getBranch().getBranchId())
                .branchName(roster.getBranch().getBranchName())
                .departmentName(deptName)
                .divisionName(divName)
                .designationName(desgName)
                .salaryCategoryName(catName)
                .effectiveFrom(roster.getEffectiveFrom())
                .effectiveTo(roster.getEffectiveTo())
                .createdDateTime(roster.getCreatedDateTime())
                .updatedDateTime(roster.getUpdatedDateTime())
                .mobileNo(roster.getEmployee().getPrimaryContact() != null ? roster.getEmployee().getPrimaryContact().getMobileNo() : null)
                .source(roster.getSource())
                .isLocked(roster.getIsLocked())
                .shiftIsRotational(roster.getShift().getIsRotational())
                .build();
    }

    /** What HR approved, else the stints a split day's punches show; null for an ordinary day. */
    private List<AttendanceStint> stintsOf(EmpAttendDailySummary summary) {
        List<AttendanceStint> approved = AttendanceStints.fromJson(summary.getApprovedStints());
        if (approved != null) return approved;
        if (Boolean.TRUE.equals(summary.getIsManualOverride())
                || summary.getSessionCount() == null || summary.getSessionCount() < 2) return null;
        return AttendanceStints.fromPunches(
                WorkSessions.of(punchDirectionResolver.tapsOf(summary.getPunches())),
                summary.getFirstInTime(), summary.getLastOutTime());
    }

    private AttendanceSummaryResponse mapToAttendanceSummaryResponse(EmpAttendDailySummary summary) {
        List<AttendanceSummaryResponse.PunchRecord> punchRecords = summary.getPunches().stream()
                .map(p -> AttendanceSummaryResponse.PunchRecord.builder()
                        .punchId(p.getPunchId())
                        .punchTime(p.getPunchTime())
                        .punchDirection(p.getPunchDirection())
                        .deviceId(p.getDeviceId())
                        .punchLocation(p.getPunchLocation())
                        .shiftId(p.getShift() != null ? p.getShift().getShiftId() : null)
                        .shiftName(p.getShift() != null ? p.getShift().getShiftName() : null)
                        .build())
                .collect(Collectors.toList());

        return AttendanceSummaryResponse.builder()
                .summaryId(summary.getSummaryId())
                .empNo(summary.getEmployee().getEmpNo())
                .empName(summary.getEmployee().getEmpName())
                .branchId(summary.getBranch().getBranchId())
                .branchName(summary.getBranch().getBranchName())
                .attendDate(summary.getAttendDate())
                .shiftId(summary.getShift() != null ? summary.getShift().getShiftId() : null)
                .shiftName(summary.getShift() != null ? summary.getShift().getShiftName() : null)
                .shiftStartTime(summary.getShift() != null ? summary.getShift().getStartTime() : null)
                .shiftEndTime(summary.getShift() != null ? summary.getShift().getEndTime() : null)
                .firstInTime(summary.getFirstInTime())
                .lastOutTime(summary.getLastOutTime())
                .stints(stintsOf(summary))
                .totalWorkHours(summary.getTotalWorkHours())
                .status(summary.getStatus())
                .isLateEntry(summary.getIsLateEntry())
                .isEarlyExit(summary.getIsEarlyExit())
                .overtimeMins(summary.getOvertimeMins())
                .permissionMins(summary.getPermissionMins())
                .onDutyMins(summary.getOnDutyMins())
                .onDutyLocation(summary.getOnDutyLocation())
                .requiresAction(summary.getRequiresAction())
                .actionType(summary.getActionType())
                .isResolved(summary.getIsResolved())
                .punches(punchRecords)
                .updatedDateTime(summary.getUpdatedDateTime())
                .build();
    }

    /**
     * Triggers an asynchronous re-consolidation of the monthly attendance summary for the given
     * employee and the month that contains {@code attendDate}.
     *
     * <p>This is called after every operation that mutates a daily attendance record
     * (manual entry, punch delete, decide approval) so that {@code emp_attend_monthly_summary}
     * never falls out of sync with {@code emp_attend_daily_summary}.
     *
     * <p>The consolidation runs in a separate thread so it does not block the HTTP response and
     * does not roll back the caller's transaction. If the monthly record is already FINALIZED the
     * consolidation is silently skipped and the fact is logged at DEBUG level.
     */
    private void scheduleMonthlyReconsolidation(String empNo, LocalDate attendDate) {
        // Intentionally empty. This used to start a background re-aggregation from INSIDE the editing
        // transaction, so the thread could read the daily rows before the edit committed and rebuild
        // the monthly summary from the old data. Every write to a daily record or punch now goes
        // through AttendanceWriteListener, which flags the summary stale in the same transaction and
        // re-aggregates it only after that transaction has committed (AttendanceChangeTracker).
        log.trace("Monthly summary refresh for emp={} {} is handled by AttendanceChangeTracker", empNo, attendDate);
    }
}

