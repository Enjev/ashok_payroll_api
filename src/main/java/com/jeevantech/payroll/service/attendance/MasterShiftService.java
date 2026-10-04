package com.jeevantech.payroll.service.attendance;

import com.jeevantech.payroll.dto.request.master.ShiftMasterRequest;
import com.jeevantech.payroll.dto.response.master.ShiftMasterResponse;
import com.jeevantech.payroll.entity.master.MasterShift;
import com.jeevantech.payroll.exception.DuplicateResourceException;
import com.jeevantech.payroll.exception.ResourceNotFoundException;
import com.jeevantech.payroll.exception.ValidationException;
import com.jeevantech.payroll.repository.master.MasterShiftRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.DayOfWeek;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class MasterShiftService {

    private final MasterShiftRepository masterShiftRepository;
    private final ShiftRotationService shiftRotationService;

    @Transactional
    public ShiftMasterResponse createShift(ShiftMasterRequest request) {
        log.info("Creating new shift with code: {}", request.getShiftCode());

        if (masterShiftRepository.existsByShiftCode(request.getShiftCode())) {
            throw new DuplicateResourceException("Shift", "shiftCode", request.getShiftCode());
        }

        validateShiftTiming(request.getStartTime(), request.getEndTime());

        int breakDuration = request.getBreakDurationMins() != null ? request.getBreakDurationMins() : 0;
        
        // Use a stable reference date (Jan 1, 2000) for safe cross-day calculation
        java.time.LocalDate refDate = java.time.LocalDate.of(2000, 1, 1);
        java.time.LocalDateTime startDateTime = java.time.LocalDateTime.of(refDate, request.getStartTime());
        java.time.LocalDateTime endDateTime = java.time.LocalDateTime.of(refDate, request.getEndTime());
        
        if (request.getIsNextDay() != null && request.getIsNextDay()) {
            endDateTime = endDateTime.plusDays(1);
        } else if (startDateTime.isAfter(endDateTime)) {
            // Fallback for legacy calls where isNextDay might not be explicitly passed
            endDateTime = endDateTime.plusDays(1);
        }
        
        long totalMinutes = java.time.Duration.between(startDateTime, endDateTime).toMinutes();
        
        if (totalMinutes <= 0 || totalMinutes > 1440) {
            throw new ValidationException("Shift scheduled duration must be greater than 0 and cannot exceed 24 hours.");
        }
        if (breakDuration >= totalMinutes) {
            throw new ValidationException("Break duration must be less than the scheduled shift duration.");
        }
        
        int calculatedWorkDuration = (int) totalMinutes - breakDuration;
        if (calculatedWorkDuration < 0) calculatedWorkDuration = 0;

        MasterShift shift = MasterShift.builder()
                .shiftCode(request.getShiftCode())
                .shiftName(request.getShiftName())
                .startTime(request.getStartTime())
                .endTime(request.getEndTime())
                .graceInTime(request.getGraceInTime())
                .graceOutTime(request.getGraceOutTime())
                .workDurationMins(calculatedWorkDuration)
                .breakDurationMins(breakDuration)
                .earlyInMins(request.getEarlyInMins())
                .lateOutMins(request.getLateOutMins())
                .status(request.getStatus() != null ? request.getStatus() : (request.getIsActive() != null && request.getIsActive() ? 1 : 0))
                .isActive(request.getIsActive() != null ? request.getIsActive() : true)
                .isNextDay(request.getIsNextDay() != null ? request.getIsNextDay() : false)
                .build();

        applyRotationSettings(shift, request, null);

        shift = masterShiftRepository.save(shift);
        log.info("Shift created successfully with ID: {} (rotational={})", shift.getShiftId(), shift.getIsRotational());
        return mapToResponse(shift);
    }

    @Transactional
    public ShiftMasterResponse updateShift(Integer shiftId, ShiftMasterRequest request) {
        log.info("Updating shift with ID: {}", shiftId);

        MasterShift shift = masterShiftRepository.findById(shiftId)
                .orElseThrow(() -> new ResourceNotFoundException("MasterShift", "shiftId", shiftId));

        // Check for duplicate code if code is being changed
        if (!shift.getShiftCode().equals(request.getShiftCode()) &&
            masterShiftRepository.existsByShiftCode(request.getShiftCode())) {
            throw new DuplicateResourceException("Shift", "shiftCode", request.getShiftCode());
        }

        validateShiftTiming(request.getStartTime(), request.getEndTime());

        shift.setShiftCode(request.getShiftCode());
        shift.setShiftName(request.getShiftName());
        shift.setStartTime(request.getStartTime());
        shift.setEndTime(request.getEndTime());
        shift.setGraceInTime(request.getGraceInTime());
        shift.setGraceOutTime(request.getGraceOutTime());
        if (request.getBreakDurationMins() != null) {
            shift.setBreakDurationMins(request.getBreakDurationMins());
        }
        if (request.getIsNextDay() != null) {
            shift.setIsNextDay(request.getIsNextDay());
        }
        
        // Recalculate workDurationMins using a stable reference date
        java.time.LocalDate refDate = java.time.LocalDate.of(2000, 1, 1);
        java.time.LocalDateTime startDateTime = java.time.LocalDateTime.of(refDate, shift.getStartTime());
        java.time.LocalDateTime endDateTime = java.time.LocalDateTime.of(refDate, shift.getEndTime());

        if (Boolean.TRUE.equals(shift.getIsNextDay())) {
            endDateTime = endDateTime.plusDays(1);
        } else if (startDateTime.isAfter(endDateTime)) {
            // Shift spans midnight (endTime < startTime) but isNextDay was not explicitly set.
            // Force isNextDay=true to keep the entity consistent: resolvePunchDate() and the
            // late/early-exit engine both depend on this flag being truthful.
            log.warn("Shift [{}] update: startTime {} is after endTime {} and isNextDay was not set to true. " +
                     "Auto-correcting isNextDay=true to prevent inconsistent shift state.",
                    shiftId, shift.getStartTime(), shift.getEndTime());
            shift.setIsNextDay(true);
            endDateTime = endDateTime.plusDays(1);
        }

        long totalMinutes = java.time.Duration.between(startDateTime, endDateTime).toMinutes();
        int breakDuration = shift.getBreakDurationMins() != null ? shift.getBreakDurationMins() : 0;

        if (totalMinutes <= 0 || totalMinutes > 1440) {
            throw new ValidationException("Shift scheduled duration must be greater than 0 and cannot exceed 24 hours.");
        }
        if (breakDuration >= totalMinutes) {
            throw new ValidationException("Break duration must be less than the scheduled shift duration.");
        }

        int calculatedWorkDuration = (int) totalMinutes - breakDuration;
        shift.setWorkDurationMins(Math.max(calculatedWorkDuration, 0));

        // earlyInMins / lateOutMins — allow setting to null to clear the restriction
        shift.setEarlyInMins(request.getEarlyInMins());
        shift.setLateOutMins(request.getLateOutMins());
        if (request.getStatus() != null) {
            shift.setStatus(request.getStatus());
        } else if (request.getIsActive() != null) {
            shift.setStatus(request.getIsActive() ? 1 : 0);
        }
        if (request.getIsActive() != null) {
            // Validate deactivation if status is changing to inactive
            if (Boolean.FALSE.equals(request.getIsActive()) && Boolean.TRUE.equals(shift.getIsActive())) {
                validateDeactivation(shiftId, shift.getShiftName());
                shiftRotationService.assertNotInRotationLoop(shift);
            }
            shift.setIsActive(request.getIsActive());
        }

        applyRotationSettings(shift, request, shiftId);

        shift = masterShiftRepository.save(shift);
        log.info("Shift updated successfully with ID: {}", shift.getShiftId());
        return mapToResponse(shift);
    }

    @Transactional
    public ShiftMasterResponse createOrUpdateShift(ShiftMasterRequest request) {
        if (request.getShiftId() != null) {
            return updateShift(request.getShiftId(), request);
        } else {
            return createShift(request);
        }
    }

    @Transactional(readOnly = true)
    public List<ShiftMasterResponse> getAllShifts() {
        return masterShiftRepository.findAll().stream()
                .map(this::mapToResponse)
                .collect(Collectors.toList());
    }

    @Transactional(readOnly = true)
    public List<ShiftMasterResponse> getActiveShifts() {
        return masterShiftRepository.findByIsActiveTrue().stream()
                .map(this::mapToResponse)
                .collect(Collectors.toList());
    }
    
    @Transactional(readOnly = true)
    public Page<ShiftMasterResponse> searchShifts(String searchTerm, Boolean isActive, Pageable pageable) {
        // Trim and normalize search term
        String normalizedSearchTerm = (searchTerm != null && !searchTerm.trim().isEmpty()) 
                ? searchTerm.trim() 
                : null;
        
        log.info("Searching shifts with term: {} and isActive: {}", normalizedSearchTerm, isActive);
        
        Page<MasterShift> shifts = masterShiftRepository.searchShifts(normalizedSearchTerm, isActive, pageable);
        return shifts.map(this::mapToResponse);
    }

    @Transactional(readOnly = true)
    public ShiftMasterResponse getShiftById(Integer id) {
        MasterShift shift = masterShiftRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("MasterShift", "id", id));
        return mapToResponse(shift);
    }

    @Transactional(readOnly = true)
    public ShiftMasterResponse getShiftByCode(String shiftCode) {
        MasterShift shift = masterShiftRepository.findByShiftCode(shiftCode)
                .orElseThrow(() -> new ResourceNotFoundException("MasterShift", "shiftCode", shiftCode));
        return mapToResponse(shift);
    }

    @Transactional
    public ShiftMasterResponse updateStatus(Integer id, Boolean isActive) {
        MasterShift shift = masterShiftRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("MasterShift", "id", id));
        
        // Validate deactivation
        if (Boolean.FALSE.equals(isActive) && Boolean.TRUE.equals(shift.getIsActive())) {
            validateDeactivation(id, shift.getShiftName());
            shiftRotationService.assertNotInRotationLoop(shift);
        }
        
        shift.setIsActive(isActive);
        shift = masterShiftRepository.save(shift);
        log.info("Shift status updated to {} for ID: {}", isActive, id);
        return mapToResponse(shift);
    }
    
    /**
     * Validate if shift can be deactivated.
     * Checks if there are active roster entries or attendance records for this shift.
     */
    private void validateDeactivation(Integer shiftId, String shiftName) {
        long activeRosterCount = masterShiftRepository.countActiveRostersByShift(shiftId);
        if (activeRosterCount > 0) {
            throw new com.jeevantech.payroll.exception.ValidationException(
                String.format("Cannot deactivate shift '%s'. %d active roster entr%s currently using this shift. Please update roster assignments first.",
                    shiftName, activeRosterCount, activeRosterCount == 1 ? "y is" : "ies are"));
        }
        
        // Removed validation: Deactivating a shift is a soft-delete intended for retiring 
        // a shift from future use. Historical attendance records should NOT prevent this.
        /*
        long attendanceCount = masterShiftRepository.countAttendanceByShift(shiftId);
        if (attendanceCount > 0) {
            throw new com.jeevantech.payroll.exception.ValidationException(
                String.format("Cannot deactivate shift '%s'. %d attendance record%s exist for this shift. Historical data cannot be modified.",
                    shiftName, attendanceCount, attendanceCount == 1 ? "" : "s"));
        }
        */
    }

    /**
     * Apply and validate the rotation settings on a shift.
     *
     * <p>The three fields are only ever meaningful together, so they are resolved in one place:
     * a fixed shift is scrubbed of stale rotation data, and a rotational shift is checked against
     * the rest of the loop. What is deliberately <em>not</em> enforced here is that the loop is
     * complete — that would make it impossible to build a three-shift rotation, since the second
     * shift cannot point at a third that does not exist yet. Incomplete loops are reported by
     * {@code ShiftRotationService.getStatus()} and simply do not run.
     *
     * @param existingShiftId the shift's own id on update, null on create
     */
    private void applyRotationSettings(MasterShift shift, ShiftMasterRequest request, Integer existingShiftId) {
        boolean rotational = Boolean.TRUE.equals(request.getIsRotational());

        if (!rotational) {
            // Scrub rather than keep: a stale weekday or pass-on target would silently come back
            // to life the next time somebody flipped the toggle on.
            shift.setIsRotational(false);
            shift.setRotationWeekday(null);
            shift.setPassesOnToShiftId(null);
            return;
        }

        // Rotation moves an employee from one shift to another, so a second shift has to exist.
        // On create the new shift is not yet counted, hence the differing thresholds.
        long activeShifts = masterShiftRepository.countByIsActiveTrue();
        long required = existingShiftId == null ? 1 : 2;
        if (activeShifts < required) {
            throw new ValidationException(
                    "A shift cannot be rotational until at least two shifts exist — there is nothing "
                    + "to pass employees on to. Create a second shift first.");
        }

        Integer target = request.getPassesOnToShiftId();
        if (target != null) {
            if (existingShiftId != null && target.equals(existingShiftId)) {
                throw new ValidationException(
                        "A shift cannot pass employees on to itself. Pick a different shift.");
            }
            MasterShift targetShift = masterShiftRepository.findById(target)
                    .orElseThrow(() -> new ValidationException(
                            "The pass-on shift (id " + target + ") does not exist."));
            if (!Boolean.TRUE.equals(targetShift.getIsActive())) {
                throw new ValidationException("'" + targetShift.getShiftName()
                        + "' is inactive and cannot be a pass-on shift.");
            }
        }

        DayOfWeek requested = parseWeekday(request.getRotationWeekday());

        // Every rotational shift has to hand over on the same day. Staggered days would put two
        // crews on one shift and leave another unstaffed, so the first day set wins and the rest
        // inherit it — which is also what the form shows as read-only.
        Set<DayOfWeek> established = masterShiftRepository.findActiveRotationalShifts().stream()
                .filter(s -> existingShiftId == null || !existingShiftId.equals(s.getShiftId()))
                .map(MasterShift::getRotationWeekday)
                .filter(Objects::nonNull)
                .collect(Collectors.toCollection(LinkedHashSet::new));

        DayOfWeek resolved;
        if (established.isEmpty()) {
            if (requested == null) {
                throw new ValidationException(
                        "Pick the weekday the rotation should happen on. This is the first rotational "
                        + "shift, so the day you choose here applies to the whole rotation.");
            }
            resolved = requested;
        } else {
            DayOfWeek shared = established.iterator().next();
            if (established.size() > 1) {
                // Pre-existing disagreement (e.g. rows edited directly). Don't add to it.
                throw new ValidationException(
                        "The existing rotational shifts disagree on the rotation day. Fix them to share "
                        + "one day before adding another rotational shift.");
            }
            if (requested != null && requested != shared) {
                throw new ValidationException("The rotation day is already set to " + pretty(shared)
                        + " by the other rotational shifts. Change it on all of them together, or leave "
                        + "this one blank to inherit " + pretty(shared) + ".");
            }
            resolved = shared;
        }

        shift.setIsRotational(true);
        shift.setRotationWeekday(resolved);
        shift.setPassesOnToShiftId(target);
    }

    private DayOfWeek parseWeekday(String raw) {
        if (raw == null || raw.isBlank()) return null;
        try {
            return DayOfWeek.valueOf(raw.trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            throw new ValidationException("'" + raw + "' is not a weekday. Use MONDAY through SUNDAY.");
        }
    }

    private static String pretty(DayOfWeek d) {
        if (d == null) return "-";
        String n = d.name();
        return n.charAt(0) + n.substring(1).toLowerCase();
    }

    private void validateShiftTiming(java.time.LocalTime startTime, java.time.LocalTime endTime) {
        // Validation removed to allow Next Day shifts where startTime > endTime (e.g. 10 PM to 6 AM)
    }

    /**
     * Resolve a display field off the pass-on shift. Held as a raw id on the entity, so the name
     * shown in the list has to be looked up — cheap, and the shift table is tiny and cached.
     */
    private String passOnField(MasterShift shift, java.util.function.Function<MasterShift, String> field) {
        if (shift.getPassesOnToShiftId() == null) return null;
        return masterShiftRepository.findById(shift.getPassesOnToShiftId()).map(field).orElse(null);
    }

    private ShiftMasterResponse mapToResponse(MasterShift shift) {
        return ShiftMasterResponse.builder()
                .shiftId(shift.getShiftId())
                .shiftCode(shift.getShiftCode())
                .shiftName(shift.getShiftName())
                .startTime(shift.getStartTime())
                .endTime(shift.getEndTime())
                .graceInTime(shift.getGraceInTime())
                .graceOutTime(shift.getGraceOutTime())
                .workDurationMins(shift.getWorkDurationMins())
                .breakDurationMins(shift.getBreakDurationMins())
                .earlyInMins(shift.getEarlyInMins())
                .lateOutMins(shift.getLateOutMins())
                .status(shift.getStatus())
                .isActive(shift.getIsActive())
                .isNextDay(shift.getIsNextDay())
                .isRotational(shift.getIsRotational())
                .rotationWeekday(shift.getRotationWeekday() != null ? shift.getRotationWeekday().name() : null)
                .passesOnToShiftId(shift.getPassesOnToShiftId())
                .passesOnToShiftCode(passOnField(shift, MasterShift::getShiftCode))
                .passesOnToShiftName(passOnField(shift, MasterShift::getShiftName))
                .createdBy(shift.getCreatedBy())
                .createdDateTime(shift.getCreatedDateTime())
                .updatedBy(shift.getUpdatedBy())
                .updatedDateTime(shift.getUpdatedDateTime())
                .build();
    }
}
