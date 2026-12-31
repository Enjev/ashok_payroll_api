package com.jeevantech.payroll.service.employee;

import com.jeevantech.payroll.dto.request.employee.MachineAssignmentRequest;
import com.jeevantech.payroll.dto.response.employee.MachineAssignmentResponse;
import com.jeevantech.payroll.entity.employee.EmpMachineAssignment;
import com.jeevantech.payroll.entity.employee.EmpJobDetail;
import com.jeevantech.payroll.exception.ResourceNotFoundException;
import com.jeevantech.payroll.repository.employee.EmpMachineAssignmentRepository;
import com.jeevantech.payroll.repository.employee.EmpJobDetailRepository;
import com.jeevantech.payroll.repository.master.MasterWorkCapacityRepository;
import com.jeevantech.payroll.repository.master.MasterJobDetailRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.LinkedHashMap;
import java.util.Set;
import java.util.stream.Collectors;
import com.jeevantech.payroll.repository.master.MasterMachineRepository;
import com.jeevantech.payroll.repository.master.MasterWorkGradeRepository;
import com.jeevantech.payroll.repository.employee.EmpWorkGradeAssignmentRepository;
import com.jeevantech.payroll.entity.employee.EmpWorkGradeAssignment;
import com.jeevantech.payroll.entity.master.MasterWorkGrade;
import java.util.Objects;

@Service
@RequiredArgsConstructor
public class EmpMachineAssignmentService {

    private final EmpMachineAssignmentRepository repository;
    // Task teams: a person on a task team that day is not available for machine work.
    private final com.jeevantech.payroll.repository.employee.EmpTaskAssignmentRepository taskAssignmentRepository;
    private final EmpJobDetailRepository empJobDetailRepository;
    private final EmployeeScopeResolver employeeScopeResolver;
    private final MasterWorkCapacityRepository workCapacityRepository;
    private final MasterJobDetailRepository jobDetailRepository;
    private final MasterMachineRepository machineRepository;
    private final MasterWorkGradeRepository masterWorkGradeRepository;
    private final EmpWorkGradeAssignmentRepository empWorkGradeAssignmentRepository;
    private final WorkExtraService workExtraService;
    // The shift of someone who has punched in but has no attendance day yet.
    private final com.jeevantech.payroll.repository.tams.EmpShiftRosterRepository shiftRosterRepository;
    // Reader types (IN / OUT / two-way), so a punch-out reader's tap is never taken for an arrival.
    private final com.jeevantech.payroll.service.attendance.PunchDirectionResolver punchDirectionResolver;

    // ── Employee visibility scoping ────────────────────────────────────────────────────────────
    //
    //  Work Management lists people, so it follows the same visibility rules as the Employee
    //  listing page: the caller's EMPLOYEE:VIEW_* scope (branch / division / department / own)
    //  trims the employee numbers before any row is built. Callers with no employee-directory
    //  view grant resolve to ALL and keep the legacy unrestricted behaviour.

    private Set<String> empNosInScope(Collection<String> empNos, EmployeeScopeResolver.EmployeeScope scope) {
        if (empNos == null || empNos.isEmpty()) return Set.of();
        Set<String> wanted = new HashSet<>();
        empNos.forEach(e -> { if (e != null) wanted.add(e.trim()); });
        switch (scope.level()) {
            case ALL:
                return wanted;
            case OWN:
                return scope.ownEmpNo() != null && wanted.contains(scope.ownEmpNo().trim())
                        ? Set.of(scope.ownEmpNo().trim()) : Set.of();
            default:
                break;
        }
        Set<String> inScope = new HashSet<>();
        for (EmpJobDetail jd : empJobDetailRepository.findWithOrgUnitsByEmpNos(wanted)) {
            boolean matches = switch (scope.level()) {
                case BRANCH -> jd.getBranch() != null && scope.branchId().equals(jd.getBranch().getBranchId());
                case DIVISION -> jd.getDivision() != null && scope.divisionId().equals(jd.getDivision().getLookupId());
                case DEPARTMENT -> jd.getDepartment() != null && scope.departmentId().equals(jd.getDepartment().getLookupId());
                default -> false;
            };
            if (matches && jd.getEmployee() != null) inScope.add(jd.getEmployee().getEmpNo().trim());
        }
        return inScope;
    }

    private List<EmpMachineAssignment> assignmentsInScope(List<EmpMachineAssignment> assignments,
                                                          EmployeeScopeResolver.EmployeeScope scope) {
        if (scope.level() == EmployeeScopeResolver.Scope.ALL) return assignments;
        Set<String> allowed = empNosInScope(assignments.stream()
                .map(EmpMachineAssignment::getEmpNo).collect(Collectors.toList()), scope);
        return assignments.stream()
                .filter(a -> a.getEmpNo() != null && allowed.contains(a.getEmpNo().trim()))
                .collect(Collectors.toList());
    }

    private static MachineAssignmentResponse.GradeOption gradeOption(MasterWorkGrade grade,
                                                                     Map<Integer, MasterWorkGrade> details) {
        MasterWorkGrade g = details.getOrDefault(grade.getWorkGradeId(), grade);
        List<com.jeevantech.payroll.entity.master.MasterWorkCapacity> capacities = g.getWorkCapacities() == null
                ? List.of()
                : g.getWorkCapacities().stream()
                        .sorted(Comparator.comparing(c -> c.getCapacityName() == null ? "" : c.getCapacityName()))
                        .collect(Collectors.toList());
        List<com.jeevantech.payroll.entity.master.MasterJobDetail> jobs = g.getJobDetails() == null
                ? List.of()
                : g.getJobDetails().stream()
                        .sorted(Comparator.comparing(j -> j.getJobDetailName() == null ? "" : j.getJobDetailName()))
                        .collect(Collectors.toList());
        return MachineAssignmentResponse.GradeOption.builder()
                .id(g.getWorkGradeId())
                .grade(g.getGrade())
                .divisionId(g.getDivisionId())
                .divisionName(g.getDivision() != null ? g.getDivision().getLookupValue() : null)
                .departmentId(g.getDepartmentId())
                .departmentName(g.getDepartment() != null ? g.getDepartment().getLookupValue() : null)
                .workCapacityIds(capacities.stream().map(c -> c.getCapacityId()).collect(Collectors.toList()))
                .workCapacityNames(capacities.stream().map(c -> c.getCapacityName()).collect(Collectors.toList()))
                .jobDetailIds(jobs.stream().map(j -> j.getJobDetailId()).collect(Collectors.toList()))
                .jobDetailNames(jobs.stream().map(j -> j.getJobDetailName()).collect(Collectors.toList()))
                .build();
    }

    private void populateAvailableGrades(List<MachineAssignmentResponse> responses) {
        if (responses.isEmpty()) return;
        List<String> empNos = responses.stream().map(MachineAssignmentResponse::getEmpNo).distinct().collect(Collectors.toList());
        List<EmpWorkGradeAssignment> grades = empWorkGradeAssignmentRepository.findAllByEmployee_EmpNoInAndStatus(empNos, "ACTIVE");
        Map<String, List<MachineAssignmentResponse.GradeOption>> gradesMap = new HashMap<>();

        // One query for the division / department / capacities / job details of every grade involved,
        // instead of a lazy load per grade.
        Set<Integer> gradeIds = new HashSet<>();
        for (EmpWorkGradeAssignment ga : grades) {
            if (ga.getWorkGrade() != null) gradeIds.add(ga.getWorkGrade().getWorkGradeId());
            if (ga.getAdditionalWorkGrades() != null) {
                ga.getAdditionalWorkGrades().forEach(ag -> { if (ag != null) gradeIds.add(ag.getWorkGradeId()); });
            }
        }
        Map<Integer, MasterWorkGrade> gradeDetails = gradeIds.isEmpty() ? Map.of()
                : masterWorkGradeRepository.findAllByIdWithDetails(gradeIds).stream()
                        .collect(Collectors.toMap(MasterWorkGrade::getWorkGradeId, g -> g, (a, b) -> a));

        for (EmpWorkGradeAssignment ga : grades) {
            List<MachineAssignmentResponse.GradeOption> options = new ArrayList<>();
            if (ga.getWorkGrade() != null) {
                options.add(gradeOption(ga.getWorkGrade(), gradeDetails));
            }
            if (ga.getAdditionalWorkGrades() != null) {
                ga.getAdditionalWorkGrades().forEach(ag -> {
                    if (ag != null) options.add(gradeOption(ag, gradeDetails));
                });
            }
            gradesMap.put(ga.getEmployee().getEmpNo(), options);
        }

        for (MachineAssignmentResponse r : responses) {
            r.setAvailableGrades(gradesMap.getOrDefault(r.getEmpNo(), Collections.emptyList()));
        }
    }


    // ── Who arrived for work on a date ──────────────────────────────────────────────────────────
    //
    //  The page lists people by when they actually tapped in, not by the attendance date their tap
    //  was filed under — the morning crew's arrivals are sometimes filed a day early, which hid them
    //  from the Machine Assign tab. WorkDayArrivals holds the rule and says why.

    private static final DateTimeFormatter PUNCH_IN_FORMAT = DateTimeFormatter.ofPattern("HH:mm:ss");

    private Map<String, WorkDayArrivals.Arrival> arrivalsOn(LocalDate date) {
        return WorkDayArrivals.arrivedOn(date, toCandidates(
                repository.findArrivalCandidates(date.minusDays(1), date.plusDays(1))));
    }

    /**
     * The page's detail rows for these employees, with the shift and punch-in columns (7, 8, 9)
     * taken from each one's actual arrival, latest arrival first as the page has always shown them.
     */
    private List<Object[]> detailRows(Collection<String> empNos, LocalDate date,
                                      Map<String, WorkDayArrivals.Arrival> arrivals) {
        if (empNos == null || empNos.isEmpty()) return Collections.emptyList();

        List<Object[]> rows = new ArrayList<>(repository.findAssignmentDetailsForEmployees(empNos, date));
        for (Object[] row : rows) {
            WorkDayArrivals.Arrival arrival = row[0] != null ? arrivals.get(((String) row[0]).trim()) : null;
            if (arrival == null) continue;
            row[7] = arrival.shiftName();
            row[8] = arrival.shiftId();
            if (arrival.shiftId() == null) {
                shiftRosterRepository.findCurrentRosterByEmployee((String) row[0], date)
                        .map(r -> r.getShift())
                        .ifPresent(shift -> {
                            row[7] = shift.getShiftName();
                            row[8] = shift.getShiftId();
                        });
            }
            row[9] = arrival.at().toLocalTime().format(PUNCH_IN_FORMAT);
        }
        rows.sort(Comparator.comparing(
                (Object[] row) -> row[0] != null && arrivals.containsKey(((String) row[0]).trim())
                        ? arrivals.get(((String) row[0]).trim()).at() : null,
                Comparator.nullsLast(Comparator.reverseOrder())));
        return rows;
    }

    /** One candidate per attendance day, gathering the day's linked taps and their readers. */
    private List<WorkDayArrivals.Candidate> toCandidates(List<Object[]> rows) {
        Map<Object, Object[]> dayOf = new LinkedHashMap<>();
        Map<Object, List<LocalDateTime>> tapsOf = new HashMap<>();
        Map<Object, Set<LocalDateTime>> inTapsOf = new HashMap<>();
        Map<Object, Set<LocalDateTime>> outTapsOf = new HashMap<>();
        for (Object[] r : rows) {
            if (r[0] == null) continue;
            Object day = r[7] != null ? r[7] : r[0] + "|" + r[1];
            dayOf.putIfAbsent(day, r);
            tapsOf.computeIfAbsent(day, k -> new ArrayList<>());
            LocalDateTime tap = toLocalDateTime(r[6]);
            if (tap == null) continue;
            tapsOf.get(day).add(tap);
            String readerType = r.length > 9 && r[9] != null && punchDirectionResolver != null
                    ? punchDirectionResolver.deviceTypeFor((String) r[9]) : null;
            if ("IN".equalsIgnoreCase(readerType)) inTapsOf.computeIfAbsent(day, k -> new java.util.HashSet<>()).add(tap);
            if ("OUT".equalsIgnoreCase(readerType)) outTapsOf.computeIfAbsent(day, k -> new java.util.HashSet<>()).add(tap);
        }

        List<WorkDayArrivals.Candidate> candidates = new ArrayList<>(dayOf.size());
        dayOf.forEach((day, r) -> candidates.add(new WorkDayArrivals.Candidate(
                ((String) r[0]).trim(),
                toLocalDate(r[1]),
                toLocalTime(r[2]),
                r[3] != null ? ((Number) r[3]).intValue() : null,
                (String) r[4],
                toLocalTime(r[5]),
                tapsOf.get(day),
                r.length > 8 ? toLocalTime(r[8]) : null,
                inTapsOf.getOrDefault(day, Set.of()),
                outTapsOf.getOrDefault(day, Set.of()))));
        return candidates;
    }

    // Native queries may hand back java.sql or java.time values depending on the driver and
    // Hibernate version; accept either.

    private static LocalDate toLocalDate(Object v) {
        if (v == null) return null;
        if (v instanceof LocalDate d) return d;
        if (v instanceof java.sql.Date d) return d.toLocalDate();
        return LocalDate.parse(v.toString());
    }

    private static LocalTime toLocalTime(Object v) {
        if (v == null) return null;
        if (v instanceof LocalTime t) return t;
        if (v instanceof java.sql.Time t) return t.toLocalTime();
        return LocalTime.parse(v.toString());
    }

    private static LocalDateTime toLocalDateTime(Object v) {
        if (v == null) return null;
        if (v instanceof LocalDateTime t) return t;
        if (v instanceof java.sql.Timestamp t) return t.toLocalDateTime();
        if (v instanceof java.time.OffsetDateTime t) return t.toLocalDateTime();
        if (v instanceof java.time.Instant t) return LocalDateTime.ofInstant(t, java.time.ZoneId.systemDefault());
        return LocalDateTime.parse(v.toString().replace(' ', 'T'));
    }

    public List<MachineAssignmentResponse> getUnassignedEmployees(LocalDate date, Integer branchId, Integer departmentId, Integer designationId, Integer shiftId) {
        Map<String, WorkDayArrivals.Arrival> arrivals = arrivalsOn(date);
        Set<String> scopedEmpNos = empNosInScope(arrivals.keySet(), employeeScopeResolver.resolve());
        List<Object[]> results = detailRows(scopedEmpNos, date, arrivals);
        List<EmpMachineAssignment> assigned;
        if (shiftId != null) {
            assigned = repository.findActiveAssignmentsForDateAndShift(date, shiftId);
        } else {
            assigned = repository.findActiveAssignmentsForDate(date);
        }
        
        Set<String> assignedEmpNos = assigned.stream()
                .map(EmpMachineAssignment::getEmpNo)
                .collect(Collectors.toSet());
        taskAssignmentRepository.findAllAssignedEmpNos(date).forEach(e -> assignedEmpNos.add(e.trim()));

        Map<String, MachineAssignmentResponse> map = new LinkedHashMap<>();
        
        for (Object[] row : results) {
            String empNo = row[0] != null ? ((String) row[0]).trim() : "";
            if (!assignedEmpNos.contains(empNo)) {
                Integer rowBranchId = row.length > 11 && row[11] != null ? ((Number) row[11]).intValue() : null;
                String rowBranchName = row.length > 12 && row[12] != null ? (String) row[12] : null;
                Integer rowDesignationId = row.length > 13 && row[13] != null ? ((Number) row[13]).intValue() : null;
                String rowDesignationName = row.length > 14 && row[14] != null ? (String) row[14] : null;
                Integer rowDepartmentId = row.length > 15 && row[15] != null ? ((Number) row[15]).intValue() : null;
                Integer rowShiftId = row.length > 8 && row[8] != null ? ((Number) row[8]).intValue() : null;

                // Apply filtering
                if (branchId != null && !branchId.equals(rowBranchId)) continue;
                if (departmentId != null && !departmentId.equals(rowDepartmentId)) continue;
                if (designationId != null && !designationId.equals(rowDesignationId)) continue;
                if (shiftId != null && !shiftId.equals(rowShiftId)) continue;

                MachineAssignmentResponse response = map.get(empNo);
                if (response == null) {
                    response = MachineAssignmentResponse.builder()
                            .empNo(empNo)
                            .empName((String) row[1])
                            .department((String) row[2])
                            .division((String) row[3])
                            .grade((String) row[4])
                            .displayWorkCapacity((String) row[5])
                            .displayJobDesc((String) row[6])
                            .shiftName((String) row[7])
                            .shiftId(row[8] != null ? ((Number) row[8]).intValue() : null)
                            .punchInTime(row[9] != null ? row[9].toString() : null)
                            .displayEfficiency(row.length > 10 && row[10] != null ? row[10].toString() : null)
                            .branchId(rowBranchId)
                            .branchName(rowBranchName)
                            .designationId(rowDesignationId)
                            .designationName(rowDesignationName)
                            .departmentId(rowDepartmentId)
                            .workCapacityIds(new ArrayList<>())
                            .jobDetailIds(new ArrayList<>())
                            .skill(row.length > 18 && row[18] != null ? (String) row[18] : null)
                            .build();
                    map.put(empNo, response);
                }

                if (row.length > 16 && row[16] != null) {
                    Integer wcId = ((Number) row[16]).intValue();
                    if (!response.getWorkCapacityIds().contains(wcId)) {
                        response.getWorkCapacityIds().add(wcId);
                    }
                }
                if (row.length > 17 && row[17] != null) {
                    Integer jdId = ((Number) row[17]).intValue();
                    if (!response.getJobDetailIds().contains(jdId)) {
                        response.getJobDetailIds().add(jdId);
                    }
                }
            }
        }
        List<MachineAssignmentResponse> finalResponses = new ArrayList<>(map.values());
        populateAvailableGrades(finalResponses);
        return finalResponses;
    }

    @Transactional(readOnly = true)
    public MachineAssignmentResponse getUnassignedEmployeeByEmpNo(String empNo, LocalDate date) {
        if (!employeeScopeResolver.canView(empNo)) {
            return null;
        }
        Map<String, WorkDayArrivals.Arrival> arrivals = WorkDayArrivals.arrivedOn(date, toCandidates(
                repository.findArrivalCandidatesForEmployee(empNo, date.minusDays(1), date.plusDays(1))));
        List<Object[]> results = detailRows(List.of(empNo), date, arrivals);
        if (results == null || results.isEmpty()) {
            return null;
        }
        
        MachineAssignmentResponse response = null;
        for (Object[] row : results) {
            if (response == null) {
                response = MachineAssignmentResponse.builder()
                        .empNo(empNo)
                        .empName((String) row[1])
                        .department((String) row[2])
                        .division((String) row[3])
                        .grade((String) row[4])
                        .displayWorkCapacity((String) row[5])
                        .displayJobDesc((String) row[6])
                        .shiftName((String) row[7])
                        .shiftId(row[8] != null ? ((Number) row[8]).intValue() : null)
                        .punchInTime(row[9] != null ? row[9].toString() : null)
                        .displayEfficiency(row.length > 10 && row[10] != null ? row[10].toString() : null)
                        .branchId(row.length > 11 && row[11] != null ? ((Number) row[11]).intValue() : null)
                        .branchName(row.length > 12 && row[12] != null ? (String) row[12] : null)
                        .designationId(row.length > 13 && row[13] != null ? ((Number) row[13]).intValue() : null)
                        .designationName(row.length > 14 && row[14] != null ? (String) row[14] : null)
                        .departmentId(row.length > 15 && row[15] != null ? ((Number) row[15]).intValue() : null)
                        .workCapacityIds(new ArrayList<>())
                        .jobDetailIds(new ArrayList<>())
                        .skill(row.length > 18 && row[18] != null ? (String) row[18] : null)
                        .build();
            }

            if (row.length > 16 && row[16] != null) {
                Integer wcId = ((Number) row[16]).intValue();
                if (!response.getWorkCapacityIds().contains(wcId)) {
                    response.getWorkCapacityIds().add(wcId);
                }
            }
            if (row.length > 17 && row[17] != null) {
                Integer jdId = ((Number) row[17]).intValue();
                if (!response.getJobDetailIds().contains(jdId)) {
                    response.getJobDetailIds().add(jdId);
                }
            }
        }

        if (response != null) {
            populateAvailableGrades(Collections.singletonList(response));
        }
        return response;
    }

    public List<MachineAssignmentResponse> getPendingPerformanceAssignments(LocalDate date, Integer branchId, Integer departmentId, Integer designationId, Integer shiftId) {
        LocalDate queryDate = date != null ? date : LocalDate.now();
        List<EmpMachineAssignment> assignments = assignmentsInScope(
                repository.findPendingPerformanceAssignmentsForDate(queryDate), employeeScopeResolver.resolve());
        List<MachineAssignmentResponse> responses = mapAssignmentsWithDetails(assignments, queryDate);
        populateAvailableGrades(responses);
        return filterAssignments(responses, branchId, departmentId, designationId, shiftId);
    }

    @Transactional(readOnly = true)
    public List<MachineAssignmentResponse> getCompletedAssignments(LocalDate date, Integer branchId, Integer departmentId, Integer designationId, Integer shiftId) {
        LocalDate queryDate = date != null ? date : LocalDate.now();
        List<EmpMachineAssignment> assignments = assignmentsInScope(
                repository.findCompletedAssignmentsForDate(queryDate), employeeScopeResolver.resolve());
        List<MachineAssignmentResponse> responses = mapAssignmentsWithDetails(assignments, queryDate);
        populateAvailableGrades(responses);
        return filterAssignments(responses, branchId, departmentId, designationId, shiftId);
    }

    @Transactional(readOnly = true)
    public List<MachineAssignmentResponse> getCompletedAssignmentsByRange(LocalDate startDate, LocalDate endDate, Integer branchId, Integer departmentId, Integer designationId, Integer shiftId) {
        List<EmpMachineAssignment> assignments = assignmentsInScope(
                repository.findCompletedAssignmentsBetween(startDate, endDate), employeeScopeResolver.resolve());
        List<MachineAssignmentResponse> responses = assignments.stream()
                .map(this::mapToResponse)
                .collect(Collectors.toList());
        populateAvailableGrades(responses);
        return filterAssignments(responses, branchId, departmentId, designationId, shiftId);
    }

    private List<MachineAssignmentResponse> filterAssignments(List<MachineAssignmentResponse> list, Integer branchId, Integer departmentId, Integer designationId, Integer shiftId) {
        return list.stream().filter(item -> {
            if (branchId != null && !branchId.equals(item.getBranchId())) return false;
            if (departmentId != null && !departmentId.equals(item.getDepartmentId())) return false;
            if (designationId != null && !designationId.equals(item.getDesignationId())) return false;
            if (shiftId != null && !shiftId.equals(item.getShiftId())) return false;
            return true;
        }).collect(Collectors.toList());
    }

    private List<MachineAssignmentResponse> mapAssignmentsWithDetails(List<EmpMachineAssignment> assignments, LocalDate date) {
        if (assignments.isEmpty()) return Collections.emptyList();

        // Only employees who actually arrived that day take the fast path, as before; the rest fall
        // back to the assignment's own shift further down.
        Map<String, WorkDayArrivals.Arrival> arrivals = arrivalsOn(date);
        Set<String> arrivedAndAssigned = assignments.stream()
                .map(EmpMachineAssignment::getEmpNo)
                .filter(Objects::nonNull)
                .map(String::trim)
                .filter(arrivals::containsKey)
                .collect(Collectors.toSet());
        List<Object[]> punchedInDetails = detailRows(arrivedAndAssigned, date, arrivals);
        Map<String, Object[]> detailsMap = punchedInDetails.stream()
                .filter(row -> row[0] != null)
                .collect(Collectors.toMap(row -> ((String) row[0]).trim(), row -> row, (existing, replacement) -> existing));

        // Bulk load Work Capacities
        List<Integer> wcIds = assignments.stream()
                .filter(a -> a.getWorkCapacityIds() != null && !a.getWorkCapacityIds().isEmpty())
                .map(a -> a.getWorkCapacityIds().get(0))
                .distinct()
                .collect(Collectors.toList());
        Map<Integer, String> wcMap = new HashMap<>();
        if (!wcIds.isEmpty()) {
            workCapacityRepository.findAllById(wcIds).forEach(wc -> wcMap.put(wc.getCapacityId(), wc.getCapacityName()));
        }

        // Bulk load Job Details
        List<Integer> jdIds = assignments.stream()
                .filter(a -> a.getJobDetailIds() != null && !a.getJobDetailIds().isEmpty())
                .map(a -> a.getJobDetailIds().get(0))
                .distinct()
                .collect(Collectors.toList());
        Map<Integer, String> jdMap = new HashMap<>();
        if (!jdIds.isEmpty()) {
            jobDetailRepository.findAllById(jdIds).forEach(jd -> jdMap.put(jd.getJobDetailId(), jd.getJobDetailName()));
        }

        // Bulk load Machines
        List<Integer> machineIds = assignments.stream()
                .filter(a -> a.getMachineIds() != null)
                .flatMap(a -> a.getMachineIds().stream())
                .distinct()
                .collect(Collectors.toList());
        Map<Integer, String> machineMap = new HashMap<>();
        if (!machineIds.isEmpty()) {
            machineRepository.findAllById(machineIds).forEach(m -> machineMap.put(m.getMachineId(), m.getMachineName()));
        }

        // Bulk load Work Grades
        List<Integer> workGradeIds = assignments.stream()
                .map(EmpMachineAssignment::getWorkGradeId)
                .filter(Objects::nonNull)
                .distinct()
                .collect(Collectors.toList());
        Map<Integer, com.jeevantech.payroll.entity.master.MasterWorkGrade> workGradeMap = new HashMap<>();
        if (!workGradeIds.isEmpty()) {
            masterWorkGradeRepository.findAllById(workGradeIds).forEach(wg -> workGradeMap.put(wg.getWorkGradeId(), wg));
        }

        return assignments.stream().map(assignment -> {
            MachineAssignmentResponse response;
            String empNo = assignment.getEmpNo() != null ? assignment.getEmpNo().trim() : "";
            Object[] details = detailsMap.get(empNo);
            
            if (details != null) {
                // Fast path: populate completely from native query, bypassing lazy-loaded relationships
                response = MachineAssignmentResponse.builder()
                        .id(assignment.getId().toString())
                        .empNo(assignment.getEmpNo())
                        .machineIds(assignment.getMachineIds())
                        .shiftId(assignment.getShiftId())
                        .workCapacityIds(assignment.getWorkCapacityIds())
                        .jobDetailIds(assignment.getJobDetailIds())
                        .efficiencyText(assignment.getEfficiencyText())
                        .workHours(assignment.getWorkHours())
                        .performance(assignment.getPerformance())
                        .remarks(assignment.getRemarks())
                        .build();

                response.setEmpName((String) details[1]);
                response.setDepartment((String) details[2]);
                response.setDivision((String) details[3]);
                response.setGrade((String) details[4]);
                response.setDisplayWorkCapacity((String) details[5]);
                response.setDisplayJobDesc((String) details[6]);
                
                if (details.length > 7 && details[7] != null) response.setShiftName((String) details[7]);
                if (details.length > 8 && details[8] != null && response.getShiftId() == null) {
                    response.setShiftId(((Number) details[8]).intValue());
                }
                if (details.length > 9 && details[9] != null) response.setPunchInTime(details[9].toString());
                if (details.length > 10 && details[10] != null) response.setDisplayEfficiency(details[10].toString());
                if (details.length > 11 && details[11] != null) response.setBranchId(((Number) details[11]).intValue());
                if (details.length > 12 && details[12] != null) response.setBranchName((String) details[12]);
                if (details.length > 13 && details[13] != null) response.setDesignationId(((Number) details[13]).intValue());
                if (details.length > 14 && details[14] != null) response.setDesignationName((String) details[14]);
                if (details.length > 15 && details[15] != null) response.setDepartmentId(((Number) details[15]).intValue());
                if (details.length > 16 && details[16] != null && response.getWorkCapacityIds() == null) {
                    response.setWorkCapacityIds(Collections.singletonList(((Number) details[16]).intValue()));
                }
                if (details.length > 17 && details[17] != null && response.getJobDetailIds() == null) {
                    response.setJobDetailIds(Collections.singletonList(((Number) details[17]).intValue()));
                }
                if (details.length > 18 && details[18] != null) {
                    response.setSkill((String) details[18]);
                }
            } else {
                // Slow path: fallback to lazy loading only if native query missed this employee
                response = mapToResponse(assignment);
            }
            
            // Apply bulk fetched names directly from memory map (O(1) lookup vs N+1 queries)
            if (assignment.getWorkCapacityIds() != null && !assignment.getWorkCapacityIds().isEmpty()) {
                String name = wcMap.get(assignment.getWorkCapacityIds().get(0));
                if (name != null) response.setDisplayWorkCapacity(name);
            }
            if (assignment.getJobDetailIds() != null && !assignment.getJobDetailIds().isEmpty()) {
                String name = jdMap.get(assignment.getJobDetailIds().get(0));
                if (name != null) response.setDisplayJobDesc(name);
            }
            if (assignment.getMachineIds() != null && !assignment.getMachineIds().isEmpty()) {
                String machineNames = assignment.getMachineIds().stream()
                        .map(machineMap::get)
                        .filter(Objects::nonNull)
                        .collect(Collectors.joining(", "));
                response.setMachineNo(machineNames);
            }
            if (assignment.getWorkGrade() != null) {
                response.setWorkGradeId(assignment.getWorkGradeId());
                response.setWorkGradeName(assignment.getWorkGrade().getGrade());
                response.setGrade(assignment.getWorkGrade().getGrade());
            } else if (assignment.getWorkGradeId() != null && workGradeMap.containsKey(assignment.getWorkGradeId())) {
                com.jeevantech.payroll.entity.master.MasterWorkGrade wg = workGradeMap.get(assignment.getWorkGradeId());
                response.setWorkGradeId(wg.getWorkGradeId());
                response.setWorkGradeName(wg.getGrade());
                response.setGrade(wg.getGrade());
            }
            return response;
        }).collect(Collectors.toList());
    }

    @Transactional
    public EmpMachineAssignment assignMachine(MachineAssignmentRequest request) {
        if (request.getEmpNo() == null || request.getEmpNo().isBlank()) {
            throw new com.jeevantech.payroll.exception.ValidationException("Employee number is required.");
        }
        // A missing date means "today"; it is never left null for the duplicate check below.
        LocalDate assignmentDate = request.getDate() != null ? request.getDate() : LocalDate.now();

        if (request.getEmpNo() != null && !taskAssignmentRepository
                .findAssignedEmpNos(assignmentDate, -1L, List.of(request.getEmpNo().trim())).isEmpty()) {
            throw new com.jeevantech.payroll.exception.ValidationException("Employee is already in a task team on this date.");
        }

        if (request.getMachineIds() != null && !request.getMachineIds().isEmpty()) {
            // Check if this employee already has an assignment for this date+shift (A37 fix)
            boolean hasDuplicate = repository.existsByEmpNoAndEffectiveFromAndShiftIdAndStatus(
                    request.getEmpNo(), assignmentDate, request.getShiftId(), "ACTIVE");
            if (hasDuplicate) {
                throw new com.jeevantech.payroll.exception.ValidationException("Employee already has a machine assignment for this date and shift.");
            }
            List<EmpMachineAssignment> existingAssignments;
            if (request.getShiftId() != null) {
                existingAssignments = repository.findActiveAssignmentsForDateAndShift(assignmentDate, request.getShiftId());
            } else {
                existingAssignments = repository.findActiveAssignmentsForDate(assignmentDate);
            }
            
            List<Integer> assignedMachineIds = existingAssignments.stream()
                    .filter(a -> a.getMachineIds() != null)
                    .flatMap(a -> a.getMachineIds().stream())
                    .collect(Collectors.toList());
            
            for (Integer requestedMachineId : request.getMachineIds()) {
                if (assignedMachineIds.contains(requestedMachineId)) {
                    String machineName = machineRepository.findById(requestedMachineId)
                              .map(com.jeevantech.payroll.entity.master.MasterMachine::getMachineName)
                              .orElse("ID " + requestedMachineId);
                      throw new com.jeevantech.payroll.exception.ValidationException("Machine '" + machineName + "' is already assigned in this shift.");
                }
            }
        }

        EmpMachineAssignment assignment = EmpMachineAssignment.builder()
                .empNo(request.getEmpNo())
                .machineIds(request.getMachineIds())
                .shiftId(request.getShiftId())
                .workCapacityIds(request.getWorkCapacityIds())
                .jobDetailIds(request.getJobDetailIds())
                .effectiveFrom(assignmentDate)
                .workGradeId(request.getWorkGradeId())
                .status("ACTIVE")
                .build();
        return repository.save(assignment);
    }
    
    @Transactional
    public void updatePerformance(Long id, MachineAssignmentRequest request) {
        EmpMachineAssignment assignment = repository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("EmpMachineAssignment", "id", id));
                
        requireValidWorkHours(request.getWorkHours());
        assignment.setEfficiencyText(request.getEfficiencyText());
        assignment.setWorkHours(request.getWorkHours());
        assignment.setPerformance(request.getPerformance());
        String remarks = request.getRemarks() != null ? request.getRemarks().trim() : null;
        if (remarks != null && remarks.length() > 500) {
            throw new com.jeevantech.payroll.exception.ValidationException("Remarks must be at most 500 characters.");
        }
        assignment.setRemarks(remarks == null || remarks.isEmpty() ? null : remarks);
        repository.saveAndFlush(assignment);
        workExtraService.sync(assignment.getEmpNo(), assignment.getEffectiveFrom());
    }

    /** Work hours are added up to find extra, so they must be a number of hours within one day. */
    private static void requireValidWorkHours(String workHours) {
        if (workHours == null || workHours.isBlank()) return;
        java.math.BigDecimal hours = WorkExtraService.parseHours(workHours);
        if (hours == null || hours.signum() <= 0 || hours.compareTo(java.math.BigDecimal.valueOf(24)) >= 0) {
            throw new com.jeevantech.payroll.exception.ValidationException(
                    "Work hours must be a number above 0 and below 24, for example 8.5.");
        }
    }

    @Transactional
    public void deleteAssignment(Long id) {
        EmpMachineAssignment assignment = repository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("EmpMachineAssignment", "id", id));
                
        if (assignment.getPerformance() != null && !assignment.getPerformance().trim().isEmpty()) {
            // If performance is logged (Tab 3), revert it to pending (Tab 2) by clearing the fields
            assignment.setPerformance(null);
            assignment.setEfficiencyText(null);
            assignment.setWorkHours(null);
            assignment.setRemarks(null);
            repository.saveAndFlush(assignment);
        } else {
            // If performance is NOT logged (Tab 2), hard delete the assignment completely (reverts to Tab 1)
            repository.deleteById(id);
            repository.flush();
        }
        workExtraService.sync(assignment.getEmpNo(), assignment.getEffectiveFrom());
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
                .machineNo("-") // Bulk loader will set this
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

    public List<com.jeevantech.payroll.dto.response.employee.AvailableMachineResponse> getAvailableMachines(LocalDate date, Integer shiftId) {
        List<com.jeevantech.payroll.entity.master.MasterMachine> allMachines = machineRepository.findByIsActive(1);
        Set<Integer> assignedMachineIds = java.util.Collections.emptySet();
        if (date != null && shiftId != null) {
            assignedMachineIds = repository.findActiveAssignmentsForDateAndShift(date, shiftId).stream()
                    .filter(a -> a.getMachineIds() != null)
                    .flatMap(a -> a.getMachineIds().stream())
                    .collect(Collectors.toSet());
        }
        final Set<Integer> taken = assignedMachineIds;
        return allMachines.stream()
                .filter(m -> !taken.contains(m.getMachineId()))
                .map(m -> com.jeevantech.payroll.dto.response.employee.AvailableMachineResponse.builder()
                        .machineId(m.getMachineId())
                        .machineName(m.getMachineName())
                        .divisionId(m.getDivisionId())
                        .departmentId(m.getDepartmentId())
                        .build())
                .collect(Collectors.toList());
    }
}
