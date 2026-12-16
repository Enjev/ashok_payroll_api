package com.jeevantech.payroll.service.attendance;

import com.jeevantech.payroll.dto.request.tams.ShiftRosterRequest;
import com.jeevantech.payroll.dto.response.tams.ShiftRosterResponse;
import com.jeevantech.payroll.entity.employee.EmpMaster;
import com.jeevantech.payroll.entity.master.MasterBranch;
import com.jeevantech.payroll.entity.master.MasterShift;
import com.jeevantech.payroll.entity.tams.EmpShiftRoster;
import com.jeevantech.payroll.exception.ResourceNotFoundException;
import com.jeevantech.payroll.repository.employee.EmpMasterRepository;
import com.jeevantech.payroll.repository.master.MasterBranchRepository;
import com.jeevantech.payroll.repository.master.MasterShiftRepository;
import com.jeevantech.payroll.repository.tams.EmpShiftRosterRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Service
@RequiredArgsConstructor
public class ShiftRosterService {

    private final com.jeevantech.payroll.service.process.PayrollPrerequisiteGuard prerequisiteGuard;
    private final EmpShiftRosterRepository rosterRepository;
    private final EmpMasterRepository empMasterRepository;
    private final MasterShiftRepository shiftRepository;
    private final MasterBranchRepository branchRepository;

    @Transactional(readOnly = true)
    public Page<ShiftRosterResponse> getAllRosters(Pageable pageable) {
        return rosterRepository.findAll(pageable)
                .map(this::mapToResponse);
    }

    @Transactional(readOnly = true)
    public Page<ShiftRosterResponse> searchRosters(String searchTerm, Integer branchId, Integer divisionId, Integer shiftId,
                                                   Integer deptId, Integer designationId, Integer salaryCategoryId,
                                                   String gender, Integer accommodationId, Pageable pageable) {
        String normalizedGender = (gender != null && !gender.trim().isEmpty()) ? gender.trim() : null;
        String normalizedSearchTerm = (searchTerm != null && !searchTerm.trim().isEmpty()) ? searchTerm.trim() : null;
        return rosterRepository.searchRosters(normalizedSearchTerm, branchId, divisionId, shiftId, deptId, designationId, salaryCategoryId, normalizedGender, accommodationId, pageable)
                .map(this::mapToResponse);
    }

    @Transactional(readOnly = true)
    public ShiftRosterResponse getRosterById(Integer id) {
        EmpShiftRoster roster = rosterRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Shift Roster", "id", id));
        return mapToResponse(roster);
    }

    @Transactional
    public ShiftRosterResponse createRoster(ShiftRosterRequest request) {
        EmpMaster employee = empMasterRepository.findById(request.getEmpNo())
                .orElseThrow(() -> new ResourceNotFoundException("Employee", "empNo", request.getEmpNo()));

        MasterShift shift = shiftRepository.findById(request.getShiftId())
                .orElseThrow(() -> new ResourceNotFoundException("Shift", "id", request.getShiftId()));

        MasterBranch branch = branchRepository.findById(request.getBranchId())
                .orElseThrow(() -> new ResourceNotFoundException("Branch", "id", request.getBranchId()));

        validateDateRange(request.getEffectiveFrom(), request.getEffectiveTo());
        checkOverlap(request.getEmpNo(), request.getEffectiveFrom(), request.getEffectiveTo(), null);
        prerequisiteGuard.assertNoRunBetween(request.getEmpNo(), request.getEffectiveFrom(), request.getEffectiveTo(), "the shift roster");

        EmpShiftRoster roster = EmpShiftRoster.builder()
                .employee(employee)
                .shift(shift)
                .branch(branch)
                .effectiveFrom(request.getEffectiveFrom())
                .effectiveTo(request.getEffectiveTo())
                .build();

        roster = rosterRepository.save(roster);
        return mapToResponse(roster);
    }

    @Transactional
    public java.util.List<ShiftRosterResponse> bulkCreateRoster(com.jeevantech.payroll.dto.request.tams.ShiftRosterBulkRequest request) {
        MasterShift shift = shiftRepository.findById(request.getShiftId())
                .orElseThrow(() -> new ResourceNotFoundException("Shift", "id", request.getShiftId()));

        validateDateRange(request.getEffectiveFrom(), request.getEffectiveTo());

        java.util.List<EmpMaster> employees = empMasterRepository.findAllByEmpNoInWithJobDetail(request.getEmpNos());
        if (employees.isEmpty()) {
            return java.util.Collections.emptyList();
        }

        java.util.List<EmpShiftRoster> rostersToSave = new java.util.ArrayList<>();

        for (EmpMaster employee : employees) {
            checkOverlap(employee.getEmpNo(), request.getEffectiveFrom(), request.getEffectiveTo(), null);
            prerequisiteGuard.assertNoRunBetween(employee.getEmpNo(), request.getEffectiveFrom(), request.getEffectiveTo(), "the shift roster");

            MasterBranch branch = employee.getJobDetail() != null ? employee.getJobDetail().getBranch() : null;
            if (branch == null) {
                throw new com.jeevantech.payroll.exception.ValidationException("Employee " + employee.getEmpNo() + " does not have a branch assigned.");
            }

            EmpShiftRoster roster = EmpShiftRoster.builder()
                    .employee(employee)
                    .shift(shift)
                    .branch(branch)
                    .effectiveFrom(request.getEffectiveFrom())
                    .effectiveTo(request.getEffectiveTo())
                    .build();

            rostersToSave.add(roster);
        }

        java.util.List<EmpShiftRoster> savedRosters = rosterRepository.saveAll(rostersToSave);
        return savedRosters.stream().map(this::mapToResponse).collect(java.util.stream.Collectors.toList());
    }

    @Transactional
    public ShiftRosterResponse updateRoster(Integer id, ShiftRosterRequest request) {
        EmpShiftRoster roster = rosterRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Shift Roster", "id", id));

        EmpMaster employee = empMasterRepository.findById(request.getEmpNo())
                .orElseThrow(() -> new ResourceNotFoundException("Employee", "empNo", request.getEmpNo()));

        MasterShift shift = shiftRepository.findById(request.getShiftId())
                .orElseThrow(() -> new ResourceNotFoundException("Shift", "id", request.getShiftId()));

        MasterBranch branch = branchRepository.findById(request.getBranchId())
                .orElseThrow(() -> new ResourceNotFoundException("Branch", "id", request.getBranchId()));

        validateDateRange(request.getEffectiveFrom(), request.getEffectiveTo());
        checkOverlap(request.getEmpNo(), request.getEffectiveFrom(), request.getEffectiveTo(), id);
        String oldEmpNo = roster.getEmployee().getEmpNo();
        if (oldEmpNo.equals(request.getEmpNo()) && roster.getShift().getShiftId().equals(shift.getShiftId())
                && roster.getBranch().getBranchId().equals(branch.getBranchId())) {
            // Only the dates move: ending an open period later is fine.
            prerequisiteGuard.assertPeriodChangeNotInRun(oldEmpNo, roster.getEffectiveFrom(), roster.getEffectiveTo(),
                    request.getEffectiveFrom(), request.getEffectiveTo(), "the shift roster");
        } else {
            prerequisiteGuard.assertNoRunBetween(oldEmpNo, roster.getEffectiveFrom(), roster.getEffectiveTo(), "the shift roster");
            prerequisiteGuard.assertNoRunBetween(request.getEmpNo(), request.getEffectiveFrom(), request.getEffectiveTo(), "the shift roster");
        }

        roster.setEmployee(employee);
        roster.setShift(shift);
        roster.setBranch(branch);
        roster.setEffectiveFrom(request.getEffectiveFrom());
        roster.setEffectiveTo(request.getEffectiveTo());

        roster = rosterRepository.save(roster);
        return mapToResponse(roster);
    }

    private void validateDateRange(java.time.LocalDate effectiveFrom, java.time.LocalDate effectiveTo) {
        if (effectiveTo != null && effectiveFrom.isAfter(effectiveTo)) {
            throw new com.jeevantech.payroll.exception.ValidationException("Effective from date must not be after effective to date");
        }
    }

    private void checkOverlap(String empNo, java.time.LocalDate effectiveFrom, java.time.LocalDate effectiveTo, Integer excludeRosterId) {
        java.time.LocalDate newTo = effectiveTo != null ? effectiveTo : java.time.LocalDate.of(9999, 12, 31);
        if (rosterRepository.existsOverlappingRoster(empNo, effectiveFrom, newTo, excludeRosterId)) {
            throw new com.jeevantech.payroll.exception.ValidationException(
                "Employee already has an active shift assignment covering this date range. " +
                "Please delete the existing assignment first and try again.");
        }
    }

    /**
     * Pin or release an employee's current shift assignment.
     *
     * <p>A locked row is skipped by the rotation job, which is how a supervisor stays on days
     * while the rest of their team keeps rotating. It does not stop HR reassigning them by hand.
     */
    @Transactional
    public ShiftRosterResponse setLocked(Integer id, boolean locked) {
        EmpShiftRoster roster = rosterRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Shift Roster", "id", id));
        roster.setIsLocked(locked);
        log.info("Shift roster {} for emp={} is now {}", id, roster.getEmployee().getEmpNo(),
                locked ? "LOCKED (rotation will skip)" : "unlocked (rotation will apply)");
        return mapToResponse(rosterRepository.save(roster));
    }

    @Transactional
    public void deleteRoster(Integer id) {
        EmpShiftRoster roster = rosterRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Shift Roster", "id", id));
        prerequisiteGuard.assertNoRunBetween(roster.getEmployee().getEmpNo(), roster.getEffectiveFrom(),
                roster.getEffectiveTo(), "the shift roster");
        rosterRepository.deleteById(id);
    }

    private ShiftRosterResponse mapToResponse(EmpShiftRoster roster) {
        com.jeevantech.payroll.entity.employee.EmpJobDetail job =
                roster.getEmployee() != null ? roster.getEmployee().getJobDetail() : null;
        String deptName = (job != null && job.getDepartment() != null) ? job.getDepartment().getLookupValue() : null;
        String divName = (job != null && job.getDivision() != null) ? job.getDivision().getLookupValue() : null;
        String desgName = (job != null && job.getDesignation() != null) ? job.getDesignation().getLookupValue() : null;
        Integer salaryCatId = (job != null && job.getSalaryCategory() != null) ? job.getSalaryCategory().getId() : null;
        String salaryCatName = (job != null && job.getSalaryCategory() != null) ? job.getSalaryCategory().getCategoryName() : null;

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
                .effectiveFrom(roster.getEffectiveFrom())
                .effectiveTo(roster.getEffectiveTo())
                .createdDateTime(roster.getCreatedDateTime())
                .updatedDateTime(roster.getUpdatedDateTime())
                .mobileNo(roster.getEmployee().getPrimaryContact() != null ? roster.getEmployee().getPrimaryContact().getMobileNo() : null)
                .source(roster.getSource())
                .isLocked(roster.getIsLocked())
                .shiftIsRotational(roster.getShift().getIsRotational())
                .salaryCategoryId(salaryCatId)
                .salaryCategoryName(salaryCatName)
                .build();
    }
}
