package com.jeevantech.payroll.service.master;

import com.jeevantech.payroll.dto.request.master.MasterVariableRequest;
import com.jeevantech.payroll.entity.master.MasterVariable;
import com.jeevantech.payroll.exception.ValidationException;
import com.jeevantech.payroll.repository.master.MasterVariableRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@DisplayName("Master variable - in-use checks")
class MasterVariableServiceTest {

    private MasterVariableRepository repository;
    private MasterVariableService service;
    private MasterVariable existing;

    @BeforeEach
    void setUp() {
        repository = mock(MasterVariableRepository.class);
        service = new MasterVariableService(repository);
        existing = new MasterVariable();
        existing.setId(5);
        existing.setVariableName("Basic");
        existing.setType(0);
        existing.setStatus(1);
        when(repository.findById(5)).thenReturn(Optional.of(existing));
        when(repository.save(any())).thenAnswer(i -> i.getArgument(0));
    }

    private static MasterVariableRequest request(String name, int type, Integer status) {
        return MasterVariableRequest.builder().id(5).variableName(name).type(type).status(status).build();
    }

    @Test
    @DisplayName("an unused variable can be renamed, retyped and deactivated")
    void unusedVariableIsFree() {
        assertThat(service.createOrUpdateVariable(request("Basic Pay", 1, 0)).getVariableName()).isEqualTo("Basic Pay");
    }

    @Test
    @DisplayName("rename is refused while a food rule uses the variable, and the message says where")
    void renameBlocked() {
        when(repository.countActiveFoodRulesByVariable(5)).thenReturn(2L);
        assertThatThrownBy(() -> service.createOrUpdateVariable(request("Basic Pay", 0, 1)))
                .isInstanceOf(ValidationException.class)
                .hasMessageContaining("name").hasMessageContaining("2 food deduction rule(s)");
        verify(repository, never()).save(any());
    }

    @Test
    @DisplayName("type change is refused while salary assignments use the variable")
    void typeChangeBlocked() {
        when(repository.countSalaryAssignmentsByVariable(5)).thenReturn(7L);
        assertThatThrownBy(() -> service.createOrUpdateVariable(request("Basic", 2, 1)))
                .isInstanceOf(ValidationException.class).hasMessageContaining("type").hasMessageContaining("7 employee salary assignment(s)");
    }

    @Test
    @DisplayName("deactivation is refused while a salary category, travel rule, reward or allowance assignment uses it")
    void deactivationBlocked() {
        when(repository.countSalaryStructuresByVariable(5)).thenReturn(1L);
        when(repository.countActiveTravelRulesByVariable(5)).thenReturn(1L);
        when(repository.countActiveAttendanceRewardsByVariable(5)).thenReturn(3L);
        when(repository.countActiveAllowanceDeductionAssignmentsByVariable(5)).thenReturn(4L);
        assertThatThrownBy(() -> service.createOrUpdateVariable(request("Basic", 0, 0)))
                .isInstanceOf(ValidationException.class)
                .hasMessageContaining("deactivate")
                .hasMessageContaining("1 salary category structure(s)")
                .hasMessageContaining("1 travel deduction rule(s)")
                .hasMessageContaining("3 attendance reward rule(s)")
                .hasMessageContaining("4 allowance/deduction assignment(s)");
        assertThatThrownBy(() -> service.updateStatus(5, 0)).isInstanceOf(ValidationException.class);
    }

    @Test
    @DisplayName("saving an in-use variable without changing name or type is still allowed")
    void flagsOnlyEditAllowed() {
        when(repository.countSalaryAssignmentsByVariable(5)).thenReturn(7L);
        MasterVariableRequest r = request("Basic", 0, 1);
        r.setPf(true);
        assertThat(service.createOrUpdateVariable(r).getPf()).isTrue();
    }
}
