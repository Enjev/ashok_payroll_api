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

import java.util.List;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class MasterShiftService {

    private final MasterShiftRepository masterShiftRepository;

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

        shift = masterShiftRepository.save(shift);
        log.info("Shift created successfully with ID: {}", shift.getShiftId());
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
            }
            shift.setIsActive(request.getIsActive());
        }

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
            throw new IllegalStateException(
                String.format("Cannot deactivate shift '%s'. %d active roster entr%s currently using this shift. Please update roster assignments first.",
                    shiftName, activeRosterCount, activeRosterCount == 1 ? "y is" : "ies are"));
        }
        
        // Removed validation: Deactivating a shift is a soft-delete intended for retiring 
        // a shift from future use. Historical attendance records should NOT prevent this.
        /*
        long attendanceCount = masterShiftRepository.countAttendanceByShift(shiftId);
        if (attendanceCount > 0) {
            throw new IllegalStateException(
                String.format("Cannot deactivate shift '%s'. %d attendance record%s exist for this shift. Historical data cannot be modified.",
                    shiftName, attendanceCount, attendanceCount == 1 ? "" : "s"));
        }
        */
    }

    private void validateShiftTiming(java.time.LocalTime startTime, java.time.LocalTime endTime) {
        // Validation removed to allow Next Day shifts where startTime > endTime (e.g. 10 PM to 6 AM)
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
                .createdBy(shift.getCreatedBy())
                .createdDateTime(shift.getCreatedDateTime())
                .updatedBy(shift.getUpdatedBy())
                .updatedDateTime(shift.getUpdatedDateTime())
                .build();
    }
}
