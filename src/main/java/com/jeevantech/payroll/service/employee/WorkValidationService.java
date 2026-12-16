package com.jeevantech.payroll.service.employee;

import com.jeevantech.payroll.dto.request.employee.WorkValidationGroupBy;
import com.jeevantech.payroll.dto.response.employee.WorkValidationGroupedResponse;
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

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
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
    // Task teams count as work too, so their members are not reported as "Present - No Assignment".
    private final com.jeevantech.payroll.repository.employee.EmpTaskAssignmentRepository taskAssignmentRepository;
    private final com.jeevantech.payroll.repository.master.MasterTaskRepository taskRepository;
    private final com.jeevantech.payroll.repository.master.MasterWorkGradeRepository masterWorkGradeRepository;
    private final com.jeevantech.payroll.repository.employee.EmpWorkGradeAssignmentRepository gradeAssignmentRepository;
    private final com.jeevantech.payroll.repository.employee.EmpJobDetailRepository jobDetailRepository;
    private final com.jeevantech.payroll.repository.employee.EmpMasterRepository empMasterRepository;

    // Attendance statuses considered "present" (showed up)
    private static final List<String> PRESENT_STATUSES = List.of("PRESENT", "HALF_DAY");

    // Attendance statuses considered "absent" (used for the ASSIGNED_ABSENT scenario)
    private static final List<String> ALL_NON_PRESENT_STATUSES = List.of("ABSENT", "WEEK_OFF", "HOLIDAY", "LEAVE", "ANOMALY");

    @Transactional(readOnly = true)
    public Page<WorkValidationResponse> getWorkValidationReport(
            LocalDate startDate,
            LocalDate endDate,
            boolean includeAbsent,
            Integer branchId,
            Integer divisionId,
            Integer departmentId,
            Integer shiftId,
            String categoryName,
            String status,
            String attendanceStatus,
            String searchTerm,
            WorkValidationGroupBy groupBy,
            Pageable pageable) {

        // ── 0. Fetch qualifying employees based on org filters ─────────────────
        List<EmpAttendDailySummary> attendanceRecords;
        List<EmpMachineAssignment> allAssignments;

        List<String> statusFilter = new ArrayList<>(PRESENT_STATUSES);
        if (includeAbsent) {
            statusFilter.addAll(ALL_NON_PRESENT_STATUSES);
        }
        if (attendanceStatus != null && !attendanceStatus.isEmpty()) {
            statusFilter = List.of(attendanceStatus);
        }

        if (branchId == null && (categoryName == null || categoryName.trim().isEmpty()) && divisionId == null && departmentId == null) {
            // No org filters: fetch all for date range
            attendanceRecords = attendSummaryRepository.findByDateRangeAndStatuses(startDate, endDate, statusFilter);
            allAssignments = assignmentRepository.findAllAssignmentsBetween(startDate, endDate);
        } else {
            List<String> qualifyingEmpNos = jobDetailRepository.findEmpNosForWorkValidation(
                    branchId, categoryName, divisionId, departmentId
            );

            if (qualifyingEmpNos.isEmpty()) {
                return new PageImpl<>(Collections.emptyList(), pageable, 0);
            }

            attendanceRecords = attendSummaryRepository.findByEmpNosAndDateRangeAndStatuses(qualifyingEmpNos, startDate, endDate, statusFilter);
            allAssignments = assignmentRepository.findByEmpNosAndAssignmentsBetween(qualifyingEmpNos, startDate, endDate);
        }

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

        // ── 4b. Task teams, keyed the same way: empNo_date -> that person's task result ──
        Map<String, TaskInfo> taskTeamByKey = new HashMap<>();
        var taskTeams = taskAssignmentRepository.findByAssignmentDateBetween(startDate, endDate);
        if (!taskTeams.isEmpty()) {
            Map<Integer, String> taskNames = new HashMap<>();
            taskRepository.findAllById(taskTeams.stream().flatMap(t -> t.getTaskIds().stream()).collect(Collectors.toSet()))
                    .forEach(t -> taskNames.put(t.getTaskId(), t.getTaskName()));
            // One person can do several tasks in a day: their rows are merged into one entry.
            Map<String, TaskDay> taskDays = new LinkedHashMap<>();
            for (var team : taskTeams) {
                String names = team.getTaskIds().stream().map(taskNames::get).filter(Objects::nonNull)
                        .collect(Collectors.joining(", "));
                boolean done = "COMPLETED".equals(team.getStatus());
                // A person's logged hours are their own time on the task (all their stints), not the
                // team's elapsed time: people join and leave while the task runs.
                Map<String, java.math.BigDecimal> ownHours = new LinkedHashMap<>();
                Map<String, java.math.BigDecimal> ownRating = new LinkedHashMap<>();
                for (var s : team.getMembers()) {
                    if (s.getTaskHours() != null) ownHours.merge(s.getEmpNo(), s.getTaskHours(), java.math.BigDecimal::add);
                    else ownHours.putIfAbsent(s.getEmpNo(), null);
                    if (s.getRating() != null) ownRating.put(s.getEmpNo(), s.getRating());
                    else ownRating.putIfAbsent(s.getEmpNo(), null);
                }
                for (var e : ownRating.entrySet()) {
                    String empNo = e.getKey();
                    java.math.BigDecimal hours = ownHours.get(empNo);
                    java.math.BigDecimal own = e.getValue() != null ? e.getValue() : team.getTeamRating();
                    // The overrun penalty uses this person's own time, falling back to the team's.
                    java.math.BigDecimal workedForPerson = hours != null && hours.signum() > 0 ? hours : team.getWorkedHours();
                    taskDays.computeIfAbsent(empNo + "_" + team.getAssignmentDate(), k -> new TaskDay()).add(
                            names, hours,
                            done && team.getTeamRating() != null ? team.getTeamRating().toPlainString() : "-",
                            done && own != null ? own.toPlainString() : "-",
                            done ? TaskRatings.efficiencyPercent(own, team.getEstimatedHours(), workedForPerson) : null);
                }
            }
            taskDays.forEach((k, d) -> taskTeamByKey.put(k, d.toInfo()));
        }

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
        // A task member who never punched in is an "Assigned - Absent" row, like a machine one.
        if (includeAbsent) allKeys.addAll(taskTeamByKey.keySet());

        // ── 6b. Bulk load Working Grades and Profile Grades for report ────────
        List<Integer> workGradeIds = allAssignments.stream()
                .map(EmpMachineAssignment::getWorkGradeId)
                .filter(Objects::nonNull)
                .distinct()
                .collect(Collectors.toList());
        Map<Integer, com.jeevantech.payroll.entity.master.MasterWorkGrade> workGradeMap = new HashMap<>();
        if (!workGradeIds.isEmpty()) {
            masterWorkGradeRepository.findAllById(workGradeIds)
                    .forEach(wg -> workGradeMap.put(wg.getWorkGradeId(), wg));
        }

        List<String> allEmpNos = allKeys.stream()
                .map(k -> k.contains("_") ? k.substring(0, k.indexOf("_")) : k)
                .distinct()
                .collect(Collectors.toList());
        Map<String, com.jeevantech.payroll.entity.master.MasterWorkGrade> empProfileGradeMap = new HashMap<>();
        if (!allEmpNos.isEmpty()) {
            gradeAssignmentRepository.findAllByEmployee_EmpNoInAndStatus(allEmpNos, "ACTIVE")
                    .forEach(ga -> {
                        if (ga.getWorkGrade() != null && ga.getEmployee() != null) {
                            empProfileGradeMap.putIfAbsent(ga.getEmployee().getEmpNo(), ga.getWorkGrade());
                        }
                    });
        }

        // Names and org details for task members who have no attendance row to read them from.
        Map<String, com.jeevantech.payroll.entity.employee.EmpMaster> taskEmployees = new HashMap<>();
        if (includeAbsent && !taskTeamByKey.isEmpty()) {
            Set<String> needed = taskTeamByKey.keySet().stream()
                    .filter(k -> !attendanceMap.containsKey(k))
                    .map(k -> k.substring(0, k.indexOf("_")))
                    .collect(Collectors.toSet());
            if (!needed.isEmpty()) {
                empMasterRepository.findAllByEmpNoInWithJobDetail(needed).forEach(e -> taskEmployees.put(e.getEmpNo(), e));
            }
        }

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

            TaskInfo taskTeam = assignment == null ? taskTeamByKey.get(key) : null;
            WorkValidationResponse row = buildRow(key, attend, assignment, machineNameMap, workGradeMap, empProfileGradeMap,
                    taskTeam != null && attend == null ? taskEmployees.get(key.substring(0, key.indexOf("_"))) : null);
            if (assignment != null) {
                row.setWorkType("MACHINE");
            } else if (taskTeam != null) {
                row.setWorkType("TASK");
                row.setAllocatedMachines("Task: " + taskTeam.names());
                row.setLoggedHours(taskTeam.hours());
                row.setTaskNames(taskTeam.names());
                row.setTaskTeamRating(taskTeam.teamRating());
                row.setTaskRating(taskTeam.rating());
                if (taskTeam.efficiency() != null) {
                    row.setTaskEfficiency(taskTeam.efficiency().toPlainString() + "%");
                    row.setEfficiencyText(taskTeam.efficiency().toPlainString() + "%");
                    row.setPerformance(taskTeam.band());
                }
                if ("Present - No Assignment".equals(row.getAssignmentStatus())) {
                    row.setAssignmentStatus("Worked");
                } else if ("Absent".equals(row.getAssignmentStatus())) {
                    row.setAssignmentStatus("Assigned - Absent");
                }
            }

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

        // ── 9. Apply Search Term (In-Memory) ──────────────────────────────────
        if (searchTerm != null && !searchTerm.trim().isEmpty()) {
            String q = searchTerm.trim().toLowerCase();
            responses = responses.stream().filter(item ->
                    (item.getEmpNo() != null && item.getEmpNo().toLowerCase().contains(q)) ||
                    (item.getEmpName() != null && item.getEmpName().toLowerCase().contains(q)) ||
                    (item.getAllocatedMachines() != null && item.getAllocatedMachines().toLowerCase().contains(q)) ||
                    (item.getDepartment() != null && item.getDepartment().toLowerCase().contains(q)) ||
                    (item.getShiftName() != null && item.getShiftName().toLowerCase().contains(q)) ||
                    (item.getCategoryName() != null && item.getCategoryName().toLowerCase().contains(q)) ||
                    (item.getAttendanceStatus() != null && item.getAttendanceStatus().toLowerCase().contains(q)) ||
                    (item.getAssignmentStatus() != null && item.getAssignmentStatus().toLowerCase().contains(q))
            ).collect(Collectors.toList());
        }

        // Ordered before paging, so a page is a slice of the whole report in the chosen order
        if (groupBy != null) {
            responses = WorkValidationGrouping.ordered(responses, groupBy);
        }

        // ── 10. Paginate (In-Memory) ─────────────────────────────────────────
        int start = (int) pageable.getOffset();
        int end = Math.min((start + pageable.getPageSize()), responses.size());
        
        List<WorkValidationResponse> pageContent;
        if (start > responses.size()) {
            pageContent = new ArrayList<>();
        } else {
            pageContent = responses.subList(start, end);
        }

        return new PageImpl<>(pageContent, pageable, responses.size());
    }

    @Transactional(readOnly = true)
    public List<WorkValidationResponse> getWorkValidationReportAll(
            LocalDate startDate,
            LocalDate endDate,
            boolean includeAbsent,
            Integer branchId,
            Integer divisionId,
            Integer departmentId,
            Integer shiftId,
            String categoryName,
            String status,
            String attendanceStatus,
            String searchTerm,
            WorkValidationGroupBy groupBy) {
            
        // We can just call the paginated version with a huge page size to reuse the logic
        Page<WorkValidationResponse> page = getWorkValidationReport(
                startDate, endDate, includeAbsent, branchId, divisionId, departmentId, shiftId,
                categoryName, status, attendanceStatus, searchTerm, groupBy, PageRequest.of(0, Integer.MAX_VALUE));
        return page.getContent();
    }

    /**
     * The same report, filtered the same way, arranged in groups (Division > Department > Shift unless
     * {@code groupBy} says otherwise) with totals at every level. Not paged: the screen opens the groups it needs.
     */
    @Transactional(readOnly = true)
    public WorkValidationGroupedResponse getWorkValidationReportGrouped(
            LocalDate startDate,
            LocalDate endDate,
            boolean includeAbsent,
            Integer branchId,
            Integer divisionId,
            Integer departmentId,
            Integer shiftId,
            String categoryName,
            String status,
            String attendanceStatus,
            String searchTerm,
            WorkValidationGroupBy groupBy) {
        if (endDate.isBefore(startDate)) {
            throw new IllegalArgumentException("End date cannot be before the start date");
        }
        return WorkValidationGrouping.group(getWorkValidationReportAll(
                startDate, endDate, includeAbsent, branchId, divisionId, departmentId, shiftId,
                categoryName, status, attendanceStatus, searchTerm, null), groupBy);
    }

    // ── Private Helpers ────────────────────────────────────────────────────────

    private WorkValidationResponse buildRow(
            String key,
            EmpAttendDailySummary attend,
            EmpMachineAssignment assignment,
            Map<Integer, String> machineNameMap,
            Map<Integer, com.jeevantech.payroll.entity.master.MasterWorkGrade> workGradeMap,
            Map<String, com.jeevantech.payroll.entity.master.MasterWorkGrade> empProfileGradeMap,
            com.jeevantech.payroll.entity.employee.EmpMaster taskMember) {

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
        } else if (taskMember != null) {
            // ASSIGNED_ABSENT for a task team: identity and org details come from the employee record
            builder.empNo(taskMember.getEmpNo());
            builder.empName(nullSafeFullName(taskMember.getFirstName(), taskMember.getLastName()));
            builder.attendDate(key.substring(key.indexOf("_") + 1));
            builder.attendanceStatus("ABSENT");
            builder.firstInTime("-");
            builder.lastOutTime("-");
            builder.workHours("-");
            builder.shiftName("-");
            extractJobDetails(builder, taskMember.getJobDetail());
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

        // ── Work Grade (prioritize working-day assignment grade, fallback to profile grade) ──
        String empNoForGrade = (attend != null && attend.getEmployee() != null)
                ? attend.getEmployee().getEmpNo()
                : (assignment != null && assignment.getEmpNo() != null ? assignment.getEmpNo() : (key.contains("_") ? key.substring(0, key.indexOf("_")) : key));

        if (assignment != null && assignment.getWorkGradeId() != null && workGradeMap.containsKey(assignment.getWorkGradeId())) {
            com.jeevantech.payroll.entity.master.MasterWorkGrade wg = workGradeMap.get(assignment.getWorkGradeId());
            builder.workGradeId(wg.getWorkGradeId());
            builder.workGrade(wg.getGrade());
        } else if (assignment != null && assignment.getWorkGrade() != null) {
            builder.workGradeId(assignment.getWorkGrade().getWorkGradeId());
            builder.workGrade(assignment.getWorkGrade().getGrade());
        } else if (empNoForGrade != null && empProfileGradeMap.containsKey(empNoForGrade)) {
            com.jeevantech.payroll.entity.master.MasterWorkGrade wg = empProfileGradeMap.get(empNoForGrade);
            builder.workGradeId(wg.getWorkGradeId());
            builder.workGrade(wg.getGrade());
        } else {
            builder.workGrade("-");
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

    /** One person's result on a task team that day. */
    private record TaskInfo(String names, String hours, String teamRating, String rating,
                            java.math.BigDecimal efficiency, String band) {}

    /**
     * One person's task work for one day, possibly across several tasks: hours add up, and efficiency
     * is averaged weighted by the hours spent on each task (plain average when hours are unknown).
     */
    private static final class TaskDay {
        private final Set<String> names = new LinkedHashSet<>();
        private java.math.BigDecimal hours;
        private boolean allHoursKnown = true;
        private String teamRating = "-";
        private String rating = "-";
        private java.math.BigDecimal effSum = java.math.BigDecimal.ZERO;
        private java.math.BigDecimal effWeightedSum = java.math.BigDecimal.ZERO;
        private java.math.BigDecimal effWeight = java.math.BigDecimal.ZERO;
        private int effCount;

        void add(String taskNames, java.math.BigDecimal taskHours, String team, String own, java.math.BigDecimal efficiency) {
            names.add(taskNames);
            if (taskHours == null) allHoursKnown = false;
            else hours = hours == null ? taskHours : hours.add(taskHours);
            if ("-".equals(teamRating)) teamRating = team;
            if ("-".equals(rating)) rating = own;
            if (efficiency != null) {
                effSum = effSum.add(efficiency);
                effCount++;
                if (taskHours != null) {
                    effWeightedSum = effWeightedSum.add(efficiency.multiply(taskHours));
                    effWeight = effWeight.add(taskHours);
                }
            }
        }

        TaskInfo toInfo() {
            java.math.BigDecimal eff = null;
            if (effCount > 0) {
                eff = allHoursKnown && effWeight.signum() > 0
                        ? effWeightedSum.divide(effWeight, 1, java.math.RoundingMode.HALF_UP)
                        : effSum.divide(java.math.BigDecimal.valueOf(effCount), 1, java.math.RoundingMode.HALF_UP);
            }
            return new TaskInfo(String.join(", ", names),
                    hours == null || !allHoursKnown ? "-" : hours.stripTrailingZeros().toPlainString(),
                    teamRating, rating, eff, TaskRatings.band(eff));
        }
    }

    private String nonEmpty(String val) {
        return (val == null || val.isBlank()) ? "-" : val;
    }
}
