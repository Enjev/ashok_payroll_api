package com.jeevantech.payroll.service.attendance;

import com.jeevantech.payroll.dto.request.master.ShiftMasterRequest;
import com.jeevantech.payroll.dto.response.master.ShiftMasterResponse;
import com.jeevantech.payroll.entity.master.MasterShift;
import com.jeevantech.payroll.exception.DuplicateResourceException;
import com.jeevantech.payroll.exception.ResourceNotFoundException;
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

        MasterShift shift = MasterShift.builder()
                .shiftCode(request.getShiftCode())
                .shiftName(request.getShiftName())
                .startTime(request.getStartTime())
                .endTime(request.getEndTime())
                .graceInTime(request.getGraceInTime())
                .graceOutTime(request.getGraceOutTime())
                .workDurationMins(request.getWorkDurationMins())
                .breakDurationMins(request.getBreakDurationMins() != null ? request.getBreakDurationMins() : 0)
                .earlyInMins(request.getEarlyInMins())
                .earlyOutMins(request.getEarlyOutMins())
                .inPunchTime(request.getInPunchTime())
                .outPunchTime(request.getOutPunchTime())
                .shiftInMinutes(request.getShiftInMinutes())
                .status(request.getStatus())
                .isActive(request.getIsActive() != null ? request.getIsActive() : true)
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
        if (request.getWorkDurationMins() != null) {
            shift.setWorkDurationMins(request.getWorkDurationMins());
        }
        if (request.getBreakDurationMins() != null) {
            shift.setBreakDurationMins(request.getBreakDurationMins());
        }
        // earlyInMins / earlyOutMins — allow setting to null to clear the restriction
        shift.setEarlyInMins(request.getEarlyInMins());
        shift.setEarlyOutMins(request.getEarlyOutMins());
        shift.setInPunchTime(request.getInPunchTime());
        shift.setOutPunchTime(request.getOutPunchTime());
        shift.setShiftInMinutes(request.getShiftInMinutes());
        shift.setStatus(request.getStatus());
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
        if (startTime != null && endTime != null && !startTime.isBefore(endTime)) {
            throw new IllegalArgumentException("Shift start time must be before end time");
        }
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
                .earlyOutMins(shift.getEarlyOutMins())
                .inPunchTime(shift.getInPunchTime())
                .outPunchTime(shift.getOutPunchTime())
                .shiftInMinutes(shift.getShiftInMinutes())
                .status(shift.getStatus())
                .isActive(shift.getIsActive())
                .createdBy(shift.getCreatedBy())
                .createdDateTime(shift.getCreatedDateTime())
                .updatedBy(shift.getUpdatedBy())
                .updatedDateTime(shift.getUpdatedDateTime())
                .build();
    }
}
