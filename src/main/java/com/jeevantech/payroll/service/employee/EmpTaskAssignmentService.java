package com.jeevantech.payroll.service.employee;

import com.jeevantech.payroll.dto.request.employee.TaskAssignmentRequest;
import com.jeevantech.payroll.dto.request.employee.TaskCompletionRequest;
import com.jeevantech.payroll.dto.response.employee.MachineAssignmentResponse;
import com.jeevantech.payroll.dto.response.employee.TaskAssignmentResponse;
import com.jeevantech.payroll.dto.response.employee.TaskEmployeeOptionResponse;
import com.jeevantech.payroll.entity.employee.EmpTaskAssignment;
import com.jeevantech.payroll.entity.employee.EmpTaskAssignmentMember;
import com.jeevantech.payroll.entity.master.MasterCommonLookup;
import com.jeevantech.payroll.entity.master.MasterMachine;
import com.jeevantech.payroll.entity.master.MasterShift;
import com.jeevantech.payroll.entity.master.MasterTask;
import com.jeevantech.payroll.exception.ResourceNotFoundException;
import com.jeevantech.payroll.exception.ValidationException;
import com.jeevantech.payroll.repository.employee.EmpMachineAssignmentRepository;
import com.jeevantech.payroll.repository.employee.EmpMasterRepository;
import com.jeevantech.payroll.repository.employee.EmpTaskAssignmentRepository;
import com.jeevantech.payroll.repository.master.MasterCommonLookupRepository;
import com.jeevantech.payroll.repository.master.MasterMachineRepository;
import com.jeevantech.payroll.repository.master.MasterShiftRepository;
import com.jeevantech.payroll.repository.master.MasterTaskRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Predicate;
import java.util.stream.Collectors;

/**
 * Task Management: teams doing cleaning / gardening / maintenance style tasks, as opposed to the
 * per-employee machine jobs of {@link EmpMachineAssignmentService}. An employee is either on a
 * machine or on a task team for a date, never both.
 */
@Service
@RequiredArgsConstructor
public class EmpTaskAssignmentService {

    private static final DateTimeFormatter HHMM = DateTimeFormatter.ofPattern("HH:mm");
    private static final Long NO_ID = -1L;
    public static final String STARTED = "STARTED";
    public static final String COMPLETED = "COMPLETED";

    private final EmpTaskAssignmentRepository repository;
    private final EmpMachineAssignmentRepository machineAssignmentRepository;
    private final EmpMachineAssignmentService machineAssignmentService;
    private final EmployeeScopeResolver employeeScopeResolver;
    private final EmpMasterRepository empMasterRepository;
    private final MasterTaskRepository taskRepository;
    private final MasterMachineRepository machineRepository;
    private final MasterShiftRepository shiftRepository;
    private final MasterCommonLookupRepository lookupRepository;

    // ── Who can still be put on a team ──────────────────────────────────────────────────────────

    /**
     * In-punch employees for the date with neither a machine job nor a task team. The machine
     * service already knows who arrived and applies the caller's visibility scope; it also drops
     * anyone in a task team.
     */
    @Transactional(readOnly = true)
    public List<TaskEmployeeOptionResponse> getAvailableEmployees(LocalDate date, Integer branchId, Integer divisionId,
                                                                  Integer departmentId, Integer designationId) {
        Set<String> machineBusy = machineAssignmentRepository.findActiveAssignmentsForDate(date).stream()
                .map(a -> a.getEmpNo() == null ? "" : a.getEmpNo().trim())
                .collect(Collectors.toSet());
        String divisionName = divisionId == null ? null
                : lookupRepository.findById(divisionId).map(MasterCommonLookup::getLookupValue).orElse(null);

        List<MachineAssignmentResponse> rows =
                machineAssignmentService.getUnassignedEmployees(date, branchId, departmentId, designationId, null);

        Map<Integer, BigDecimal> shiftHours = shiftHoursById(rows.stream()
                .map(MachineAssignmentResponse::getShiftId).filter(Objects::nonNull).collect(Collectors.toSet()));

        List<TaskEmployeeOptionResponse> result = new ArrayList<>();
        for (MachineAssignmentResponse r : rows) {
            if (machineBusy.contains(r.getEmpNo())) continue;
            if (divisionId != null && (divisionName == null || !divisionName.equalsIgnoreCase(r.getDivision()))) continue;
            result.add(TaskEmployeeOptionResponse.builder()
                    .empNo(r.getEmpNo())
                    .empName(r.getEmpName())
                    .division(r.getDivision())
                    .department(r.getDepartment())
                    .designationName(r.getDesignationName())
                    .shiftId(r.getShiftId())
                    .shiftName(r.getShiftName())
                    .punchInTime(r.getPunchInTime())
                    .shiftWorkingHours(r.getShiftId() == null ? null : shiftHours.get(r.getShiftId()))
                    .build());
        }
        return result;
    }

    // ── Reads ───────────────────────────────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public List<TaskAssignmentResponse> getAssignments(LocalDate date, Long divisionId, Long departmentId, String status) {
        Predicate<String> visible = visibleEmployees();
        List<EmpTaskAssignment> list = repository.findByAssignmentDateOrderByIdDesc(date).stream()
                .filter(a -> status == null || status.isBlank() || status.equalsIgnoreCase(a.getStatus()))
                .filter(a -> divisionId == null || divisionId.equals(a.getDivisionId()))
                .filter(a -> departmentId == null || departmentId.equals(a.getDepartmentId()))
                .filter(a -> a.getMembers().stream().anyMatch(m -> visible.test(m.getEmpNo())))
                .collect(Collectors.toList());
        return toResponses(list, visible);
    }

    @Transactional(readOnly = true)
    public TaskAssignmentResponse getAssignment(Long id) {
        EmpTaskAssignment a = find(id);
        Predicate<String> visible = visibleEmployees();
        if (a.getMembers().stream().noneMatch(m -> visible.test(m.getEmpNo()))) {
            throw new ResourceNotFoundException("EmpTaskAssignment", "id", id);
        }
        return toResponses(List.of(a), visible).get(0);
    }

    // ── Writes ──────────────────────────────────────────────────────────────────────────────────

    /** Starts a task team: tasks, machines, estimated hours, start time and members. */
    @Transactional
    public EmpTaskAssignment create(TaskAssignmentRequest request) {
        EmpTaskAssignment assignment = EmpTaskAssignment.builder().status(STARTED).build();
        apply(assignment, request, NO_ID);
        return repository.save(assignment);
    }

    /** Changes the start details of a team that has not been completed yet. */
    @Transactional
    public EmpTaskAssignment update(Long id, TaskAssignmentRequest request) {
        EmpTaskAssignment assignment = find(id);
        if (COMPLETED.equals(assignment.getStatus())) {
            throw new ValidationException("A completed task cannot be edited. Reopen it first.");
        }
        requireAllMembersInScope(assignment.getMembers().stream()
                .map(EmpTaskAssignmentMember::getEmpNo).collect(Collectors.toList()));
        apply(assignment, request, id);
        return repository.save(assignment);
    }

    /**
     * Completes a started team, or changes how a completed one was recorded: end time, team rating,
     * remarks and each member's rating. Worked hours follow from the start and end times.
     */
    @Transactional
    public EmpTaskAssignment complete(Long id, TaskCompletionRequest request) {
        EmpTaskAssignment assignment = find(id);
        requireAllMembersInScope(assignment.getMembers().stream()
                .map(EmpTaskAssignmentMember::getEmpNo).collect(Collectors.toList()));
        if (!request.getEndTime().isAfter(assignment.getStartTime())) {
            throw new ValidationException("End time must be after start time (" + assignment.getStartTime().format(HHMM) + ").");
        }

        Map<String, BigDecimal> ratings = new HashMap<>();
        if (request.getMemberRatings() != null) {
            Set<String> memberNos = assignment.getMembers().stream()
                    .map(EmpTaskAssignmentMember::getEmpNo).collect(Collectors.toSet());
            for (TaskCompletionRequest.MemberRating mr : request.getMemberRatings()) {
                String empNo = mr.getEmpNo().trim();
                if (!memberNos.contains(empNo)) {
                    throw new ValidationException("Employee " + empNo + " is not in this task team.");
                }
                ratings.put(empNo, mr.getRating());
            }
        }

        assignment.setEndTime(request.getEndTime());
        assignment.setWorkedHours(hoursBetween(assignment.getStartTime(), request.getEndTime()));
        assignment.setTeamRating(request.getTeamRating());
        assignment.setRemarks(request.getRemarks() == null || request.getRemarks().isBlank() ? null : request.getRemarks().trim());
        assignment.getMembers().forEach(m -> m.setRating(ratings.get(m.getEmpNo())));
        assignment.setStatus(COMPLETED);
        return repository.save(assignment);
    }

    /** A started team is removed; a completed one goes back to started (completion details cleared). */
    @Transactional
    public void delete(Long id) {
        EmpTaskAssignment assignment = find(id);
        requireAllMembersInScope(assignment.getMembers().stream()
                .map(EmpTaskAssignmentMember::getEmpNo).collect(Collectors.toList()));
        if (COMPLETED.equals(assignment.getStatus())) {
            assignment.setEndTime(null);
            assignment.setWorkedHours(null);
            assignment.setTeamRating(null);
            assignment.setRemarks(null);
            assignment.getMembers().forEach(m -> m.setRating(null));
            assignment.setStatus(STARTED);
            repository.save(assignment);
        } else {
            repository.delete(assignment);
        }
    }

    // ── Validation and mapping ──────────────────────────────────────────────────────────────────

    private void apply(EmpTaskAssignment assignment, TaskAssignmentRequest request, Long selfId) {
        LocalDate date = request.getDate();

        // Tasks: all must exist and be active (a task already on this team may since have been retired).
        Set<Integer> taskIds = new LinkedHashSet<>(request.getTaskIds());
        Map<Integer, MasterTask> tasks = taskRepository.findAllById(taskIds).stream()
                .collect(Collectors.toMap(MasterTask::getTaskId, t -> t));
        for (Integer taskId : taskIds) {
            MasterTask task = tasks.get(taskId);
            if (task == null) throw new ValidationException("Task " + taskId + " does not exist.");
            boolean alreadyOnTeam = assignment.getTaskIds() != null && assignment.getTaskIds().contains(taskId);
            if (!alreadyOnTeam && !Integer.valueOf(1).equals(task.getIsActive())) {
                throw new ValidationException("Task '" + task.getTaskName() + "' is inactive.");
            }
        }

        // Machines (optional).
        Set<Integer> machineIds = request.getMachineIds() == null ? new LinkedHashSet<>()
                : new LinkedHashSet<>(request.getMachineIds());
        if (!machineIds.isEmpty()) {
            Set<Integer> found = machineRepository.findAllById(machineIds).stream()
                    .map(MasterMachine::getMachineId).collect(Collectors.toSet());
            for (Integer machineId : machineIds) {
                if (!found.contains(machineId)) throw new ValidationException("Machine " + machineId + " does not exist.");
            }
        }

        // Members: distinct, in the caller's scope, free of machine work and other teams that day.
        List<TaskAssignmentRequest.Member> members = request.getMembers();
        Set<String> empNos = new LinkedHashSet<>();
        for (TaskAssignmentRequest.Member m : members) {
            String empNo = m.getEmpNo().trim();
            if (!empNos.add(empNo)) throw new ValidationException("Employee " + empNo + " is selected twice.");
        }
        validateTeamSize(tasks.values(), empNos.size());
        for (String empNo : empNos) {
            if (!empMasterRepository.existsByEmpNo(empNo)) throw new ValidationException("Employee " + empNo + " does not exist.");
        }
        requireAllMembersInScope(empNos);

        Set<String> onMachines = machineAssignmentRepository.findActiveAssignmentsForDate(date).stream()
                .map(a -> a.getEmpNo() == null ? "" : a.getEmpNo().trim()).collect(Collectors.toSet());
        for (String empNo : empNos) {
            if (onMachines.contains(empNo)) {
                throw new ValidationException("Employee " + empNo + " already has a machine assignment on " + date + ".");
            }
        }
        List<String> inOtherTeams = repository.findAssignedEmpNos(date, selfId, empNos);
        if (!inOtherTeams.isEmpty()) {
            throw new ValidationException("Employee " + inOtherTeams.get(0) + " is already in a task team on " + date + ".");
        }

        assignment.setAssignmentDate(date);
        assignment.setDivisionId(request.getDivisionId());
        assignment.setDepartmentId(request.getDepartmentId());
        assignment.setEstimatedHours(request.getEstimatedHours());
        assignment.setStartTime(request.getStartTime());

        assignment.getTaskIds().clear();
        assignment.getTaskIds().addAll(taskIds);
        assignment.getMachineIds().clear();
        assignment.getMachineIds().addAll(machineIds);
        assignment.getMembers().clear();
        for (TaskAssignmentRequest.Member m : members) {
            assignment.getMembers().add(new EmpTaskAssignmentMember(m.getEmpNo().trim(), null, m.getShiftWorkingHours()));
        }
    }

    /** The team must satisfy every selected task: at least the largest minimum, at most the smallest maximum. */
    private void validateTeamSize(Collection<MasterTask> tasks, int size) {
        int low = tasks.stream().mapToInt(MasterTask::getMinPersons).max().orElse(1);
        int high = tasks.stream().mapToInt(MasterTask::getMaxPersons).min().orElse(Integer.MAX_VALUE);
        if (low > high) {
            throw new ValidationException("The selected tasks need incompatible team sizes (at least " + low
                    + " for one, at most " + high + " for another). Assign them separately.");
        }
        if (size < low || size > high) {
            throw new ValidationException("The selected tasks need between " + low + " and " + high
                    + " persons; " + size + " selected.");
        }
    }

    private static BigDecimal hoursBetween(LocalTime start, LocalTime end) {
        return BigDecimal.valueOf(Duration.between(start, end).toMinutes())
                .divide(BigDecimal.valueOf(60), 2, RoundingMode.HALF_UP);
    }

    private EmpTaskAssignment find(Long id) {
        return repository.findById(id).orElseThrow(() -> new ResourceNotFoundException("EmpTaskAssignment", "id", id));
    }

    // ── Scope ───────────────────────────────────────────────────────────────────────────────────

    private Predicate<String> visibleEmployees() {
        if (employeeScopeResolver.resolve().level() == EmployeeScopeResolver.Scope.ALL) return e -> true;
        Map<String, Boolean> cache = new HashMap<>();
        return e -> cache.computeIfAbsent(e, employeeScopeResolver::canView);
    }

    private void requireAllMembersInScope(Collection<String> empNos) {
        Predicate<String> visible = visibleEmployees();
        for (String empNo : empNos) {
            if (!visible.test(empNo)) throw new ValidationException("Employee " + empNo + " is outside your access.");
        }
    }

    // ── Response building ───────────────────────────────────────────────────────────────────────

    private List<TaskAssignmentResponse> toResponses(List<EmpTaskAssignment> list, Predicate<String> visible) {
        if (list.isEmpty()) return Collections.emptyList();

        Set<String> empNos = new HashSet<>();
        Set<Integer> taskIds = new HashSet<>();
        Set<Integer> machineIds = new HashSet<>();
        Set<Integer> lookupIds = new HashSet<>();
        for (EmpTaskAssignment a : list) {
            a.getMembers().forEach(m -> empNos.add(m.getEmpNo()));
            taskIds.addAll(a.getTaskIds());
            machineIds.addAll(a.getMachineIds());
            if (a.getDivisionId() != null) lookupIds.add(a.getDivisionId().intValue());
            if (a.getDepartmentId() != null) lookupIds.add(a.getDepartmentId().intValue());
        }
        Map<String, String> names = new HashMap<>();
        if (!empNos.isEmpty()) {
            for (Object[] row : empMasterRepository.findEmpNamesByEmpNoIn(empNos)) {
                names.put((String) row[0], (String) row[1]);
            }
        }
        Map<Integer, String> taskNames = taskRepository.findAllById(taskIds).stream()
                .collect(Collectors.toMap(MasterTask::getTaskId, MasterTask::getTaskName));
        Map<Integer, String> machineNames = machineRepository.findAllById(machineIds).stream()
                .collect(Collectors.toMap(MasterMachine::getMachineId, MasterMachine::getMachineName));
        Map<Integer, String> lookups = lookupRepository.findAllById(lookupIds).stream()
                .collect(Collectors.toMap(MasterCommonLookup::getLookupId, MasterCommonLookup::getLookupValue));

        List<TaskAssignmentResponse> out = new ArrayList<>(list.size());
        for (EmpTaskAssignment a : list) {
            List<Integer> tIds = new ArrayList<>(a.getTaskIds());
            List<Integer> mIds = new ArrayList<>(a.getMachineIds());
            out.add(TaskAssignmentResponse.builder()
                    .id(a.getId())
                    .status(a.getStatus())
                    .date(a.getAssignmentDate().toString())
                    .divisionId(a.getDivisionId())
                    .divisionName(a.getDivisionId() == null ? null : lookups.get(a.getDivisionId().intValue()))
                    .departmentId(a.getDepartmentId())
                    .departmentName(a.getDepartmentId() == null ? null : lookups.get(a.getDepartmentId().intValue()))
                    .taskIds(tIds)
                    .taskNames(tIds.stream().map(taskNames::get).filter(Objects::nonNull).collect(Collectors.joining(", ")))
                    .machineIds(mIds)
                    .machineNames(mIds.stream().map(machineNames::get).filter(Objects::nonNull).collect(Collectors.joining(", ")))
                    .estimatedHours(a.getEstimatedHours())
                    .startTime(a.getStartTime().format(HHMM))
                    .endTime(a.getEndTime() == null ? null : a.getEndTime().format(HHMM))
                    .workedHours(a.getWorkedHours())
                    .noOfPersons(a.getMembers().size())
                    .teamRating(a.getTeamRating())
                    .remarks(a.getRemarks())
                    .members(a.getMembers().stream()
                            .filter(m -> visible.test(m.getEmpNo()))
                            .map(m -> TaskAssignmentResponse.Member.builder()
                                    .empNo(m.getEmpNo())
                                    .empName(names.get(m.getEmpNo()))
                                    .rating(m.getRating())
                                    .shiftWorkingHours(m.getShiftWorkingHours())
                                    .build())
                            .collect(Collectors.toList()))
                    .build());
        }
        return out;
    }

    /** Scheduled working hours per shift: the configured duration, else end minus start less breaks. */
    private Map<Integer, BigDecimal> shiftHoursById(Set<Integer> shiftIds) {
        Map<Integer, BigDecimal> hours = new HashMap<>();
        if (shiftIds.isEmpty()) return hours;
        for (MasterShift s : shiftRepository.findAllById(shiftIds)) {
            long mins;
            if (s.getWorkDurationMins() != null) {
                mins = s.getWorkDurationMins();
            } else {
                mins = Duration.between(s.getStartTime(), s.getEndTime()).toMinutes();
                if (mins <= 0) mins += 24 * 60;
                if (s.getBreakDurationMins() != null) mins -= s.getBreakDurationMins();
            }
            hours.put(s.getShiftId(), BigDecimal.valueOf(mins).divide(BigDecimal.valueOf(60), 2, RoundingMode.HALF_UP));
        }
        return hours;
    }
}
