package com.jeevantech.payroll.service.employee;

import com.jeevantech.payroll.dto.request.employee.TaskAssignmentRequest;
import com.jeevantech.payroll.dto.request.employee.TaskCompletionRequest;
import com.jeevantech.payroll.dto.request.employee.TaskMembersAddRequest;
import com.jeevantech.payroll.dto.request.employee.TaskMembersReleaseRequest;
import com.jeevantech.payroll.entity.employee.EmpTaskAssignment;
import com.jeevantech.payroll.entity.employee.EmpTaskAssignmentMember;
import com.jeevantech.payroll.entity.master.MasterTask;
import com.jeevantech.payroll.exception.TaskCloseConfirmationRequiredException;
import com.jeevantech.payroll.exception.ValidationException;
import com.jeevantech.payroll.repository.employee.EmpMachineAssignmentRepository;
import com.jeevantech.payroll.repository.employee.EmpMasterRepository;
import com.jeevantech.payroll.repository.employee.EmpTaskAssignmentRepository;
import com.jeevantech.payroll.repository.master.MasterTaskRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@DisplayName("Task team - join, release, switch and close")
class EmpTaskAssignmentServiceTest {

    private static final LocalDate DATE = LocalDate.of(2026, 9, 15);

    private EmpTaskAssignmentRepository repository;
    private EmpTaskAssignmentService service;
    private List<EmpTaskAssignmentMember> stintsOnDate;

    @BeforeEach
    void setUp() {
        repository = mock(EmpTaskAssignmentRepository.class);
        EmpMachineAssignmentRepository machines = mock(EmpMachineAssignmentRepository.class);
        EmployeeScopeResolver scope = mock(EmployeeScopeResolver.class);
        EmpMasterRepository employees = mock(EmpMasterRepository.class);
        MasterTaskRepository tasks = mock(MasterTaskRepository.class);

        when(scope.resolve()).thenReturn(EmployeeScopeResolver.EmployeeScope.all());
        when(employees.existsByEmpNo(any())).thenReturn(true);
        when(machines.findActiveAssignmentsForDate(any())).thenReturn(List.of());
        when(repository.findAssignedEmpNos(any(), any(), any())).thenReturn(List.of());
        stintsOnDate = new ArrayList<>();
        when(repository.findStintsOnDate(any(), any())).thenAnswer(i -> stintsOnDate);
        when(repository.save(any())).thenAnswer(i -> i.getArgument(0));
        when(repository.saveAndFlush(any())).thenAnswer(i -> i.getArgument(0));
        MasterTask task = new MasterTask();
        task.setTaskId(1);
        task.setTaskName("Cleaning");
        task.setMinPersons(1);
        task.setMaxPersons(3);
        task.setIsActive(1);
        when(tasks.findAllById(any())).thenReturn(List.of(task));

        service = new EmpTaskAssignmentService(repository, machines, null, scope, employees, tasks, null, null, null,
                mock(WorkExtraService.class));
    }

    private static EmpTaskAssignmentMember stint(String empNo, String joined, String shiftHours) {
        return EmpTaskAssignmentMember.builder().empNo(empNo).joinedAt(LocalTime.parse(joined))
                .shiftWorkingHours(shiftHours == null ? null : new BigDecimal(shiftHours)).build();
    }

    private EmpTaskAssignment runningTask(long id, EmpTaskAssignmentMember... members) {
        EmpTaskAssignment a = EmpTaskAssignment.builder()
                .id(id).assignmentDate(DATE).startTime(LocalTime.of(8, 0)).estimatedHours(new BigDecimal("4"))
                .status("STARTED").taskIds(new LinkedHashSet<>(Set.of(1)))
                .members(new ArrayList<>(List.of(members))).build();
        when(repository.findById(id)).thenReturn(Optional.of(a));
        stintsOnDate.addAll(List.of(members));
        return a;
    }

    private static TaskMembersReleaseRequest release(String leave, boolean confirm, String... empNos) {
        TaskMembersReleaseRequest r = new TaskMembersReleaseRequest();
        r.setLeaveTime(LocalTime.parse(leave));
        r.setConfirmClose(confirm);
        List<TaskCompletionRequest.MemberRating> ratings = new ArrayList<>();
        for (String e : empNos) {
            TaskCompletionRequest.MemberRating mr = new TaskCompletionRequest.MemberRating();
            mr.setEmpNo(e);
            mr.setRating(new BigDecimal("7"));
            ratings.add(mr);
        }
        r.setMembers(ratings);
        return r;
    }

    private static TaskMembersAddRequest add(String join, String... empNos) {
        TaskMembersAddRequest r = new TaskMembersAddRequest();
        r.setJoinTime(LocalTime.parse(join));
        List<TaskAssignmentRequest.Member> members = new ArrayList<>();
        for (String e : empNos) {
            TaskAssignmentRequest.Member m = new TaskAssignmentRequest.Member();
            m.setEmpNo(e);
            m.setShiftWorkingHours(new BigDecimal("8"));
            members.add(m);
        }
        r.setMembers(members);
        return r;
    }

    @Test
    @DisplayName("releasing one of two members records their own hours and rating, and the task keeps running")
    void releaseOneKeepsTaskRunning() {
        EmpTaskAssignment a = runningTask(1, stint("A", "08:00", "8"), stint("B", "08:00", "8"));

        service.releaseMembers(1L, release("10:30", false, "A"));

        EmpTaskAssignmentMember left = a.getMembers().get(0);
        assertThat(left.getLeftAt()).isEqualTo(LocalTime.of(10, 30));
        assertThat(left.getTaskHours()).hasToString("2.50");
        assertThat(left.getRating()).isEqualByComparingTo("7");
        assertThat(a.getMembers().get(1).isActive()).isTrue();
        assertThat(a.getStatus()).isEqualTo("STARTED");
        assertThat(a.getEndTime()).isNull();
    }

    @Test
    @DisplayName("releasing the last active member without confirmation changes nothing and asks to confirm")
    void lastMemberNeedsConfirmation() {
        EmpTaskAssignment a = runningTask(1, stint("A", "08:00", "8"));

        assertThatThrownBy(() -> service.releaseMembers(1L, release("12:00", false, "A")))
                .isInstanceOf(TaskCloseConfirmationRequiredException.class);

        assertThat(a.getMembers().get(0).isActive()).isTrue();
        assertThat(a.getStatus()).isEqualTo("STARTED");
    }

    @Test
    @DisplayName("confirming the release of the last member closes the task at that time")
    void lastMemberConfirmedClosesTask() {
        EmpTaskAssignment a = runningTask(1, stint("A", "08:00", "8"), stint("B", "08:00", "8"));
        service.releaseMembers(1L, release("10:00", false, "A"));

        service.releaseMembers(1L, release("12:00", true, "B"));

        assertThat(a.getStatus()).isEqualTo("COMPLETED");
        assertThat(a.getEndTime()).isEqualTo(LocalTime.of(12, 0));
        assertThat(a.getWorkedHours()).hasToString("4.00");
    }

    @Test
    @DisplayName("a person cannot be released before they joined")
    void leaveBeforeJoinRefused() {
        runningTask(1, stint("A", "09:00", "8"));

        assertThatThrownBy(() -> service.releaseMembers(1L, release("08:30", true, "A")))
                .isInstanceOf(ValidationException.class).hasMessageContaining("after A joined");
    }

    @Test
    @DisplayName("task hours may run past the person's shift hours")
    void taskMayRunPastTheShift() {
        EmpTaskAssignment a = runningTask(1, stint("A", "08:00", "4"));

        service.releaseMembers(1L, release("13:00", true, "A"));

        assertThat(a.getMembers().get(0).getTaskHours()).isEqualByComparingTo("5");
    }

    @Test
    @DisplayName("people added to a running task join at their own time, after the task start")
    void addMemberJoinsLater() {
        EmpTaskAssignment a = runningTask(1, stint("A", "08:00", "8"));

        service.addMembers(1L, add("10:00", "C"));

        assertThat(a.getMembers()).hasSize(2);
        assertThat(a.getMembers().get(1).getEmpNo()).isEqualTo("C");
        assertThat(a.getMembers().get(1).getJoinedAt()).isEqualTo(LocalTime.of(10, 0));
        assertThat(a.getMembers().get(1).isActive()).isTrue();
    }

    @Test
    @DisplayName("a task running past midnight: leave time earlier on the clock counts as the next day")
    void taskPastMidnight() {
        EmpTaskAssignment a = runningTask(1, stint("A", "22:00", "8"));
        a.setStartTime(LocalTime.of(22, 0));

        service.releaseMembers(1L, release("01:30", true, "A"));

        assertThat(a.getMembers().get(0).getTaskHours()).hasToString("3.50");
        assertThat(a.getStatus()).isEqualTo("COMPLETED");
        assertThat(a.getWorkedHours()).hasToString("3.50");
    }

    @Test
    @DisplayName("every released person must be rated")
    void ratingRequiredOnRelease() {
        runningTask(1, stint("A", "08:00", "8"), stint("B", "08:00", "8"));
        TaskMembersReleaseRequest r = release("10:00", false, "A");
        r.getMembers().get(0).setRating(null);

        assertThatThrownBy(() -> service.releaseMembers(1L, r))
                .isInstanceOf(ValidationException.class).hasMessageContaining("Rating is required for A");
    }

    @Test
    @DisplayName("reopening names the people who are on another task now and leaves them released")
    void reopenReportsPeopleStartedElsewhere() {
        EmpTaskAssignment a = runningTask(1, stint("A", "08:00", "8"), stint("B", "08:00", "8"));
        service.releaseMembers(1L, release("12:00", true, "A", "B"));
        when(repository.findAssignedEmpNos(any(), any(), any())).thenReturn(List.of("B"));

        List<String> notRestored = service.delete(1L);

        assertThat(notRestored).containsExactly("B");
        assertThat(a.getMembers().get(0).isActive()).isTrue();
        assertThat(a.getMembers().get(1).isActive()).isFalse();
        assertThat(a.getStatus()).isEqualTo("STARTED");
    }

    @Test
    @DisplayName("a person cannot join a task before their earlier task that day has ended")
    void joinBeforeEarlierStintEndedRefused() {
        runningTask(1, stint("A", "08:00", "8"));
        EmpTaskAssignmentMember earlier = stint("C", "08:00", "8");
        earlier.setLeftAt(LocalTime.of(11, 0));
        when(repository.findStintsWithTaskStart(any(), any()))
                .thenReturn(List.<Object[]>of(new Object[]{earlier, LocalTime.of(8, 0)}));

        assertThatThrownBy(() -> service.addMembers(1L, add("10:00", "C")))
                .isInstanceOf(ValidationException.class).hasMessageContaining("until 11:00");
    }

    @Test
    @DisplayName("a running task cannot grow past the largest team its tasks allow")
    void addBeyondMaxRefused() {
        runningTask(1, stint("A", "08:00", "8"), stint("B", "08:00", "8"), stint("C", "08:00", "8"));

        assertThatThrownBy(() -> service.addMembers(1L, add("09:00", "D")))
                .isInstanceOf(ValidationException.class).hasMessageContaining("at most 3");
    }

    @Test
    @DisplayName("someone still active on another task cannot be added until released")
    void addBusyPersonRefused() {
        runningTask(1, stint("A", "08:00", "8"));
        when(repository.findAssignedEmpNos(any(), any(), any())).thenReturn(List.of("Z"));

        assertThatThrownBy(() -> service.addMembers(1L, add("09:00", "Z")))
                .isInstanceOf(ValidationException.class).hasMessageContaining("already on a task");
    }

    @Test
    @DisplayName("moving a person to a running task releases them and adds them there at the same minute")
    void switchToRunningTask() {
        EmpTaskAssignment from = runningTask(1, stint("A", "08:00", "8"), stint("B", "08:00", "8"));
        EmpTaskAssignment to = runningTask(2, stint("C", "08:00", "8"));
        TaskMembersReleaseRequest req = release("10:00", false, "A");
        req.setTargetAssignmentId(2L);

        service.releaseMembers(1L, req);

        assertThat(from.getMembers().get(0).getLeftAt()).isEqualTo(LocalTime.of(10, 0));
        assertThat(to.getMembers()).hasSize(2);
        assertThat(to.getMembers().get(1).getEmpNo()).isEqualTo("A");
        assertThat(to.getMembers().get(1).getJoinedAt()).isEqualTo(LocalTime.of(10, 0));
        assertThat(to.getMembers().get(1).getShiftWorkingHours()).isEqualByComparingTo("8");
    }

    @Test
    @DisplayName("completing a team with people already released closes only the ones still active")
    void completeClosesOnlyActive() {
        EmpTaskAssignment a = runningTask(1, stint("A", "08:00", "8"), stint("B", "08:00", "8"));
        service.releaseMembers(1L, release("09:00", false, "A"));

        TaskCompletionRequest c = new TaskCompletionRequest();
        c.setEndTime(LocalTime.of(12, 0));
        service.complete(1L, c);

        assertThat(a.getMembers().get(0).getLeftAt()).isEqualTo(LocalTime.of(9, 0));
        assertThat(a.getMembers().get(0).getTaskHours()).hasToString("1.00");
        assertThat(a.getMembers().get(1).getLeftAt()).isEqualTo(LocalTime.of(12, 0));
        assertThat(a.getMembers().get(1).getTaskHours()).hasToString("4.00");
        assertThat(a.getStatus()).isEqualTo("COMPLETED");
    }

    @Test
    @DisplayName("reopening a completed task makes the people who ended with it active again")
    void reopenRestoresFinalMembers() {
        EmpTaskAssignment a = runningTask(1, stint("A", "08:00", "8"), stint("B", "08:00", "8"));
        service.releaseMembers(1L, release("09:00", false, "A"));
        service.releaseMembers(1L, release("12:00", true, "B"));

        service.delete(1L);

        assertThat(a.getStatus()).isEqualTo("STARTED");
        assertThat(a.getEndTime()).isNull();
        assertThat(a.getMembers().get(0).getLeftAt()).isEqualTo(LocalTime.of(9, 0));
        assertThat(a.getMembers().get(1).isActive()).isTrue();
        assertThat(a.getMembers().get(1).getTaskHours()).isNull();
    }
}
