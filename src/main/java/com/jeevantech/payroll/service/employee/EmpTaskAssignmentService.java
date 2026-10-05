package com.jeevantech.payroll.service.employee;

import com.jeevantech.payroll.dto.request.employee.TaskAssignmentRequest;
import com.jeevantech.payroll.dto.request.employee.TaskCompletionRequest;
import com.jeevantech.payroll.dto.request.employee.TaskMembersAddRequest;
import com.jeevantech.payroll.dto.request.employee.TaskMembersReleaseRequest;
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
import com.jeevantech.payroll.exception.TaskCloseConfirmationRequiredException;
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
 *
 * <p>A team is dynamic: people can be added while it runs, released, or moved to another task. Each
 * person's time is a stint ({@link EmpTaskAssignmentMember}) with its own join and leave time, so
 * task hours are tracked per person and apart from the shift hours. The task stays STARTED (in
 * progress) while anyone is active; releasing the last active member closes it, after the caller
 * confirms.</p>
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
     * In-punch employees for the date with neither a machine job nor an active task. The machine
     * service already knows who arrived and applies the caller's visibility scope; it also drops
     * anyone active in a task team, so people released from a task show up here again — unless
     * their shift hours are already used up by tasks.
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
        Map<String, BigDecimal> usedToday = finishedTaskHours(date,
                rows.stream().map(MachineAssignmentResponse::getEmpNo).filter(Objects::nonNull).collect(Collectors.toSet()));

        List<TaskEmployeeOptionResponse> result = new ArrayList<>();
        for (MachineAssignmentResponse r : rows) {
            if (machineBusy.contains(r.getEmpNo())) continue;
            if (divisionId != null && (divisionName == null || !divisionName.equalsIgnoreCase(r.getDivision()))) continue;
            BigDecimal shift = r.getShiftId() == null ? null : shiftHours.get(r.getShiftId());
            BigDecimal used = usedToday.getOrDefault(r.getEmpNo(), BigDecimal.ZERO);
            BigDecimal remaining = shift == null ? null : shift.subtract(used).max(BigDecimal.ZERO);
            if (remaining != null && remaining.signum() == 0 && used.signum() > 0) continue;
            result.add(TaskEmployeeOptionResponse.builder()
                    .empNo(r.getEmpNo())
                    .empName(r.getEmpName())
                    .division(r.getDivision())
                    .department(r.getDepartment())
                    .designationName(r.getDesignationName())
                    .shiftId(r.getShiftId())
                    .shiftName(r.getShiftName())
                    .punchInTime(r.getPunchInTime())
                    .shiftWorkingHours(shift)
                    .taskHoursToday(used)
                    .remainingShiftHours(remaining)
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
        apply(assignment, request, NO_ID, true);
        return repository.save(assignment);
    }

    /**
     * Changes the start details of a team that has not been completed yet. Once anyone has joined
     * late or left, the member list is managed with add / release instead and is left untouched here.
     */
    @Transactional
    public EmpTaskAssignment update(Long id, TaskAssignmentRequest request) {
        EmpTaskAssignment assignment = find(id);
        if (COMPLETED.equals(assignment.getStatus())) {
            throw new ValidationException("A completed task cannot be edited. Reopen it first.");
        }
        requireAllMembersInScope(assignment.getMembers().stream()
                .map(EmpTaskAssignmentMember::getEmpNo).collect(Collectors.toList()));
        boolean history = hasHistory(assignment);
        if (history && !request.getStartTime().equals(assignment.getStartTime())) {
            throw new ValidationException("The start time cannot change once people have joined or left (" + assignment.getStartTime().format(HHMM) + ").");
        }
        apply(assignment, request, id, !history);
        return repository.save(assignment);
    }

    /**
     * Adds people to a running task. They join at {@code joinTime} (now if omitted), once they are
     * free, in punch, and have shift hours left.
     */
    @Transactional
    public EmpTaskAssignment addMembers(Long id, TaskMembersAddRequest request) {
        EmpTaskAssignment assignment = find(id);
        requireStarted(assignment);
        LocalTime joinTime = request.getJoinTime();

        Set<String> empNos = new LinkedHashSet<>();
        for (TaskAssignmentRequest.Member m : request.getMembers()) {
            String empNo = m.getEmpNo().trim();
            if (!empNos.add(empNo)) throw new ValidationException("Employee " + empNo + " is selected twice.");
        }
        validateNewcomers(assignment.getAssignmentDate(), empNos, joinTime, assignment.getStartTime());

        Map<Integer, MasterTask> tasks = taskRepository.findAllById(assignment.getTaskIds()).stream()
                .collect(Collectors.toMap(MasterTask::getTaskId, t -> t));
        long active = assignment.getMembers().stream().filter(EmpTaskAssignmentMember::isActive).count();
        validateMaxTeamSize(tasks.values(), (int) active + empNos.size());

        for (TaskAssignmentRequest.Member m : request.getMembers()) {
            assignment.getMembers().add(EmpTaskAssignmentMember.builder()
                    .empNo(m.getEmpNo().trim())
                    .joinedAt(joinTime)
                    .shiftWorkingHours(m.getShiftWorkingHours())
                    .build());
        }
        return repository.save(assignment);
    }

    /**
     * Takes people off a running task and rates their stint. They may be moved straight onto another
     * running task or a new one. Releasing the last active member closes the task; that needs
     * {@code confirmClose}, otherwise nothing changes and a confirmation error is raised.
     *
     * @return the source task
     */
    @Transactional
    public EmpTaskAssignment releaseMembers(Long id, TaskMembersReleaseRequest request) {
        EmpTaskAssignment assignment = find(id);
        requireStarted(assignment);
        if (request.getTargetAssignmentId() != null && request.getNewTask() != null) {
            throw new ValidationException("Choose either an existing task or a new task to move people to, not both.");
        }
        LocalTime leave = request.getLeaveTime();

        LocalTime base = assignment.getStartTime();
        Map<String, BigDecimal> ratings = new HashMap<>();
        Map<String, EmpTaskAssignmentMember> leaving = new HashMap<>();
        for (TaskCompletionRequest.MemberRating mr : request.getMembers()) {
            String empNo = mr.getEmpNo().trim();
            EmpTaskAssignmentMember stint = activeStint(assignment, empNo);
            if (stint == null) throw new ValidationException("Employee " + empNo + " is not active on this task.");
            if (mr.getRating() == null) throw new ValidationException("Rating is required for " + empNo + ".");
            if (sinceStart(leave, base) <= sinceStart(stint.getJoinedAt(), base)) {
                throw new ValidationException("Leave time must be after " + empNo + " joined (" + stint.getJoinedAt().format(HHMM) + ").");
            }
            ratings.put(empNo, mr.getRating());
            leaving.put(empNo, stint);
        }
        requireAllMembersInScope(leaving.keySet());

        long stillActive = assignment.getMembers().stream()
                .filter(EmpTaskAssignmentMember::isActive).count() - leaving.size();
        boolean closesTask = stillActive == 0;
        if (closesTask) {
            if (!request.isConfirmClose()) throw new TaskCloseConfirmationRequiredException();
            for (EmpTaskAssignmentMember m : assignment.getMembers()) {
                if (!leaving.containsValue(m) && m.getLeftAt() != null
                        && sinceStart(m.getLeftAt(), base) > sinceStart(leave, base)) {
                    throw new ValidationException("Leave time cannot be before " + m.getEmpNo() + " left (" + m.getLeftAt().format(HHMM) + ").");
                }
            }
        }

        // The mover's shift hours travel with them to the next task.
        Map<String, BigDecimal> shiftByEmp = new HashMap<>();
        leaving.forEach((empNo, s) -> shiftByEmp.put(empNo, s.getShiftWorkingHours()));

        for (Map.Entry<String, EmpTaskAssignmentMember> e : leaving.entrySet()) {
            closeStint(assignment.getAssignmentDate(), e.getValue(), leave, ratings.get(e.getKey()));
        }
        if (closesTask) {
            assignment.setEndTime(leave);
            assignment.setWorkedHours(hoursBetween(assignment.getStartTime(), leave));
            assignment.setStatus(COMPLETED);
        }
        repository.saveAndFlush(assignment);

        if (request.getTargetAssignmentId() != null) {
            moveOntoRunningTask(assignment, request.getTargetAssignmentId(), shiftByEmp, leave);
        } else if (request.getNewTask() != null) {
            startNewTaskWith(assignment, request.getNewTask(), shiftByEmp, leave);
        }
        return assignment;
    }

    /**
     * Completes a started team, or changes how a completed one was recorded: end time, team rating,
     * remarks and each person's rating. Everyone still active leaves at the end time. Worked hours
     * follow from the start and end times.
     */
    @Transactional
    public EmpTaskAssignment complete(Long id, TaskCompletionRequest request) {
        EmpTaskAssignment assignment = find(id);
        requireAllMembersInScope(assignment.getMembers().stream()
                .map(EmpTaskAssignmentMember::getEmpNo).collect(Collectors.toList()));
        LocalTime end = request.getEndTime();
        LocalTime base = assignment.getStartTime();
        // An end time earlier on the clock than the start means the work ran past midnight.
        if (end.equals(base)) {
            throw new ValidationException("End time must differ from the start time (" + base.format(HHMM) + ").");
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

        // Stints that end with the task: still active, or (editing a completed record) closed at the old end time.
        LocalTime oldEnd = COMPLETED.equals(assignment.getStatus()) ? assignment.getEndTime() : null;
        List<EmpTaskAssignmentMember> ending = new ArrayList<>();
        for (EmpTaskAssignmentMember m : assignment.getMembers()) {
            boolean endsWithTask = m.isActive() || (oldEnd != null && oldEnd.equals(m.getLeftAt()));
            if (endsWithTask) {
                if (sinceStart(end, base) <= sinceStart(m.getJoinedAt(), base)) {
                    throw new ValidationException("End time must be after " + m.getEmpNo() + " joined (" + m.getJoinedAt().format(HHMM) + ").");
                }
                ending.add(m);
            } else if (m.getLeftAt() != null && sinceStart(m.getLeftAt(), base) > sinceStart(end, base)) {
                throw new ValidationException("End time cannot be before " + m.getEmpNo() + " left (" + m.getLeftAt().format(HHMM) + ").");
            }
        }
        for (EmpTaskAssignmentMember m : ending) {
            // Re-closing an already closed stint must not count its old hours against the cap.
            m.setTaskHours(null);
            closeStint(assignment.getAssignmentDate(), m, end, ratings.get(m.getEmpNo()));
        }
        // Ratings can also be corrected for people who left earlier.
        for (EmpTaskAssignmentMember m : assignment.getMembers()) {
            if (!ending.contains(m) && ratings.containsKey(m.getEmpNo()) && ratings.get(m.getEmpNo()) != null) {
                m.setRating(ratings.get(m.getEmpNo()));
            }
        }

        assignment.setEndTime(end);
        assignment.setWorkedHours(hoursBetween(assignment.getStartTime(), end));
        assignment.setTeamRating(request.getTeamRating());
        assignment.setRemarks(request.getRemarks() == null || request.getRemarks().isBlank() ? null : request.getRemarks().trim());
        assignment.setStatus(COMPLETED);
        return repository.save(assignment);
    }

    /**
     * A started team is removed. A completed one is reopened: the stints that ended with it become
     * active again and the completion details are cleared.
     *
     * @return employee numbers who could not be put back because they have since started on another
     *         task; they stay released. Empty when everyone was restored or the team was deleted.
     */
    @Transactional
    public List<String> delete(Long id) {
        EmpTaskAssignment assignment = find(id);
        requireAllMembersInScope(assignment.getMembers().stream()
                .map(EmpTaskAssignmentMember::getEmpNo).collect(Collectors.toList()));
        if (COMPLETED.equals(assignment.getStatus())) {
            LocalTime oldEnd = assignment.getEndTime();
            List<EmpTaskAssignmentMember> endedWithTask = assignment.getMembers().stream()
                    .filter(m -> oldEnd != null && oldEnd.equals(m.getLeftAt()))
                    .collect(Collectors.toList());
            Set<String> busyElsewhere = endedWithTask.isEmpty() ? Set.of()
                    : new HashSet<>(repository.findAssignedEmpNos(assignment.getAssignmentDate(), id,
                    endedWithTask.stream().map(EmpTaskAssignmentMember::getEmpNo).collect(Collectors.toSet())));
            List<String> notRestored = new ArrayList<>();
            for (EmpTaskAssignmentMember m : endedWithTask) {
                if (busyElsewhere.contains(m.getEmpNo())) {
                    if (!notRestored.contains(m.getEmpNo())) notRestored.add(m.getEmpNo());
                    continue;
                }
                m.setLeftAt(null);
                m.setTaskHours(null);
                m.setRating(null);
            }
            assignment.setEndTime(null);
            assignment.setWorkedHours(null);
            assignment.setTeamRating(null);
            assignment.setRemarks(null);
            assignment.setStatus(STARTED);
            repository.save(assignment);
            return notRestored;
        }
        repository.delete(assignment);
        return List.of();
    }

    // ── Moving people ───────────────────────────────────────────────────────────────────────────

    private void moveOntoRunningTask(EmpTaskAssignment source, Long targetId, Map<String, BigDecimal> shiftByEmp,
                                     LocalTime joinTime) {
        EmpTaskAssignment target = find(targetId);
        if (target.getId().equals(source.getId())) throw new ValidationException("Choose a different task to move people to.");
        requireStarted(target);
        if (!target.getAssignmentDate().equals(source.getAssignmentDate())) {
            throw new ValidationException("People can only be moved to a task on the same date.");
        }
        validateNewcomers(target.getAssignmentDate(), shiftByEmp.keySet(), joinTime, target.getStartTime());
        Map<Integer, MasterTask> tasks = taskRepository.findAllById(target.getTaskIds()).stream()
                .collect(Collectors.toMap(MasterTask::getTaskId, t -> t));
        long active = target.getMembers().stream().filter(EmpTaskAssignmentMember::isActive).count();
        validateMaxTeamSize(tasks.values(), (int) active + shiftByEmp.size());
        shiftByEmp.forEach((empNo, shift) -> target.getMembers().add(EmpTaskAssignmentMember.builder()
                .empNo(empNo).joinedAt(joinTime).shiftWorkingHours(shift).build()));
        repository.save(target);
    }

    private void startNewTaskWith(EmpTaskAssignment source, TaskMembersReleaseRequest.NewTask newTask,
                                  Map<String, BigDecimal> shiftByEmp, LocalTime startTime) {
        TaskAssignmentRequest req = new TaskAssignmentRequest();
        req.setDate(source.getAssignmentDate());
        req.setDivisionId(newTask.getDivisionId() != null ? newTask.getDivisionId() : source.getDivisionId());
        req.setDepartmentId(newTask.getDepartmentId() != null ? newTask.getDepartmentId() : source.getDepartmentId());
        req.setMachineIds(newTask.getMachineIds());
        req.setTaskIds(newTask.getTaskIds());
        req.setEstimatedHours(newTask.getEstimatedHours());
        req.setStartTime(startTime);
        List<TaskAssignmentRequest.Member> members = new ArrayList<>();
        shiftByEmp.forEach((empNo, shift) -> {
            TaskAssignmentRequest.Member m = new TaskAssignmentRequest.Member();
            m.setEmpNo(empNo);
            m.setShiftWorkingHours(shift);
            members.add(m);
        });
        req.setMembers(members);
        create(req);
    }

    // ── Validation and mapping ──────────────────────────────────────────────────────────────────

    private void apply(EmpTaskAssignment assignment, TaskAssignmentRequest request, Long selfId, boolean replaceMembers) {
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

        // Members (only while the list is still the original one): distinct, in the caller's scope,
        // free of machine work and other active teams that day.
        List<TaskAssignmentRequest.Member> members = request.getMembers();
        if (replaceMembers) {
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
            lockEmployees(date, empNos);

            Set<String> onMachines = machineAssignmentRepository.findActiveAssignmentsForDate(date).stream()
                    .map(a -> a.getEmpNo() == null ? "" : a.getEmpNo().trim()).collect(Collectors.toSet());
            for (String empNo : empNos) {
                if (onMachines.contains(empNo)) {
                    throw new ValidationException("Employee " + empNo + " already has a machine assignment on " + date + ".");
                }
            }
            List<String> inOtherTeams = repository.findAssignedEmpNos(date, selfId, empNos);
            if (!inOtherTeams.isEmpty()) {
                throw new ValidationException("Employee " + inOtherTeams.get(0) + " is already on a task on " + date + ".");
            }
            requireNoOverlap(date, empNos, request.getStartTime(), request.getStartTime());
            requireShiftRoomLeft(date, empNos);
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
        if (replaceMembers) {
            assignment.getMembers().clear();
            for (TaskAssignmentRequest.Member m : members) {
                assignment.getMembers().add(EmpTaskAssignmentMember.builder()
                        .empNo(m.getEmpNo().trim())
                        .joinedAt(request.getStartTime())
                        .shiftWorkingHours(m.getShiftWorkingHours())
                        .build());
            }
        }
    }

    /**
     * Checks for people being added to a running task (or moved onto it) at {@code joinTime}.
     * {@code taskStart} is that task's start; a join time earlier on the clock than it is the next day.
     */
    private void validateNewcomers(LocalDate date, Collection<String> empNos, LocalTime joinTime, LocalTime taskStart) {
        lockEmployees(date, empNos);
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
        List<String> active = repository.findAssignedEmpNos(date, NO_ID, empNos);
        if (!active.isEmpty()) {
            throw new ValidationException("Employee " + active.get(0) + " is already on a task. Release them first.");
        }
        requireNoOverlap(date, empNos, joinTime, taskStart);
        requireShiftRoomLeft(date, empNos);
    }

    /**
     * Serialises concurrent requests that would put the same people on a task on the same date: the
     * "already active?" checks below and the insert that follows are not atomic on their own, so two
     * requests could otherwise both pass the check. Locks are taken in a fixed order (sorted) so two
     * requests with overlapping people cannot deadlock, and are held until the transaction ends.
     */
    private void lockEmployees(LocalDate date, Collection<String> empNos) {
        empNos.stream().sorted().forEach(e -> repository.lockKey("task-emp:" + e + ":" + date));
    }

    /** A new stint may not begin before the person's earlier stints (on any task) that day have ended. */
    private void requireNoOverlap(LocalDate date, Collection<String> empNos, LocalTime joinTime, LocalTime taskStart) {
        long joinAt = sinceMidnightOfDay(joinTime, taskStart);
        for (Object[] row : repository.findStintsWithTaskStart(date, empNos)) {
            EmpTaskAssignmentMember s = (EmpTaskAssignmentMember) row[0];
            LocalTime otherStart = (LocalTime) row[1];
            if (s.getLeftAt() != null && sinceMidnightOfDay(s.getLeftAt(), otherStart) > joinAt) {
                throw new ValidationException("Employee " + s.getEmpNo() + " was on another task until "
                        + s.getLeftAt().format(HHMM) + "; join time cannot be earlier.");
            }
        }
    }

    /** A person whose shift hours are all used by tasks cannot start another stint. */
    private void requireShiftRoomLeft(LocalDate date, Collection<String> empNos) {
        Map<String, BigDecimal> used = finishedTaskHours(date, new HashSet<>(empNos));
        for (EmpTaskAssignmentMember s : repository.findStintsOnDate(date, empNos)) {
            BigDecimal shift = s.getShiftWorkingHours();
            if (shift != null && used.getOrDefault(s.getEmpNo(), BigDecimal.ZERO).compareTo(shift) >= 0) {
                throw new ValidationException("Employee " + s.getEmpNo() + " has already used the full shift ("
                        + shift.stripTrailingZeros().toPlainString() + " h) on tasks today.");
            }
        }
    }

    /** Closes one stint: leave time, rating, hours; the person's task hours must still fit their shift. */
    private void closeStint(LocalDate date, EmpTaskAssignmentMember stint, LocalTime leave, BigDecimal rating) {
        BigDecimal hours = hoursBetween(stint.getJoinedAt(), leave);
        BigDecimal shift = stint.getShiftWorkingHours();
        if (shift != null) {
            BigDecimal others = BigDecimal.ZERO;
            for (EmpTaskAssignmentMember s : repository.findStintsOnDate(date, List.of(stint.getEmpNo()))) {
                if (s != stint && s.getTaskHours() != null) others = others.add(s.getTaskHours());
            }
            if (others.add(hours).compareTo(shift) > 0) {
                throw new ValidationException("Employee " + stint.getEmpNo() + " would have "
                        + others.add(hours).stripTrailingZeros().toPlainString() + " h of task time against a "
                        + shift.stripTrailingZeros().toPlainString() + " h shift.");
            }
        }
        stint.setLeftAt(leave);
        stint.setTaskHours(hours);
        stint.setRating(rating);
    }

    private static boolean hasHistory(EmpTaskAssignment a) {
        return a.getMembers().stream().anyMatch(m -> m.getLeftAt() != null || !m.getJoinedAt().equals(a.getStartTime()));
    }

    private static EmpTaskAssignmentMember activeStint(EmpTaskAssignment a, String empNo) {
        return a.getMembers().stream().filter(m -> m.isActive() && m.getEmpNo().equals(empNo)).findFirst().orElse(null);
    }

    private static void requireStarted(EmpTaskAssignment a) {
        if (COMPLETED.equals(a.getStatus())) throw new ValidationException("This task is already completed. Reopen it first.");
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

    /** A running team may shrink below the minimum, but never grow past the maximum. */
    private void validateMaxTeamSize(Collection<MasterTask> tasks, int size) {
        int high = tasks.stream().mapToInt(MasterTask::getMaxPersons).min().orElse(Integer.MAX_VALUE);
        if (size > high) {
            throw new ValidationException("This task allows at most " + high + " persons; that would make " + size + ".");
        }
    }

    private static final long DAY_MINUTES = 24 * 60;

    /** Minutes after the task's start; a time earlier on the clock than the start is on the next day (night work). */
    private static long sinceStart(LocalTime t, LocalTime taskStart) {
        long m = Duration.between(taskStart, t).toMinutes();
        return m < 0 ? m + DAY_MINUTES : m;
    }

    /** Minutes after midnight of the assignment date, counting a time earlier than the task start as the next day. */
    private static long sinceMidnightOfDay(LocalTime t, LocalTime taskStart) {
        long minutes = t.getHour() * 60L + t.getMinute();
        return t.isBefore(taskStart) ? minutes + DAY_MINUTES : minutes;
    }

    /** Hours from start to end; an end earlier on the clock than the start is the next day. */
    private static BigDecimal hoursBetween(LocalTime start, LocalTime end) {
        long mins = Duration.between(start, end).toMinutes();
        if (mins < 0) mins += DAY_MINUTES;
        return BigDecimal.valueOf(mins).divide(BigDecimal.valueOf(60), 2, RoundingMode.HALF_UP);
    }

    private EmpTaskAssignment find(Long id) {
        return repository.findById(id).orElseThrow(() -> new ResourceNotFoundException("EmpTaskAssignment", "id", id));
    }

    /** Hours of finished stints per employee on the date, across all tasks. */
    private Map<String, BigDecimal> finishedTaskHours(LocalDate date, Set<String> empNos) {
        Map<String, BigDecimal> used = new HashMap<>();
        if (empNos.isEmpty()) return used;
        for (EmpTaskAssignmentMember s : repository.findStintsOnDate(date, empNos)) {
            if (s.getTaskHours() != null) used.merge(s.getEmpNo(), s.getTaskHours(), BigDecimal::add);
        }
        return used;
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

        // Each person's task hours for the whole day (all tasks), per date shown.
        Map<LocalDate, Map<String, BigDecimal>> dayHours = new HashMap<>();
        for (EmpTaskAssignment a : list) {
            dayHours.computeIfAbsent(a.getAssignmentDate(), d -> taskHoursForDay(d, empNos));
        }

        List<TaskAssignmentResponse> out = new ArrayList<>(list.size());
        for (EmpTaskAssignment a : list) {
            List<Integer> tIds = new ArrayList<>(a.getTaskIds());
            List<Integer> mIds = new ArrayList<>(a.getMachineIds());
            Map<String, BigDecimal> dayTotals = dayHours.getOrDefault(a.getAssignmentDate(), Map.of());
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
                    .noOfPersons((int) a.getMembers().stream().map(EmpTaskAssignmentMember::getEmpNo).distinct().count())
                    .activeMemberCount((int) a.getMembers().stream().filter(EmpTaskAssignmentMember::isActive).count())
                    .teamRating(a.getTeamRating())
                    .remarks(a.getRemarks())
                    .members(a.getMembers().stream()
                            .filter(m -> visible.test(m.getEmpNo()))
                            .map(m -> {
                                BigDecimal total = dayTotals.getOrDefault(m.getEmpNo(), BigDecimal.ZERO);
                                BigDecimal shift = m.getShiftWorkingHours();
                                return TaskAssignmentResponse.Member.builder()
                                        .empNo(m.getEmpNo())
                                        .empName(names.get(m.getEmpNo()))
                                        .rating(m.getRating())
                                        .shiftWorkingHours(shift)
                                        .joinedAt(m.getJoinedAt().format(HHMM))
                                        .leftAt(m.getLeftAt() == null ? null : m.getLeftAt().format(HHMM))
                                        .active(m.isActive())
                                        .taskHours(stintHours(a.getAssignmentDate(), m))
                                        .totalTaskHoursToday(total)
                                        .remainingShiftHours(shift == null ? null : shift.subtract(total).max(BigDecimal.ZERO))
                                        .build();
                            })
                            .collect(Collectors.toList()))
                    .build());
        }
        return out;
    }

    /** Task hours for a day per person: finished stints plus, for today, active stints up to now. */
    private Map<String, BigDecimal> taskHoursForDay(LocalDate date, Set<String> empNos) {
        Map<String, BigDecimal> total = new HashMap<>();
        if (empNos.isEmpty()) return total;
        for (EmpTaskAssignmentMember s : repository.findStintsOnDate(date, empNos)) {
            total.merge(s.getEmpNo(), stintHours(date, s), BigDecimal::add);
        }
        return total;
    }

    /**
     * Recorded hours of a stint. A stint still running has none yet: the server keeps no clock of its
     * own for this (no time zone is configured), so the screen adds the running time from the join time.
     */
    private static BigDecimal stintHours(LocalDate date, EmpTaskAssignmentMember m) {
        return m.getTaskHours() != null ? m.getTaskHours() : BigDecimal.ZERO;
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
