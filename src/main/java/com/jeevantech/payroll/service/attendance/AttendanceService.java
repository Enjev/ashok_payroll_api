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
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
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
    private final EmpPermissionRepository permissionRepository;
    private final EmpLeaveRequestRepository leaveRequestRepository;
    private final com.jeevantech.payroll.repository.employee.EmpJobDetailRepository jobDetailRepository;

    // Lazy injection to avoid circular dependency (AttendanceDecideService → dailySummaryRepo)
    @org.springframework.context.annotation.Lazy
    private final AttendanceDecideService attendanceDecideService;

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

        // Close any existing active roster
        Optional<EmpShiftRoster> existingRoster = shiftRosterRepository.findActiveRosterByEmployee(request.getEmpNo());
        if (existingRoster.isPresent()) {
            EmpShiftRoster current = existingRoster.get();
            current.setEffectiveTo(request.getEffectiveFrom().minusDays(1));
            shiftRosterRepository.save(current);
        }

        EmpShiftRoster roster = EmpShiftRoster.builder()
                .employee(employee)
                .shift(shift)
                .branch(branch)
                .effectiveFrom(request.getEffectiveFrom())
                .effectiveTo(request.getEffectiveTo())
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
        LocalDate punchDate = resolvePunchDate(request.getEmpNo(), punchTime, request.getPunchDirection());

        // Get or create daily summary
        EmpAttendDailySummary summary = dailySummaryRepository
                .findByEmployeeEmpNoAndAttendDate(request.getEmpNo(), punchDate)
                .orElseGet(() -> createDailySummary(employee, branch, punchDate, punchTime, request.getPunchDirection()));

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

        // Create punch record
        EmpAttendRawPunch punch = EmpAttendRawPunch.builder()
                .employee(employee)
                .branch(branch)
                .punchTime(punchTime)
                .punchDirection(request.getPunchDirection())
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

        try {
            attendanceDecideService.syncStagingForSummary(summary);
        } catch (Exception ex) {
            log.warn("Non-critical: failed to sync decide staging for emp={} date={}: {}",
                    request.getEmpNo(), punchDate, ex.getMessage());
        }

        // Map to response using the updated summary
        return mapToAttendanceSummaryResponse(summary);
    }

    @Transactional
    public AttendanceSummaryResponse deletePunch(Long punchId) {
        log.info("Deleting punch with ID: {}", punchId);
        EmpAttendRawPunch punch = punchRepository.findById(punchId)
                .orElseThrow(() -> new ResourceNotFoundException("Punch", "punchId", punchId));

        EmpAttendDailySummary summary = punch.getDailySummary();
        summary.getPunches().remove(punch);

        updateDailySummary(summary);
        summary = dailySummaryRepository.save(summary);

        try {
            attendanceDecideService.syncStagingForSummary(summary);
        } catch (Exception ex) {
            log.warn("Non-critical: failed to sync decide staging for emp={} date={}: {}",
                    summary.getEmployee().getEmpNo(), summary.getAttendDate(), ex.getMessage());
        }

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
     * Resolves the actual logical date for a punch based on the Rostered Shift.
     * Searches today's and yesterday's roster to find the shift window the punch falls into.
     */
    private LocalDate resolvePunchDate(String empNo, LocalDateTime punchTime, String punchDirection) {
        LocalDate dateToday     = punchTime.toLocalDate();
        LocalDate dateYesterday = dateToday.minusDays(1);

        // 1. Check Yesterday's Roster (in case it's a Next-Day shift or late punch out)
        MasterShift yesterdayShift = getApplicableShift(empNo, dateYesterday);
        if (yesterdayShift != null) {
            int lateOutMins = lateOutMinsOf(yesterdayShift);

            // A-11: Only 1 calendar day of look-back is supported. If lateOutMins is configured
            // beyond 12 hours, a punch could theoretically belong to 2 days ago — which this logic
            // cannot handle. Log a warning so it's visible during debugging.
            if (lateOutMins > 720) {
                log.warn("resolvePunchDate: shift [{}] has lateOutMins={} (>12h). Only 1-day look-back " +
                         "is supported — punches more than 1 calendar day old may be misattributed. " +
                         "empNo={}, punchTime={}", yesterdayShift.getShiftId(), lateOutMins, empNo, punchTime);
            }

            LocalDateTime shiftExpectedStart = dateYesterday.atTime(yesterdayShift.getStartTime());
            LocalDateTime shiftExpectedEnd   = dateYesterday.atTime(yesterdayShift.getEndTime());
            if (Boolean.TRUE.equals(yesterdayShift.getIsNextDay())) {
                shiftExpectedEnd = shiftExpectedEnd.plusDays(1);
            } else if (shiftExpectedEnd.toLocalTime().isBefore(shiftExpectedStart.toLocalTime())) {
                shiftExpectedEnd = shiftExpectedEnd.plusDays(1); // legacy guard
            }

            LocalDateTime maxValidTime = shiftExpectedEnd.plusMinutes(lateOutMins);

            // If the punch happens before the max valid time of yesterday's shift, it belongs to yesterday.
            // E.g., Next-Day shift ends at 6 AM today + 2 hours late out = 8 AM today. A 7 AM punch belongs to yesterday.
            if (!punchTime.isAfter(maxValidTime)) {
                // Ensure it's not actually the start of today's shift (if today's shift exists and punch is closer to today's start)
                MasterShift todayShift = getApplicableShift(empNo, dateToday);
                if (todayShift != null) {
                    int earlyInMins = earlyInMinsOf(todayShift);
                    LocalDateTime todayExpectedStart = dateToday.atTime(todayShift.getStartTime());
                    if (punchTime.isAfter(todayExpectedStart.minusMinutes(earlyInMins)) && "IN".equalsIgnoreCase(punchDirection)) {
                        return dateToday; // It's an early IN for today's shift, not a late OUT for yesterday's
                    }
                }
                return dateYesterday;
            }
        }
        
        // 2. Fallback for unrostered night-shift workers whose FIRST punch happens after midnight
        if (yesterdayShift == null) {
            List<MasterShift> activeShifts = shiftRepository.findByIsActiveTrue();
            for (MasterShift s : activeShifts) {
                if (Boolean.TRUE.equals(s.getIsNextDay())) {
                    LocalDateTime shiftExpectedStart = dateYesterday.atTime(s.getStartTime());
                    int earlyIn = s.getEarlyInMins() != null ? s.getEarlyInMins() : 180;
                    int halfDuration = s.getWorkDurationMins() != null ? (s.getWorkDurationMins() / 2) : 240;
                    
                    LocalDateTime windowStart = shiftExpectedStart.minusMinutes(earlyIn);
                    LocalDateTime windowEnd = shiftExpectedStart.plusMinutes(halfDuration);
                    
                    if (!punchTime.isBefore(windowStart) && !punchTime.isAfter(windowEnd)) {
                        return dateYesterday;
                    }
                }
            }
        }

        // Default to Today's date
        return dateToday;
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
        LocalDate logicalDate = resolvePunchDate(request.getEmpNo(), punchTime, request.getPunchDirection());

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
                        
                        try {
                            attendanceDecideService.syncStagingForSummary(summaryEntity);
                        } catch (Exception ex) {
                            log.warn("Non-critical: failed to sync decide staging for emp={} date={}: {}",
                                    request.getEmpNo(), logicalDate, ex.getMessage());
                        }
                    });
        }

        return summary;
    }

    @Transactional
    public AttendanceSummaryResponse recordManualAttendance(ManualAttendanceRequest request) {
        EmpMaster employee = empMasterRepository.findById(request.getEmpNo())
                .orElseThrow(() -> new ResourceNotFoundException("Employee", "empNo", request.getEmpNo()));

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

        EmpAttendDailySummary summary = dailySummaryRepository
                .findByEmployeeEmpNoAndAttendDate(request.getEmpNo(), request.getAttendDate())
                .orElseGet(() -> createDailySummary(employee, branch, request.getAttendDate(), null, null));

        summary.setIsManualOverride(true);
        summary.setStatus(request.getStatus());

        if (request.getOvertimeMins() != null && request.getOvertimeMins() >= 60) {
            summary.setOvertimeMins(request.getOvertimeMins());
        } else {
            summary.setOvertimeMins(0);
        }

        if (request.getPermissionMins() != null) {
            summary.setPermissionMins(request.getPermissionMins());
        }
        if (request.getOnDutyMins() != null) {
            summary.setOnDutyMins(request.getOnDutyMins());
        }

        summary = dailySummaryRepository.save(summary);
        
        // Handle IN punch if provided
        if (request.getInTime() != null) {
            PunchRequest inPunch = PunchRequest.builder()
                .empNo(request.getEmpNo())
                .branchId(branch.getBranchId())
                .punchDirection("IN")
                .punchTime(request.getAttendDate().atTime(request.getInTime()))
                .punchLocation(request.getRemarks())
                .build();
            recordPunch(inPunch);
        }
        
        // Handle OUT punch if provided
        if (request.getOutTime() != null) {
            PunchRequest outPunch = PunchRequest.builder()
                .empNo(request.getEmpNo())
                .branchId(branch.getBranchId())
                .punchDirection("OUT")
                .punchTime(request.getAttendDate().atTime(request.getOutTime()))
                .punchLocation(request.getRemarks())
                .build();
            recordPunch(outPunch);
        }
        
        // Refresh summary after punches
        summary = dailySummaryRepository.findByEmployeeEmpNoAndAttendDate(request.getEmpNo(), request.getAttendDate())
                .orElseThrow(() -> new ResourceNotFoundException("Summary", "empNo", request.getEmpNo()));
                
        // Ensure manual overrides persist after recordPunch triggers updateDailySummary
        summary.setIsManualOverride(true);
        summary.setStatus(request.getStatus());
        if (request.getOvertimeMins() != null && request.getOvertimeMins() >= 60) {
            summary.setOvertimeMins(request.getOvertimeMins());
        }
        if (request.getPermissionMins() != null) {
            summary.setPermissionMins(request.getPermissionMins());
        }
        if (request.getOnDutyMins() != null) {
            summary.setOnDutyMins(request.getOnDutyMins());
        }
        
        summary = dailySummaryRepository.save(summary);

        try {
            attendanceDecideService.syncStagingForSummary(summary);
        } catch (Exception ex) {
            log.warn("Non-critical: failed to sync decide staging for emp={} date={}: {}",
                    request.getEmpNo(), request.getAttendDate(), ex.getMessage());
        }

        return mapToAttendanceSummaryResponse(summary);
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
            List<MasterShift> activeShifts = shiftRepository.findByIsActiveTrue();
            MasterShift bestMatch = null;
            long minDiff = Long.MAX_VALUE;

            for (MasterShift s : activeShifts) {
                int earlyIn = earlyInMinsOf(s);
                int halfDuration = s.getWorkDurationMins() != null ? (s.getWorkDurationMins() / 2) : 240;

                LocalDateTime windowStart = date.atTime(s.getStartTime()).minusMinutes(earlyIn);
                LocalDateTime windowEnd = date.atTime(s.getStartTime()).plusMinutes(halfDuration);
                if (Boolean.TRUE.equals(s.getIsNextDay()) && windowEnd.toLocalTime().isBefore(s.getStartTime())) {
                    windowEnd = windowEnd.plusDays(1);
                }

                if (!punchTime.isBefore(windowStart) && !punchTime.isAfter(windowEnd)) {
                    // Match found! If multiple match, pick closest start time.
                    long diff = Math.abs(Duration.between(date.atTime(s.getStartTime()), punchTime).toMinutes());
                    if (diff < minDiff) {
                        minDiff = diff;
                        bestMatch = s;
                    }
                }
            }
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

        // Flag Unmatched Punches for manual review
        if (shift == null) {
            newSummary.setRequiresAction(true);
            newSummary.setActionType("UNMATCHED_PUNCH");
        }

        return newSummary;
    }

    private void updateDailySummary(EmpAttendDailySummary summary) {
        if (Boolean.TRUE.equals(summary.getIsManualOverride())) {
            // Bypass automatic status and hours recalculation for manually overridden records
            return;
        }

        List<EmpPermission> approvedRequests = refreshPermissionAndOdFields(summary);
        List<EmpAttendRawPunch> punches = summary.getPunches();

        summary.setFirstInTime(null);
        summary.setLastOutTime(null);
        summary.setTotalWorkHours(null);
        summary.setIsLateEntry(false);
        summary.setIsEarlyExit(false);
        summary.setOvertimeMins(0);

        if (punches == null || punches.isEmpty()) {
            settleStatusWithoutPunches(summary);
            return;
        }

        punches.sort((p1, p2) -> p1.getPunchTime().compareTo(p2.getPunchTime()));

        LocalDateTime firstInTime = null;
        LocalDateTime lastOutTime = null;

        for (EmpAttendRawPunch punch : punches) {
            if ("IN".equals(punch.getPunchDirection())) {
                if (firstInTime == null) {
                    firstInTime = punch.getPunchTime(); // Only set once to get the FIRST 'IN'
                }
            } else if ("OUT".equals(punch.getPunchDirection())) {
                lastOutTime = punch.getPunchTime(); // Continuously overwrite to get the LAST 'OUT'
            }
        }

        // Write LocalTime values to entity fields (DB column type is LocalTime — schema unchanged).
        // All threshold comparisons below use the full LocalDateTime to be midnight-safe.
        summary.setFirstInTime(firstInTime != null ? firstInTime.toLocalTime() : null);
        summary.setLastOutTime(lastOutTime != null ? lastOutTime.toLocalTime() : null);

        int totalPermMins = summary.getPermissionMins() != null ? summary.getPermissionMins() : 0;
        int totalOdMins   = summary.getOnDutyMins()     != null ? summary.getOnDutyMins()     : 0;

        Optional<EmpLeaveRequest> leaveOpt = leaveRequestRepository.findApprovedLeaveOnDate(
                summary.getEmployee().getEmpNo(), summary.getAttendDate());
        boolean fullDayLeave = leaveOpt.map(lr -> isFullDayLeaveOnDate(lr, summary.getAttendDate())).orElse(false);

        String preserveHolidayOrWeekOff = null;
        if ("HOLIDAY".equals(summary.getStatus()) || "WEEK_OFF".equals(summary.getStatus())) {
            preserveHolidayOrWeekOff = summary.getStatus();
        }

        if (firstInTime != null && lastOutTime != null) {
            Duration duration = Duration.between(firstInTime, lastOutTime);
            long leaveCreditMins = 0;
            if (leaveOpt.isPresent() && !fullDayLeave) {
                leaveCreditMins = resolveExpectedWorkMins(summary.getShift()) / 2;
            }
            long actualWorkMins = duration.toMinutes();
            if (summary.getShift() != null && summary.getShift().getBreakDurationMins() != null) {
                actualWorkMins -= summary.getShift().getBreakDurationMins();
                if (actualWorkMins < 0) actualWorkMins = 0;
            }
            long effectiveMins = actualWorkMins + totalPermMins + totalOdMins + leaveCreditMins;

            BigDecimal hours = BigDecimal.valueOf(effectiveMins)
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
                        // Anchor permission times to attendDate; permission toTime may also be next-day
                        LocalDateTime permTo   = attendDate.atTime(p.getToTime());
                        LocalDateTime permFrom = attendDate.atTime(p.getFromTime());
                        if (!permTo.isBefore(earlyExitThresholdDt) && permFrom.isBefore(earlyExitThresholdDt)) {
                            earlyExitThresholdDt = permFrom;
                        }
                    }
                }
                if (lastOutTime.isBefore(earlyExitThresholdDt)) {
                    summary.setIsEarlyExit(true);
                }
            }

            if (preserveHolidayOrWeekOff != null) {
                summary.setStatus(preserveHolidayOrWeekOff);
            } else if (fullDayLeave) {
                summary.setStatus("LEAVE");
            } else if (ratio >= 1.0) {
                summary.setStatus(totalOdMins > 0 ? "ON_DUTY" : "PRESENT");
                long otMins = effectiveMins > expectedWorkMins ? (effectiveMins - expectedWorkMins) : 0;
                otMins = (otMins >= 60) ? otMins : 0;
                summary.setOvertimeMins((int) otMins);
            } else if (ratio >= 0.5) {
                if (leaveOpt.isPresent() && !fullDayLeave) {
                    summary.setStatus("HALF_DAY_LEAVE");
                } else if (totalOdMins > 0) {
                    summary.setStatus("HALF_DAY_ON_DUTY");
                } else if (totalPermMins > 0) {
                    summary.setStatus("HALF_DAY_PERMISSION");
                } else {
                    summary.setStatus("HALF_DAY");
                }
                
                long otMins = 0;
                if ("HALF_DAY".equals(summary.getStatus())) {
                    long halfExpected = expectedWorkMins / 2;
                    if (effectiveMins > halfExpected) {
                        otMins = effectiveMins - halfExpected;
                    }
                } else {
                    otMins = effectiveMins > expectedWorkMins ? (effectiveMins - expectedWorkMins) : 0;
                }
                otMins = (otMins >= 60) ? otMins : 0;
                summary.setOvertimeMins((int) otMins);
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

            if (isShiftOngoing(summary)) {
                // Shift is still ongoing, do not flag as an anomaly yet.
                summary.setStatus("PRESENT");
            } else {
                summary.setStatus("ANOMALY");
                summary.setRequiresAction(true);
                summary.setActionType("MISSING_OUT_PUNCH");
            }
        } else if (summary.getLastOutTime() != null) {
            summary.setStatus("ANOMALY");
            summary.setRequiresAction(true);
            summary.setActionType("MISSING_IN_PUNCH");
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
        String st = summary.getStatus();
        if ("HOLIDAY".equals(st) || "WEEK_OFF".equals(st) || "LEAVE".equals(st)) {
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
        try {
            attendanceDecideService.syncStagingForSummary(summary);
        } catch (Exception ex) {
            log.warn("Non-critical: failed to sync decide staging for emp={} date={}: {}",
                    empNo, date, ex.getMessage());
        }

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
        return dailySummaryRepository.findByEmployeeAndMonth(empNo, year, month).stream()
                .filter(this::isReadyForRegister)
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
        return dailySummaryRepository.findAllByDateRange(startDate, endDate).stream()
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
        return dailySummaryRepository.findAllByDateRange(startDate, endDate).stream()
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

    private AttendanceSummaryResponse mapToAttendanceSummaryResponse(EmpAttendDailySummary summary) {
        List<AttendanceSummaryResponse.PunchRecord> punchRecords = summary.getPunches().stream()
                .map(p -> AttendanceSummaryResponse.PunchRecord.builder()
                        .punchId(p.getPunchId())
                        .punchTime(p.getPunchTime())
                        .punchDirection(p.getPunchDirection())
                        .deviceId(p.getDeviceId())
                        .punchLocation(p.getPunchLocation())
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
}

