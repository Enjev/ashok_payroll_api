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
import java.util.stream.Collectors;
import java.time.LocalTime;

@Service
@RequiredArgsConstructor
public class PerformanceDashboardService {

    private final EmpMachineAssignmentRepository assignmentRepository;
    private final EmpWorkGradeAssignmentRepository gradeAssignmentRepository;
    private final com.jeevantech.payroll.repository.master.MasterMachineRepository machineRepository;
    private final EmpAttendDailySummaryRepository attendSummaryRepository;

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

        // 5. Bulk load Machines
        List<Integer> machineIds = assignments.stream()
                .filter(a -> a.getMachineIds() != null)
                .flatMap(a -> a.getMachineIds().stream())
                .distinct()
                .collect(Collectors.toList());
        Map<Integer, String> machineMap = new HashMap<>();
        if (!machineIds.isEmpty()) {
            machineRepository.findAllById(machineIds).forEach(m -> machineMap.put(m.getMachineId(), m.getMachineName()));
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
                    response.setGrade(empGradeMap.getOrDefault(assignment.getEmpNo(), "-"));
                    
                    if (assignment.getMachineIds() != null && !assignment.getMachineIds().isEmpty()) {
                        String machineNames = assignment.getMachineIds().stream()
                                .map(machineMap::get)
                                .filter(java.util.Objects::nonNull)
                                .collect(Collectors.joining(", "));
                        response.setMachineNo(machineNames);
                    }
                    
                    String attendDateStr = assignment.getEffectiveFrom() != null ? assignment.getEffectiveFrom().toString() : "-";
                    response.setAttendDate(attendDateStr);
                    
                    String key = assignment.getEmpNo() + "_" + attendDateStr;
                    LocalTime punchIn = attendanceMap.get(key);
                    response.setPunchInTime(punchIn != null ? punchIn.toString() : "-");
                    
                    response.setExpectedMachineCount(expectedMachineMap.getOrDefault(assignment.getEmpNo(), 0));
                    response.setActualMachineCount(assignment.getMachineIds() != null ? assignment.getMachineIds().size() : 0);
                    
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
        }
        
        return MachineAssignmentResponse.builder()
                .id(assignment.getId().toString())
                .empNo(assignment.getEmpNo())
                .empName(assignment.getEmployee() != null ? assignment.getEmployee().getFirstName() + " " + assignment.getEmployee().getLastName() : "-")
                .division(division)
                .department(department)
                .machineIds(assignment.getMachineIds())
                .machineNo("-")
                .shiftId(assignment.getShiftId())
                .shiftName(assignment.getShift() != null ? assignment.getShift().getShiftName() : "-")
                .efficiencyText(assignment.getEfficiencyText())
                .workHours(assignment.getWorkHours())
                .performance(assignment.getPerformance())
                .branchId(branchId)
                .branchName(branchName)
                .designationId(designationId)
                .designationName(designationName)
                .departmentId(departmentId)
                .workCapacityIds(assignment.getWorkCapacityIds())
                .jobDetailIds(assignment.getJobDetailIds())
                .build();
    }
}
