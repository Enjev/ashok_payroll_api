package com.jeevantech.payroll.service.employee;

import com.jeevantech.payroll.dto.response.employee.WorkValidationResponse;
import com.jeevantech.payroll.entity.employee.EmpJobDetail;
import com.jeevantech.payroll.entity.employee.EmpMachineAssignment;
import com.jeevantech.payroll.entity.tams.EmpAttendDailySummary;
import com.jeevantech.payroll.repository.employee.EmpMachineAssignmentRepository;
import com.jeevantech.payroll.repository.master.MasterMachineRepository;
import com.jeevantech.payroll.repository.tams.EmpAttendDailySummaryRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Service for the Work Validation Report.
 *
 * <p>This report reconciles two independent data sources:
 * <ol>
 *   <li><b>Attendance</b> ({@code emp_attend_daily_summary}): who punched in/out.</li>
 *   <li><b>Work Management</b> ({@code emp_machine_assignment}): who was assigned to machines.</li>
 * </ol>
 *
 * <p>The cross-check yields three mutually exclusive statuses:
 * <ul>
 *   <li><b>Worked</b>                  – Present &amp; machine assigned (performance may be pending).</li>
 *   <li><b>Present - No Assignment</b> – Punched in but no machine was assigned for that day.</li>
 *   <li><b>Assigned - Absent</b>       – Machine assigned but employee never punched in.</li>
 * </ul>
 */
@Service
@RequiredArgsConstructor
public class WorkValidationService {

    private final EmpAttendDailySummaryRepository attendSummaryRepository;
    private final EmpMachineAssignmentRepository assignmentRepository;
    private final MasterMachineRepository machineRepository;

    // Attendance statuses considered "present" (showed up)
    private static final List<String> PRESENT_STATUSES = List.of("PRESENT", "HALF_DAY");

    // Attendance statuses considered "absent" (used for the ASSIGNED_ABSENT scenario)
    private static final List<String> ALL_NON_PRESENT_STATUSES = List.of("ABSENT", "WEEK_OFF", "HOLIDAY", "LEAVE", "ANOMALY");

    @Transactional(readOnly = true)
    public List<WorkValidationResponse> getWorkValidationReport(
            LocalDate startDate,
            LocalDate endDate,
            boolean includeAbsent,
            Integer branchId,
            Integer divisionId,
            Integer departmentId,
            Integer shiftId,
            String categoryName,
            String status,
            String attendanceStatus) {

        // ── 1. Fetch attendance records based on what statuses we want ─────────
        List<String> statusFilter = new ArrayList<>(PRESENT_STATUSES);
        if (includeAbsent) {
            statusFilter.addAll(ALL_NON_PRESENT_STATUSES);
        }
        if (attendanceStatus != null && !attendanceStatus.isEmpty()) {
            statusFilter = List.of(attendanceStatus);
        }
        List<EmpAttendDailySummary> attendanceRecords =
                attendSummaryRepository.findByDateRangeAndStatuses(startDate, endDate, statusFilter);

        // ── 2. Fetch ALL machine assignments (pending + completed) in range ────
        List<EmpMachineAssignment> allAssignments =
                assignmentRepository.findAllAssignmentsBetween(startDate, endDate);

        // ── 3. Build machine name lookup map ──────────────────────────────────
        List<Integer> machineIds = allAssignments.stream()
                .filter(a -> a.getMachineIds() != null)
                .flatMap(a -> a.getMachineIds().stream())
                .distinct()
                .collect(Collectors.toList());
        Map<Integer, String> machineNameMap = new HashMap<>();
        if (!machineIds.isEmpty()) {
            machineRepository.findAllById(machineIds)
                    .forEach(m -> machineNameMap.put(m.getMachineId(), m.getMachineName()));
        }

        // ── 4. Index assignments by empNo_date key ────────────────────────────
        // Key: empNo + "_" + effectiveFrom date
        Map<String, EmpMachineAssignment> assignmentMap = allAssignments.stream()
                .collect(Collectors.toMap(
                        a -> a.getEmpNo() + "_" + (a.getEffectiveFrom() != null ? a.getEffectiveFrom().toString() : ""),
                        a -> a,
                        (existing, replacement) -> existing // Keep first on duplicate key
                ));

        // ── 5. Index attendance by empNo_date key ────────────────────────────
        Map<String, EmpAttendDailySummary> attendanceMap = attendanceRecords.stream()
                .collect(Collectors.toMap(
                        s -> s.getEmployee().getEmpNo() + "_" + s.getAttendDate().toString(),
                        s -> s,
                        (existing, replacement) -> existing
                ));

        // ── 6. Collect all unique empNo+date keys across both sources ─────────
        Set<String> allKeys = new HashSet<>();
        allKeys.addAll(attendanceMap.keySet());
        // Only add assignment keys that correspond to a present employee OR
        // that have no attendance record (ASSIGNED_ABSENT scenario)
        allKeys.addAll(assignmentMap.keySet());

        // ── 7. Build response rows ─────────────────────────────────────────────
        List<WorkValidationResponse> responses = new ArrayList<>();

        for (String key : allKeys) {
            EmpAttendDailySummary attend = attendanceMap.get(key);
            EmpMachineAssignment assignment = assignmentMap.get(key);

            // Skip the ASSIGNED_ABSENT rows if includeAbsent is false
            // (we only fetched present statuses, so absent employees won't be in attendanceMap)
            if (attend == null && !includeAbsent) {
                // assignment exists but no attendance record — only show if includeAbsent
                continue;
            }

            WorkValidationResponse row = buildRow(key, attend, assignment, machineNameMap);

            // ── 8. Apply optional filters ──────────────────────────────────────
            if (branchId != null && !branchId.equals(row.getBranchId())) continue;
            if (divisionId != null && !divisionId.equals(row.getDivisionId())) continue;
            if (departmentId != null && !departmentId.equals(row.getDepartmentId())) continue;
            if (shiftId != null && !shiftId.equals(row.getShiftId())) continue;
            if (categoryName != null && !categoryName.isEmpty()
                    && !categoryName.equalsIgnoreCase(row.getCategoryName())) continue;
            if (status != null && !status.isEmpty()
                    && !status.equalsIgnoreCase(row.getAssignmentStatus())) continue;

            responses.add(row);
        }

        // Sort by date, then emp no
        responses.sort(Comparator
                .comparing(WorkValidationResponse::getAttendDate, Comparator.nullsLast(Comparator.naturalOrder()))
                .thenComparing(WorkValidationResponse::getEmpNo, Comparator.nullsLast(Comparator.naturalOrder())));

        return responses;
    }

    // ── Private Helpers ────────────────────────────────────────────────────────

    private WorkValidationResponse buildRow(
            String key,
            EmpAttendDailySummary attend,
            EmpMachineAssignment assignment,
            Map<Integer, String> machineNameMap) {

        WorkValidationResponse.WorkValidationResponseBuilder builder = WorkValidationResponse.builder();

        // ── Employee identity: prefer attendance record, fallback to assignment ──
        if (attend != null && attend.getEmployee() != null) {
            var emp = attend.getEmployee();
            builder.empNo(emp.getEmpNo());
            builder.empName(nullSafeFullName(emp.getFirstName(), emp.getLastName()));
            builder.attendDate(attend.getAttendDate() != null ? attend.getAttendDate().toString() : "-");
            builder.attendanceStatus(attend.getStatus());
            builder.firstInTime(attend.getFirstInTime() != null ? attend.getFirstInTime().toString() : "-");
            builder.lastOutTime(attend.getLastOutTime() != null ? attend.getLastOutTime().toString() : "-");
            builder.workHours(attend.getTotalWorkHours() != null ? attend.getTotalWorkHours().toPlainString() : "-");
            builder.shiftName(attend.getShift() != null ? attend.getShift().getShiftName() : "-");
            builder.shiftId(attend.getShift() != null ? attend.getShift().getShiftId() : null);

            extractJobDetails(builder, emp.getJobDetail());

        } else if (assignment != null && assignment.getEmployee() != null) {
            // ASSIGNED_ABSENT: no punch-in record, pull identity from assignment
            var emp = assignment.getEmployee();
            builder.empNo(emp.getEmpNo());
            builder.empName(nullSafeFullName(emp.getFirstName(), emp.getLastName()));
            builder.attendDate(assignment.getEffectiveFrom() != null ? assignment.getEffectiveFrom().toString() : "-");
            builder.attendanceStatus("ABSENT");
            builder.firstInTime("-");
            builder.lastOutTime("-");
            builder.workHours("-");
            builder.shiftName(assignment.getShift() != null ? assignment.getShift().getShiftName() : "-");
            builder.shiftId(assignment.getShiftId());

            extractJobDetails(builder, emp.getJobDetail());
        } else {
            // Fallback: parse empNo from key
            String empNo = key.contains("_") ? key.substring(0, key.lastIndexOf("_")) : key;
            builder.empNo(empNo).empName("-").attendDate("-").attendanceStatus("-")
                   .firstInTime("-").lastOutTime("-").workHours("-").shiftName("-");
        }

        // ── Machine assignment data ────────────────────────────────────────────
        if (assignment != null) {
            String machineNames = "-";
            if (assignment.getMachineIds() != null && !assignment.getMachineIds().isEmpty()) {
                machineNames = assignment.getMachineIds().stream()
                        .map(machineNameMap::get)
                        .filter(Objects::nonNull)
                        .distinct()
                        .collect(Collectors.joining(", "));
                if (machineNames.isEmpty()) machineNames = "-";
            }
            builder.allocatedMachines(machineNames);
            builder.performance(nonEmpty(assignment.getPerformance()));
            builder.efficiencyText(nonEmpty(assignment.getEfficiencyText()));
            builder.loggedHours(nonEmpty(assignment.getWorkHours()));
        } else {
            builder.allocatedMachines("-");
            builder.performance("-");
            builder.efficiencyText("-");
            builder.loggedHours("-");
        }

        // ── Derived cross-check status ─────────────────────────────────────────
        boolean isPresent = attend != null && PRESENT_STATUSES.contains(attend.getStatus());
        boolean hasAssignment = assignment != null;

        String assignmentStatus;
        if (isPresent && hasAssignment) {
            assignmentStatus = "Worked";
        } else if (isPresent) {
            assignmentStatus = "Present - No Assignment";
        } else if (hasAssignment) {
            assignmentStatus = "Assigned - Absent";
        } else {
            assignmentStatus = "Absent";
        }
        builder.assignmentStatus(assignmentStatus);

        return builder.build();
    }

    private void extractJobDetails(WorkValidationResponse.WorkValidationResponseBuilder builder, EmpJobDetail jd) {
        if (jd == null) {
            builder.division("-").divisionId(null).department("-").categoryName("-").branchId(null).branchName("-");
            return;
        }
        builder.division(jd.getDivision() != null ? jd.getDivision().getLookupValue() : "-");
        builder.divisionId(jd.getDivision() != null ? jd.getDivision().getLookupId() : null);
        builder.department(jd.getDepartment() != null ? jd.getDepartment().getLookupValue() : "-");
        builder.departmentId(jd.getDepartment() != null ? jd.getDepartment().getLookupId() : null);
        builder.categoryName(jd.getSalaryCategory() != null ? jd.getSalaryCategory().getCategoryName() : "-");
        builder.branchId(jd.getBranch() != null ? jd.getBranch().getBranchId() : null);
        builder.branchName(jd.getBranch() != null ? jd.getBranch().getBranchName() : "-");
    }

    private String nullSafeFullName(String first, String last) {
        String f = first != null ? first.trim() : "";
        String l = last != null ? last.trim() : "";
        String name = (f + " " + l).trim();
        return name.isEmpty() ? "-" : name;
    }

    private String nonEmpty(String val) {
        return (val == null || val.isBlank()) ? "-" : val;
    }
}
