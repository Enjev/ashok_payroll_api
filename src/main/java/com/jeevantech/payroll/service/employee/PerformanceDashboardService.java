package com.jeevantech.payroll.service.employee;

import com.jeevantech.payroll.dto.response.employee.MachineAssignmentResponse;
import com.jeevantech.payroll.entity.employee.EmpMachineAssignment;
import com.jeevantech.payroll.entity.employee.EmpJobDetail;
import com.jeevantech.payroll.entity.employee.EmpWorkGradeAssignment;
import com.jeevantech.payroll.repository.employee.EmpMachineAssignmentRepository;
import com.jeevantech.payroll.repository.employee.EmpWorkGradeAssignmentRepository;
import com.jeevantech.payroll.repository.tams.EmpAttendDailySummaryRepository;
import com.jeevantech.payroll.entity.tams.EmpAttendDailySummary;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.HashMap;
import java.util.Objects;
import java.util.stream.Collectors;
import java.time.LocalTime;

@Service
@RequiredArgsConstructor
public class PerformanceDashboardService {

    private final EmpMachineAssignmentRepository assignmentRepository;
    private final EmpWorkGradeAssignmentRepository gradeAssignmentRepository;
    private final com.jeevantech.payroll.repository.master.MasterMachineRepository machineRepository;
    private final com.jeevantech.payroll.repository.master.MasterWorkGradeRepository masterWorkGradeRepository;
    private final EmpAttendDailySummaryRepository attendSummaryRepository;
    private final TaskPerformanceService taskPerformanceService;
    private final com.jeevantech.payroll.repository.employee.EmpMasterRepository empMasterRepository;

    /**
     * Task work for the same window: one row per person per completed team, with their own rating,
     * efficiency and Bad/Good/Better, filtered by the person's branch, department and designation.
     */
    @Transactional(readOnly = true)
    public List<com.jeevantech.payroll.dto.response.employee.TaskPerformanceRow> getTaskDataByRange(
            LocalDate startDate, LocalDate endDate, Integer branchId, Integer departmentId, Integer designationId) {
        var outcomes = taskPerformanceService.memberOutcomes(startDate, endDate);
        if (outcomes.isEmpty()) return java.util.Collections.emptyList();

        List<String> empNos = outcomes.stream().map(o -> o.empNo()).distinct().collect(Collectors.toList());
        Map<String, com.jeevantech.payroll.entity.employee.EmpMaster> people = new HashMap<>();
        for (var e : empMasterRepository.findAllByEmpNoInWithJobDetail(empNos)) people.put(e.getEmpNo(), e);

        // A task team has no shift of its own; use the shift the person was marked on that day.
        Map<String, com.jeevantech.payroll.entity.master.MasterShift> shiftByEmpDay = new HashMap<>();
        for (EmpAttendDailySummary s : attendSummaryRepository.findByEmployeeInAndDateRange(empNos, startDate, endDate)) {
            if (s.getShift() != null && s.getEmployee() != null) {
                shiftByEmpDay.putIfAbsent(s.getEmployee().getEmpNo() + "_" + s.getAttendDate(), s.getShift());
            }
        }

        List<com.jeevantech.payroll.dto.response.employee.TaskPerformanceRow> rows = new java.util.ArrayList<>();
        for (var o : outcomes) {
            var emp = people.get(o.empNo());
            EmpJobDetail jd = emp != null ? emp.getJobDetail() : null;
            if (branchId != null && (jd == null || jd.getBranch() == null || !branchId.equals(jd.getBranch().getBranchId()))) continue;
            if (departmentId != null && (jd == null || jd.getDepartment() == null || !departmentId.equals(jd.getDepartment().getLookupId()))) continue;
            if (designationId != null && (jd == null || jd.getDesignation() == null || !designationId.equals(jd.getDesignation().getLookupId()))) continue;
            rows.add(com.jeevantech.payroll.dto.response.employee.TaskPerformanceRow.builder()
                    .date(o.date())
                    .empNo(o.empNo())
                    .empName(emp != null ? emp.getEmpName() : null)
                    .divisionName(jd != null && jd.getDivision() != null ? jd.getDivision().getLookupValue() : null)
                    .departmentName(jd != null && jd.getDepartment() != null ? jd.getDepartment().getLookupValue() : null)
                    .categoryName(jd != null && jd.getSalaryCategory() != null ? jd.getSalaryCategory().getCategoryName() : null)
                    .categoryId(jd != null && jd.getSalaryCategory() != null ? jd.getSalaryCategory().getId() : null)
                    .branchId(jd != null && jd.getBranch() != null ? jd.getBranch().getBranchId() : null)
                    .designationName(jd != null && jd.getDesignation() != null ? jd.getDesignation().getLookupValue() : null)
                    .shiftId(shiftOf(shiftByEmpDay, o.empNo(), o.date()) != null ? shiftOf(shiftByEmpDay, o.empNo(), o.date()).getShiftId() : null)
                    .shiftName(shiftOf(shiftByEmpDay, o.empNo(), o.date()) != null ? shiftOf(shiftByEmpDay, o.empNo(), o.date()).getShiftName() : null)
                    .remarks(o.remarks())
                    .taskNames(o.taskNames())
                    .estimatedHours(o.estimatedHours())
                    .workedHours(o.workedHours())
                    .overrunHours(o.overrunHours())
                    .teamRating(o.teamRating())
                    .rating(o.rating())
                    .efficiencyPercent(o.efficiencyPercent())
                    .performance(o.band())
                    .teamSize(o.teamSize())
                    .expectedMin(o.expectedMin())
                    .expectedMax(o.expectedMax())
                    .headcountStatus(o.headcountBand())
                    .build());
        }
        rows.sort(java.util.Comparator
                .comparing(com.jeevantech.payroll.dto.response.employee.TaskPerformanceRow::getDate).reversed()
                .thenComparing(com.jeevantech.payroll.dto.response.employee.TaskPerformanceRow::getEmpNo));
        return rows;
    }

    private static com.jeevantech.payroll.entity.master.MasterShift shiftOf(
            Map<String, com.jeevantech.payroll.entity.master.MasterShift> byEmpDay, String empNo, LocalDate date) {
        return byEmpDay.get(empNo + "_" + date);
    }

    @Transactional(readOnly = true)
    public List<MachineAssignmentResponse> getDashboardDataByRange(
            LocalDate startDate, LocalDate endDate, Integer branchId, Integer departmentId, Integer designationId, Integer shiftId) {

        // 1. Fetch completed assignments for the date range
        List<EmpMachineAssignment> assignments = assignmentRepository.findCompletedAssignmentsBetween(startDate, endDate);

        // 2. Extract unique employee numbers
        List<String> empNos = assignments.stream()
                .map(EmpMachineAssignment::getEmpNo)
                .distinct()
                .collect(Collectors.toList());

        if (empNos.isEmpty()) {
            return java.util.Collections.emptyList();
        }

        // 3. Fetch active grade assignments for these employees
        List<EmpWorkGradeAssignment> gradeAssignments = gradeAssignmentRepository.findAllByEmployee_EmpNoInAndStatus(empNos, "ACTIVE");

        // 4. Create maps for empNo -> grade string, and empNo -> expected machine count
        Map<String, String> empGradeMap = gradeAssignments.stream()
                .filter(ga -> ga.getWorkGrade() != null)
                .collect(Collectors.toMap(
                        ga -> ga.getEmployee().getEmpNo(),
                        ga -> ga.getWorkGrade().getGrade(),
                        (existing, replacement) -> existing // In case of duplicates, keep the first one
                ));

        Map<String, Integer> expectedMachineMap = gradeAssignments.stream()
                .filter(ga -> ga.getWorkGrade() != null && ga.getWorkGrade().getWorkCapacities() != null)
                .collect(Collectors.toMap(
                        ga -> ga.getEmployee().getEmpNo(),
                        ga -> ga.getWorkGrade().getWorkCapacities().stream()
                                .mapToInt(cap -> cap.getMachineCount() != null ? cap.getMachineCount() : 0)
                                .sum(),
                        (existing, replacement) -> existing
                ));

        // 4b. Bulk load assigned working grades for the work days
        List<Integer> assignedWorkGradeIds = assignments.stream()
                .map(EmpMachineAssignment::getWorkGradeId)
                .filter(Objects::nonNull)
                .distinct()
                .collect(Collectors.toList());
        Map<Integer, com.jeevantech.payroll.entity.master.MasterWorkGrade> workGradeMap = new HashMap<>();
        if (!assignedWorkGradeIds.isEmpty()) {
            masterWorkGradeRepository.findAllById(assignedWorkGradeIds).forEach(wg -> workGradeMap.put(wg.getWorkGradeId(), wg));
        }

        Map<Integer, Integer> workGradeCapacityCountMap = new HashMap<>();
        workGradeMap.forEach((id, wg) -> {
            int count = 0;
            if (wg.getWorkCapacities() != null) {
                count = wg.getWorkCapacities().stream()
                        .mapToInt(cap -> cap.getMachineCount() != null ? cap.getMachineCount() : 0)
                        .sum();
            }
            workGradeCapacityCountMap.put(id, count);
        });

        // 5. Bulk load Machines
        List<Integer> machineIds = assignments.stream()
                .filter(a -> a.getMachineIds() != null)
                .flatMap(a -> a.getMachineIds().stream())
                .distinct()
                .collect(Collectors.toList());
        Map<Integer, String> machineNameMap = new HashMap<>();
        Map<Integer, String> machineDivisionMap = new HashMap<>();
        Map<Integer, String> machineDepartmentMap = new HashMap<>();
        if (!machineIds.isEmpty()) {
            machineRepository.findAllById(machineIds).forEach(m -> {
                machineNameMap.put(m.getMachineId(), m.getMachineName());
                if (m.getDivision() != null) machineDivisionMap.put(m.getMachineId(), m.getDivision().getLookupValue());
                if (m.getDepartment() != null) machineDepartmentMap.put(m.getMachineId(), m.getDepartment().getLookupValue());
            });
        }

        // 5b. Fetch Attendance Daily Summaries for the exact employees and date range
        List<EmpAttendDailySummary> summaries = attendSummaryRepository.findByEmployeeInAndDateRange(empNos, startDate, endDate);
        Map<String, LocalTime> attendanceMap = summaries.stream()
                .filter(s -> s.getFirstInTime() != null)
                .collect(Collectors.toMap(
                        s -> s.getEmployee().getEmpNo() + "_" + s.getAttendDate().toString(),
                        EmpAttendDailySummary::getFirstInTime,
                        (existing, replacement) -> existing
                ));

        // 6. Map entities to response DTOs and set the explicit grade
        List<MachineAssignmentResponse> responses = assignments.stream()
                .map(assignment -> {
                    MachineAssignmentResponse response = mapToResponse(assignment);
                    
                    // Prioritize working-day grade assigned for this date/shift
                    Integer wgId = assignment.getWorkGradeId();
                    com.jeevantech.payroll.entity.master.MasterWorkGrade assignedWg = (wgId != null && workGradeMap.containsKey(wgId))
                            ? workGradeMap.get(wgId)
                            : assignment.getWorkGrade();

                    if (assignedWg != null) {
                        response.setGrade(assignedWg.getGrade());
                        response.setWorkGradeId(assignedWg.getWorkGradeId());
                        response.setWorkGradeName(assignedWg.getGrade());
                        
                        int expected = 0;
                        if (workGradeCapacityCountMap.containsKey(assignedWg.getWorkGradeId())) {
                            expected = workGradeCapacityCountMap.get(assignedWg.getWorkGradeId());
                        } else if (assignedWg.getWorkCapacities() != null) {
                            expected = assignedWg.getWorkCapacities().stream()
                                    .mapToInt(cap -> cap.getMachineCount() != null ? cap.getMachineCount() : 0)
                                    .sum();
                            workGradeCapacityCountMap.put(assignedWg.getWorkGradeId(), expected);
                        }
                        response.setExpectedMachineCount(expected);
                    } else {
                        response.setGrade(empGradeMap.getOrDefault(assignment.getEmpNo(), "-"));
                        response.setExpectedMachineCount(expectedMachineMap.getOrDefault(assignment.getEmpNo(), 0));
                    }
                    
                    if (assignment.getMachineIds() != null && !assignment.getMachineIds().isEmpty()) {
                        String machineNames = assignment.getMachineIds().stream()
                                .map(machineNameMap::get)
                                .filter(java.util.Objects::nonNull)
                                .distinct()
                                .collect(Collectors.joining(", "));
                        response.setMachineNo(machineNames);
                        
                        String machineDivs = assignment.getMachineIds().stream()
                                .map(machineDivisionMap::get)
                                .filter(java.util.Objects::nonNull)
                                .distinct()
                                .collect(Collectors.joining(", "));
                        response.setMachineDivision(machineDivs.isEmpty() ? "-" : machineDivs);
                        
                        String machineDepts = assignment.getMachineIds().stream()
                                .map(machineDepartmentMap::get)
                                .filter(java.util.Objects::nonNull)
                                .distinct()
                                .collect(Collectors.joining(", "));
                        response.setMachineDepartment(machineDepts.isEmpty() ? "-" : machineDepts);
                    } else {
                        response.setMachineDivision("-");
                        response.setMachineDepartment("-");
                    }
                    
                    String attendDateStr = assignment.getEffectiveFrom() != null ? assignment.getEffectiveFrom().toString() : "-";
                    response.setAttendDate(attendDateStr);
                    
                    String key = assignment.getEmpNo() + "_" + attendDateStr;
                    LocalTime punchIn = attendanceMap.get(key);
                    response.setPunchInTime(punchIn != null ? punchIn.toString() : "-");
                    
                    response.setActualMachineCount(assignment.getMachineIds() != null ? assignment.getMachineIds().size() : 0);
                    
                    int expected = response.getExpectedMachineCount() != null ? response.getExpectedMachineCount() : 0;
                    int actual = response.getActualMachineCount() != null ? response.getActualMachineCount() : 0;
                    if (actual < expected) {
                        response.setMachineCompareStatus("Low");
                    } else if (actual > expected) {
                        response.setMachineCompareStatus("High");
                    } else {
                        response.setMachineCompareStatus("Equal");
                    }
                    
                    return response;
                })
                .collect(Collectors.toList());

        // 7. Apply additional filtering
        return filterAssignments(responses, branchId, departmentId, designationId, shiftId);
    }

    private List<MachineAssignmentResponse> filterAssignments(
            List<MachineAssignmentResponse> list, Integer branchId, Integer departmentId, Integer designationId, Integer shiftId) {
        return list.stream().filter(item -> {
            if (branchId != null && !branchId.equals(item.getBranchId())) return false;
            if (departmentId != null && !departmentId.equals(item.getDepartmentId())) return false;
            if (designationId != null && !designationId.equals(item.getDesignationId())) return false;
            if (shiftId != null && !shiftId.equals(item.getShiftId())) return false;
            return true;
        }).collect(Collectors.toList());
    }

    private MachineAssignmentResponse mapToResponse(EmpMachineAssignment assignment) {
        String division = "-";
        String department = "-";
        String categoryName = "-";
        Integer categoryId = null;
        Integer branchId = null;
        String branchName = null;
        Integer designationId = null;
        String designationName = null;
        Integer departmentId = null;

        if (assignment.getEmployee() != null && assignment.getEmployee().getJobDetail() != null) {
            EmpJobDetail jd = assignment.getEmployee().getJobDetail();
            if (jd.getDivision() != null) {
                division = jd.getDivision().getLookupValue();
            }
            if (jd.getDepartment() != null) {
                department = jd.getDepartment().getLookupValue();
                departmentId = jd.getDepartment().getLookupId();
            }
            if (jd.getBranch() != null) {
                branchId = jd.getBranch().getBranchId();
                branchName = jd.getBranch().getBranchName();
            }
            if (jd.getDesignation() != null) {
                designationId = jd.getDesignation().getLookupId();
                designationName = jd.getDesignation().getLookupValue();
            }
            if (jd.getSalaryCategory() != null) {
                categoryName = jd.getSalaryCategory().getCategoryName();
                categoryId = jd.getSalaryCategory().getId();
            }
        }
        
        return MachineAssignmentResponse.builder()
                .id(assignment.getId().toString())
                .empNo(assignment.getEmpNo())
                .empName(assignment.getEmployee() != null ? assignment.getEmployee().getFirstName() + " " + assignment.getEmployee().getLastName() : "-")
                .division(division)
                .department(department)
                .categoryName(categoryName)
                .categoryId(categoryId)
                .machineIds(assignment.getMachineIds())
                .machineNo("-")
                .shiftId(assignment.getShiftId())
                .shiftName(assignment.getShift() != null ? assignment.getShift().getShiftName() : "-")
                .efficiencyText(assignment.getEfficiencyText())
                .workHours(assignment.getWorkHours())
                .performance(assignment.getPerformance())
                .remarks(assignment.getRemarks())
                .branchId(branchId)
                .branchName(branchName)
                .designationId(designationId)
                .designationName(designationName)
                .departmentId(departmentId)
                .workCapacityIds(assignment.getWorkCapacityIds())
                .jobDetailIds(assignment.getJobDetailIds())
                .workGradeId(assignment.getWorkGradeId())
                .workGradeName(assignment.getWorkGrade() != null ? assignment.getWorkGrade().getGrade() : null)
                .grade(assignment.getWorkGrade() != null ? assignment.getWorkGrade().getGrade() : null)
                .build();
    }
}
