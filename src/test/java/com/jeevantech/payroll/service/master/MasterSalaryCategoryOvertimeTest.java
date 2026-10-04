package com.jeevantech.payroll.service.master;

import com.jeevantech.payroll.dto.request.master.MasterSalaryCategoryRequest;
import com.jeevantech.payroll.entity.master.MasterSalaryCategory;
import com.jeevantech.payroll.repository.master.MasterCommonLookupRepository;
import com.jeevantech.payroll.repository.master.MasterSalaryCategoryRepository;
import com.jeevantech.payroll.repository.master.MasterVariableRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** The "Overtime applicable" switch on a salary category. */
@DisplayName("Salary category — overtime applicable")
class MasterSalaryCategoryOvertimeTest {

    private MasterSalaryCategoryRepository repository;
    private MasterSalaryCategoryService service;

    @BeforeEach
    void setUp() {
        repository = mock(MasterSalaryCategoryRepository.class);
        service = new MasterSalaryCategoryService(repository, mock(MasterCommonLookupRepository.class),
                mock(MasterVariableRepository.class), mock(com.jeevantech.payroll.repository.master.MasterSalaryCalculationSettingRepository.class));
        when(repository.findByCategoryName(any())).thenReturn(Optional.empty());
        when(repository.save(any())).thenAnswer(i -> i.getArgument(0));
    }

    private static MasterSalaryCategoryRequest request(Boolean otEligible) {
        return MasterSalaryCategoryRequest.builder().categoryName("Staff").workingHours(new BigDecimal("8"))
                .status(1).otEligible(otEligible).build();
    }

    @Test
    @DisplayName("a new category earns overtime unless it is switched off")
    void newCategoryDefaultsToEarning() {
        assertThat(service.createCategory(request(null)).getOtEligible()).isTrue();
        assertThat(service.createCategory(request(false)).getOtEligible()).isFalse();
    }

    @Test
    @DisplayName("an update that does not send the switch keeps it as it was")
    void anOlderClientDoesNotReset() {
        MasterSalaryCategory staff = MasterSalaryCategory.builder().id(1).categoryName("Staff").otEligible(false).build();
        when(repository.findById(1)).thenReturn(Optional.of(staff));

        service.updateCategory(1, request(null));
        assertThat(staff.getOtEligible()).isFalse();

        service.updateCategory(1, request(true));
        assertThat(staff.getOtEligible()).isTrue();
    }
}
