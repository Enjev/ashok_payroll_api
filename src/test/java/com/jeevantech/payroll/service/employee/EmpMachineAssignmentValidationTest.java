package com.jeevantech.payroll.service.employee;

import com.jeevantech.payroll.dto.request.employee.MachineAssignmentRequest;
import com.jeevantech.payroll.exception.ValidationException;
import com.jeevantech.payroll.repository.employee.EmpMachineAssignmentRepository;
import com.jeevantech.payroll.entity.master.MasterMachine;
import com.jeevantech.payroll.repository.employee.EmpTaskAssignmentRepository;
import com.jeevantech.payroll.repository.master.MasterMachineRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@DisplayName("Machine assignment - duplicate check")
class EmpMachineAssignmentValidationTest {

    private EmpMachineAssignmentRepository repository;
    private EmpMachineAssignmentService service;

    @BeforeEach
    void setUp() {
        repository = mock(EmpMachineAssignmentRepository.class);
        EmpTaskAssignmentRepository tasks = mock(EmpTaskAssignmentRepository.class);
        when(tasks.findAssignedEmpNos(any(), any(), any())).thenReturn(List.of());
        // The refusal names the machine, so the service looks it up.
        MasterMachineRepository machines = mock(MasterMachineRepository.class);
        MasterMachine machine = mock(MasterMachine.class);
        when(machine.getMachineName()).thenReturn("Loom 7");
        when(machines.findById(1)).thenReturn(Optional.of(machine));
        service = new EmpMachineAssignmentService(repository, tasks, null, null, null, null, machines, null, null,
                null, null, null);
    }

    private static MachineAssignmentRequest request(String empNo) {
        MachineAssignmentRequest r = new MachineAssignmentRequest();
        r.setEmpNo(empNo);
        r.setMachineIds(List.of(1));
        r.setShiftId(2);
        r.setDate(LocalDate.of(2026, 9, 18));
        return r;
    }

    @Test
    @DisplayName("a missing employee number is a 400 style ValidationException, not a NullPointerException")
    void missingEmpNo() {
        assertThatThrownBy(() -> service.assignMachine(request(null)))
                .isInstanceOf(ValidationException.class);
        assertThatThrownBy(() -> service.assignMachine(request(" ")))
                .isInstanceOf(ValidationException.class);
    }

    @Test
    @DisplayName("the duplicate check is one filtered query and never reads the whole table")
    void duplicateUsesFilteredQuery() {
        when(repository.existsByEmpNoAndEffectiveFromAndShiftIdAndStatus(eq("E1"), eq(LocalDate.of(2026, 9, 18)), eq(2), anyString()))
                .thenReturn(true);
        assertThatThrownBy(() -> service.assignMachine(request("E1")))
                .isInstanceOf(ValidationException.class).hasMessageContaining("already has a machine assignment");
        verify(repository, never()).findAll();
        verify(repository, never()).save(any());
    }

    @Test
    @DisplayName("a machine already used in the shift is refused with a ValidationException")
    void machineAlreadyAssigned() {
        when(repository.existsByEmpNoAndEffectiveFromAndShiftIdAndStatus(anyString(), any(), anyInt(), anyString())).thenReturn(false);
        var other = new com.jeevantech.payroll.entity.employee.EmpMachineAssignment();
        other.setMachineIds(List.of(1));
        when(repository.findActiveAssignmentsForDateAndShift(LocalDate.of(2026, 9, 18), 2)).thenReturn(List.of(other));
        assertThatThrownBy(() -> service.assignMachine(request("E1")))
                .isInstanceOf(ValidationException.class).hasMessageContaining("Loom 7").hasMessageContaining("already assigned");
    }
}
