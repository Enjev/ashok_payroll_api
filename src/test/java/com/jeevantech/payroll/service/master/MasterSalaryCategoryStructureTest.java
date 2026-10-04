package com.jeevantech.payroll.service.master;

import com.jeevantech.payroll.dto.request.master.MasterSalaryCategoryRequest;
import com.jeevantech.payroll.dto.request.master.MasterSalaryCategoryRequest.SalaryStructureRequest;
import com.jeevantech.payroll.entity.master.MasterSalaryCategory;
import com.jeevantech.payroll.entity.master.MasterVariable;
import com.jeevantech.payroll.exception.ValidationException;
import com.jeevantech.payroll.repository.master.MasterCommonLookupRepository;
import com.jeevantech.payroll.repository.master.MasterSalaryCategoryRepository;
import com.jeevantech.payroll.repository.master.MasterVariableRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** Each salary category component is a percentage of basic or a fixed rupee amount. */
@DisplayName("Salary category — structure value type")
class MasterSalaryCategoryStructureTest {

    private MasterSalaryCategoryService service;

    @BeforeEach
    void setUp() {
        MasterSalaryCategoryRepository repository = mock(MasterSalaryCategoryRepository.class);
        MasterVariableRepository variables = mock(MasterVariableRepository.class);
        service = new MasterSalaryCategoryService(repository, mock(MasterCommonLookupRepository.class), variables);
        when(repository.findByCategoryName(any())).thenReturn(Optional.empty());
        when(repository.save(any())).thenAnswer(i -> i.getArgument(0));
        when(variables.findById(anyInt())).thenAnswer(i -> {
            MasterVariable v = new MasterVariable();
            v.setId(i.getArgument(0));
            v.setVariableName("Var" + i.getArgument(0));
            v.setType(0);
            return Optional.of(v);
        });
    }

    private static SalaryStructureRequest row(int variableId, String value, String type) {
        return SalaryStructureRequest.builder().variableId(variableId).value(new BigDecimal(value)).valueType(type).build();
    }

    private static MasterSalaryCategoryRequest request(SalaryStructureRequest... rows) {
        return MasterSalaryCategoryRequest.builder().categoryName("Staff").workingHours(new BigDecimal("8"))
                .status(1).salaryStructures(List.of(rows)).build();
    }

    @Test
    @DisplayName("the type is stored upper-cased and returned")
    void storesAndReturnsType() {
        var response = service.createCategory(request(row(1, "40", "percentage"), row(2, "1500", "FIXED")));
        assertThat(response.getSalaryStructures()).extracting("valueType").containsExactly("PERCENTAGE", "FIXED");
    }

    @Test
    @DisplayName("fixed amounts do not count towards the 100% limit")
    void fixedAmountsAreNotPercentages() {
        service.createCategory(request(row(1, "60", "PERCENTAGE"), row(2, "40", "PERCENTAGE"), row(3, "5000", "FIXED")));
    }

    @Test
    @DisplayName("percentages that add up to more than 100 are rejected")
    void percentTotalOver100() {
        assertThatThrownBy(() -> service.createCategory(request(row(1, "60", "PERCENTAGE"), row(2, "50", "PERCENTAGE"))))
                .isInstanceOf(ValidationException.class).hasMessageContaining("exceeds 100");
    }

    @Test
    @DisplayName("a single percentage over 100 is rejected")
    void singlePercentOver100() {
        assertThatThrownBy(() -> service.createCategory(request(row(1, "101", "PERCENTAGE"))))
                .isInstanceOf(ValidationException.class);
    }

    @Test
    @DisplayName("a missing value type is rejected")
    void missingType() {
        assertThatThrownBy(() -> service.createCategory(request(row(1, "40", null))))
                .isInstanceOf(ValidationException.class).hasMessageContaining("Value type");
    }

    @Test
    @DisplayName("zero, and the same variable twice, are rejected")
    void zeroAndDuplicates() {
        assertThatThrownBy(() -> service.createCategory(request(row(1, "0", "FIXED"))))
                .isInstanceOf(ValidationException.class);
        assertThatThrownBy(() -> service.createCategory(request(row(1, "10", "FIXED"), row(1, "20", "FIXED"))))
                .isInstanceOf(ValidationException.class).hasMessageContaining("twice");
    }

    @Test
    @DisplayName("updating replaces the structure and keeps the new type")
    void updateKeepsType() {
        MasterSalaryCategoryRepository repository = mock(MasterSalaryCategoryRepository.class);
        MasterVariableRepository variables = mock(MasterVariableRepository.class);
        MasterSalaryCategoryService svc = new MasterSalaryCategoryService(repository,
                mock(MasterCommonLookupRepository.class), variables);
        MasterSalaryCategory existing = MasterSalaryCategory.builder().id(1).categoryName("Staff").build();
        MasterVariable v = new MasterVariable();
        v.setId(1);
        v.setVariableName("Basic");
        when(repository.findById(1)).thenReturn(Optional.of(existing));
        when(repository.findByCategoryName(any())).thenReturn(Optional.empty());
        when(repository.save(any())).thenAnswer(i -> i.getArgument(0));
        when(variables.findById(1)).thenReturn(Optional.of(v));

        svc.updateCategory(1, request(row(1, "50", "PERCENTAGE")));
        assertThat(existing.getSalaryStructures()).hasSize(1);
        assertThat(existing.getSalaryStructures().get(0).getValueType()).isEqualTo("PERCENTAGE");
    }
}
