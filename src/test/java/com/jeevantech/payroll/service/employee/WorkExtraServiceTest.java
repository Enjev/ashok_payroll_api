package com.jeevantech.payroll.service.employee;

import com.jeevantech.payroll.entity.employee.EmpMachineAssignment;
import com.jeevantech.payroll.entity.employee.EmpTaskAssignmentMember;
import com.jeevantech.payroll.repository.employee.EmpMachineAssignmentRepository;
import com.jeevantech.payroll.repository.employee.EmpTaskAssignmentRepository;
import com.jeevantech.payroll.repository.tams.EmpAttendDailySummaryRepository;
import com.jeevantech.payroll.repository.tams.EmpShiftRosterRepository;
import com.jeevantech.payroll.service.attendance.OvertimeEligibilityPolicy;
import com.jeevantech.payroll.service.attendance.OvertimeService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@DisplayName("Extra for task and machine work beyond shift hours")
class WorkExtraServiceTest {

    private static final LocalDate DATE = LocalDate.of(2026, 9, 15);

    private EmpTaskAssignmentRepository tasks;
    private EmpMachineAssignmentRepository machines;
    private OvertimeEligibilityPolicy eligibility;
    private OvertimeService overtime;
    private WorkExtraService service;

    @BeforeEach
    void setUp() {
        tasks = mock(EmpTaskAssignmentRepository.class);
        machines = mock(EmpMachineAssignmentRepository.class);
        EmpAttendDailySummaryRepository days = mock(EmpAttendDailySummaryRepository.class);
        EmpShiftRosterRepository roster = mock(EmpShiftRosterRepository.class);
        eligibility = mock(OvertimeEligibilityPolicy.class);
        overtime = mock(OvertimeService.class);
        when(days.findByEmployeeEmpNoAndAttendDate(any(), any())).thenReturn(Optional.empty());
        when(roster.findCurrentRosterByEmployee(any(), any())).thenReturn(Optional.empty());
        earns(true);
        service = new WorkExtraService(tasks, machines, days, roster, eligibility, overtime);
    }

    private void earns(boolean value) {
        when(eligibility.categoryOf("A")).thenReturn(new OvertimeEligibilityPolicy.Category("Worker", value));
    }

    private void work(String taskHours, String machineHours) {
        when(tasks.findStintsOnDate(any(), any())).thenReturn(List.of(EmpTaskAssignmentMember.builder()
                .empNo("A").joinedAt(LocalTime.of(6, 0)).taskHours(new BigDecimal(taskHours))
                .shiftWorkingHours(new BigDecimal("8")).build()));
        EmpMachineAssignment job = EmpMachineAssignment.builder().empNo("A").workHours(machineHours).build();
        when(machines.findByEmpNosAndAssignmentsBetween(any(), any(), any())).thenReturn(List.of(job));
    }

    @Test
    @DisplayName("task and machine hours are added, and the time past the shift is requested")
    void excessIsRequested() {
        work("5", "4.5");

        service.sync("A", DATE);

        verify(overtime).syncWorkExtra(eq("A"), eq(DATE), eq(90), any(), contains("9.5 h"));
    }

    @Test
    @DisplayName("15 minutes counts, less does not")
    void fifteenMinutesCounts() {
        work("8.25", null);
        service.sync("A", DATE);
        verify(overtime).syncWorkExtra(eq("A"), eq(DATE), eq(15), any(), any());

        work("8.2", "old free text");
        service.sync("A", DATE);
        verify(overtime).syncWorkExtra(eq("A"), eq(DATE), eq(0), any(), isNull());
    }

    @Test
    @DisplayName("a category without overtime raises nothing")
    void staffRaiseNothing() {
        earns(false);
        work("12", null);

        service.sync("A", DATE);

        verify(overtime).syncWorkExtra(eq("A"), eq(DATE), eq(0), any(), isNull());
    }
}
