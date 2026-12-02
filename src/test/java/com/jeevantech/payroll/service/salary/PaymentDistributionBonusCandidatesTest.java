package com.jeevantech.payroll.service.salary;

import com.jeevantech.payroll.dto.salary.distribution.PaymentDistributionFilterRequest;
import com.jeevantech.payroll.service.salary.impl.PaymentDistributionServiceImpl;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@DisplayName("Payment distribution - bonus candidates")
class PaymentDistributionBonusCandidatesTest {

    @Test
    @DisplayName("an uncalculated preview row (no calculation date) is never offered for payment")
    @SuppressWarnings("unchecked")
    void previewRowsAreNotCandidates() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        when(jdbc.query(anyString(), any(Object[].class), any(RowMapper.class))).thenReturn(List.of());
        PaymentDistributionServiceImpl service =
                new PaymentDistributionServiceImpl(jdbc, null, null, null, null, null, null, null);

        PaymentDistributionFilterRequest filter = new PaymentDistributionFilterRequest();
        filter.setEarningsType("BONUS");
        filter.setEarningPeriod("2027");
        service.getPendingCandidates(filter);

        ArgumentCaptor<String> sql = ArgumentCaptor.forClass(String.class);
        verify(jdbc).query(sql.capture(), any(Object[].class), any(RowMapper.class));
        assertThat(sql.getValue()).contains("b.calculation_year = ? AND b.calculation_date IS NOT NULL");
        // A reverted payment returns to PENDING but must stay payable, so status/is_paid must not filter.
        assertThat(sql.getValue()).doesNotContain("b.status").doesNotContain("is_paid");
    }
}
