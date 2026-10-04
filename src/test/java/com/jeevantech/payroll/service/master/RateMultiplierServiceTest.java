package com.jeevantech.payroll.service.master;

import com.jeevantech.payroll.dto.master.RateMultiplierDTO;
import com.jeevantech.payroll.entity.master.MasterRateMultiplier;
import com.jeevantech.payroll.exception.ValidationException;
import com.jeevantech.payroll.repository.master.MasterRateMultiplierRepository;
import com.jeevantech.payroll.repository.master.MasterSalaryCategoryRepository;
import com.jeevantech.payroll.service.master.impl.RateMultiplierServiceImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@DisplayName("Rate multiplier - validation")
class RateMultiplierServiceTest {

    private MasterRateMultiplierRepository repository;
    private RateMultiplierServiceImpl service;

    @BeforeEach
    void setUp() {
        repository = mock(MasterRateMultiplierRepository.class);
        service = new RateMultiplierServiceImpl(repository, mock(MasterSalaryCategoryRepository.class));
        when(repository.save(any())).thenAnswer(i -> i.getArgument(0));
        when(repository.findBySalaryCategoryAndStatusAndMasterSalaryCategoryIsNull(anyString(), anyInt())).thenReturn(List.of());
    }

    private static RateMultiplierDTO dto(String type, String multiplier) {
        return RateMultiplierDTO.builder().salaryCategory(type).multiplier(multiplier).status(1).build();
    }

    @Test
    @DisplayName("parser accepts values in (0, 5] with or without X")
    void parserAccepts() {
        assertThat(RateMultiplierParser.parseStrict("1.5X")).isEqualByComparingTo("1.5");
        assertThat(RateMultiplierParser.parseStrict("2")).isEqualByComparingTo("2");
        assertThat(RateMultiplierParser.parseStrict("5x")).isEqualByComparingTo("5");
        assertThat(RateMultiplierParser.parseStrict("0.5")).isEqualByComparingTo(new BigDecimal("0.5"));
    }

    @Test
    @DisplayName("parser rejects zero, negatives, malformed and too large values")
    void parserRejects() {
        for (String bad : new String[] {"0", "0x", "0.0X", "-2", "1.5.2", "abc", "5.01", "10X", "", " "}) {
            assertThatThrownBy(() -> RateMultiplierParser.parseStrict(bad))
                    .as(bad).isInstanceOf(ValidationException.class);
            assertThat(RateMultiplierParser.parseOrNull(bad)).as(bad).isNull();
        }
    }

    @Test
    @DisplayName("saving 0 is rejected")
    void saveZeroRejected() {
        assertThatThrownBy(() -> service.createRateMultiplier(dto("Overtime", "0")))
                .isInstanceOf(ValidationException.class);
    }

    @Test
    @DisplayName("a global rule does not collide with category specific rules")
    void globalDoesNotCollideWithCategoryRule() {
        // Only the "no category" query is consulted for a global rule; category rules exist but are not returned.
        assertThat(service.createRateMultiplier(dto("overtime", "1.5X")).getSalaryCategory()).isEqualTo("Overtime");
    }

    @Test
    @DisplayName("two active global rules for the same type still collide")
    void globalCollidesWithGlobal() {
        MasterRateMultiplier other = MasterRateMultiplier.builder().id(9).salaryCategory("Overtime").multiplier("2X").status(1).build();
        when(repository.findBySalaryCategoryAndStatusAndMasterSalaryCategoryIsNull("Overtime", 1)).thenReturn(List.of(other));
        assertThatThrownBy(() -> service.createRateMultiplier(dto("Overtime", "1.5X")))
                .isInstanceOf(ValidationException.class).hasMessageContaining("already exists");
    }
}
