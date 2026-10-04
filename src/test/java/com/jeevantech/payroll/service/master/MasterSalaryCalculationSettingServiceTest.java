package com.jeevantech.payroll.service.master;

import com.jeevantech.payroll.dto.request.master.MasterSalaryCalculationSettingRequest;
import com.jeevantech.payroll.entity.master.MasterCommonLookup;
import com.jeevantech.payroll.entity.master.MasterSalaryCalculationSetting;
import com.jeevantech.payroll.entity.master.MasterSalaryCategory;
import com.jeevantech.payroll.exception.ValidationException;
import com.jeevantech.payroll.repository.master.MasterCommonLookupRepository;
import com.jeevantech.payroll.repository.master.MasterSalaryCalculationSettingRepository;
import com.jeevantech.payroll.repository.master.MasterSalaryCategoryRepository;
import com.jeevantech.payroll.service.salary.engine.CalculationType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@DisplayName("Salary calculation settings - validation")
class MasterSalaryCalculationSettingServiceTest {

    private MasterSalaryCalculationSettingRepository settings;
    private MasterSalaryCategoryRepository categories;
    private MasterCommonLookupRepository lookups;
    private MasterSalaryCalculationSettingService service;
    private MasterSalaryCategory category;

    @BeforeEach
    void setUp() {
        settings = mock(MasterSalaryCalculationSettingRepository.class);
        categories = mock(MasterSalaryCategoryRepository.class);
        lookups = mock(MasterCommonLookupRepository.class);
        service = new MasterSalaryCalculationSettingService(settings, categories, lookups);
        category = new MasterSalaryCategory();
        category.setId(3);
        category.setCategoryName("Staff");
        category.setSalaryType(10);
        when(categories.findById(3)).thenReturn(Optional.of(category));
        MasterCommonLookup monthly = new MasterCommonLookup();
        monthly.setLookupValue("Monthly");
        when(lookups.findById(10)).thenReturn(Optional.of(monthly));
        when(settings.findBySalaryCategoryId(3)).thenReturn(Optional.empty());
        when(settings.save(any())).thenAnswer(i -> i.getArgument(0));
    }

    private static MasterSalaryCalculationSettingRequest req(String salaryType, String calcType) {
        return MasterSalaryCalculationSettingRequest.builder().salaryCategoryId(3)
                .salaryType(salaryType).calculationType(calcType).build();
    }

    @Test
    @DisplayName("MONTHLY accepts the three month based denominators")
    void monthlyAllowed() {
        for (String ct : new String[] {"ACTUAL_MONTH_DAYS", "FIXED_30_DAYS", "fixed_26_days"}) {
            MasterSalaryCalculationSetting saved = service.createSetting(req("MONTHLY", ct));
            assertThat(saved.getCalculationType()).isEqualTo(ct.toUpperCase());
            assertThat(saved.getSalaryType()).isEqualTo("MONTHLY");
        }
    }

    @Test
    @DisplayName("MONTHLY rejects week based and unknown types, with a ValidationException")
    void monthlyRejected() {
        assertThatThrownBy(() -> service.createSetting(req("MONTHLY", "7_DAYS")))
                .isInstanceOf(ValidationException.class).hasMessageContaining("Allowed");
        assertThatThrownBy(() -> service.createSetting(req("MONTHLY", "FIXD_30_DAYS")))
                .isInstanceOf(ValidationException.class).hasMessageContaining("Unknown calculation type");
        assertThatThrownBy(() -> service.createSetting(req("MONTHLY", null)))
                .isInstanceOf(ValidationException.class).hasMessageContaining("required");
    }

    @Test
    @DisplayName("an unknown salary type is rejected instead of being treated as MONTHLY")
    void unknownSalaryType() {
        assertThatThrownBy(() -> service.createSetting(req("FORTNIGHTLY", "FIXED_30_DAYS")))
                .isInstanceOf(ValidationException.class).hasMessageContaining("Unknown salary type");
    }

    @Test
    @DisplayName("WEEKLY accepts 7/6/5 days and DAILY accepts no calculation type")
    void weeklyAndDaily() {
        assertThat(CalculationType.parseStrict("7_DAYS")).isEqualTo(CalculationType.DAYS_7);
        assertThat(MasterSalaryCalculationSettingService.validateCombination(
                com.jeevantech.payroll.service.salary.engine.SalaryType.WEEKLY, "6_DAYS")).isEqualTo(CalculationType.DAYS_6);
        assertThat(MasterSalaryCalculationSettingService.validateCombination(
                com.jeevantech.payroll.service.salary.engine.SalaryType.DAILY, null)).isNull();
        assertThatThrownBy(() -> MasterSalaryCalculationSettingService.validateCombination(
                com.jeevantech.payroll.service.salary.engine.SalaryType.DAILY, "FIXED_30_DAYS"))
                .isInstanceOf(ValidationException.class);
        assertThatThrownBy(() -> MasterSalaryCalculationSettingService.validateCombination(
                com.jeevantech.payroll.service.salary.engine.SalaryType.WEEKLY, "FIXED_30_DAYS"))
                .isInstanceOf(ValidationException.class);
    }

    @Test
    @DisplayName("a setting whose salary type differs from the category's is refused")
    void mismatchWithCategory() {
        assertThatThrownBy(() -> service.createSetting(req("DAILY", null)))
                .isInstanceOf(ValidationException.class).hasMessageContaining("does not match");
    }

    @Test
    @DisplayName("the lenient reader still defaults for old rows")
    void lenientReaderDefaults() {
        assertThat(CalculationType.fromLabel("garbage")).isEqualTo(CalculationType.ACTUAL_MONTH_DAYS);
    }
}
