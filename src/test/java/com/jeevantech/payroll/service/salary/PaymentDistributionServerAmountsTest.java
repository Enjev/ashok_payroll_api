package com.jeevantech.payroll.service.salary;

import com.jeevantech.payroll.dto.response.PagedResponse;
import com.jeevantech.payroll.dto.salary.distribution.PaymentDistributionFilterRequest;
import com.jeevantech.payroll.dto.salary.distribution.PaymentDistributionItemDTO;
import com.jeevantech.payroll.dto.salary.distribution.PaymentDistributionSaveRequest;
import com.jeevantech.payroll.entity.employee.EmpMaster;
import com.jeevantech.payroll.entity.salary.PaymentDistribution;
import com.jeevantech.payroll.exception.ValidationException;
import com.jeevantech.payroll.repository.employee.EmpMasterRepository;
import com.jeevantech.payroll.repository.salary.PaymentDistributionRepository;
import com.jeevantech.payroll.service.salary.impl.PaymentDistributionServiceImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

/** The saved amount and bank details come from the published record, not from the request. */
@DisplayName("Payment distribution — server-side amounts")
class PaymentDistributionServerAmountsTest {

    private PaymentDistributionRepository repository;
    private PaymentDistributionServiceImpl service;

    @BeforeEach
    void setUp() {
        repository = mock(PaymentDistributionRepository.class);
        EmpMasterRepository employees = mock(EmpMasterRepository.class);
        when(employees.getReferenceById(anyString())).thenReturn(new EmpMaster());
        when(repository.existsByEmployee_EmpNoAndEarningsTypeAndEarningPeriod(anyString(), anyString(), anyString()))
                .thenReturn(false);
        service = spy(new PaymentDistributionServiceImpl(null, repository, employees, null, null, null, null, null));

        PaymentDistributionItemDTO published = PaymentDistributionItemDTO.builder()
                .empNo("E1").empName("Real Name").earningsType("SALARY").earningPeriod("2026-09")
                .paidAmount(new BigDecimal("10000.00")).bankAcNo("111").ifscCode("REAL0001")
                .bankName("Real Bank").branchName("Main").build();
        doReturn(PagedResponse.<PaymentDistributionItemDTO>builder().content(List.of(published)).build())
                .when(service).getPendingCandidates(any(PaymentDistributionFilterRequest.class));
    }

    private static PaymentDistributionSaveRequest request(String empNo, String amount, String account) {
        PaymentDistributionItemDTO item = PaymentDistributionItemDTO.builder().empNo(empNo)
                .paidAmount(new BigDecimal(amount)).bankAcNo(account).ifscCode("FAKE0001").bankName("Fake Bank").build();
        return PaymentDistributionSaveRequest.builder().earningsType("SALARY").earningPeriod("2026-09")
                .items(List.of(item)).build();
    }

    @Test
    @DisplayName("a tampered amount and bank account are replaced by the published values")
    @SuppressWarnings("unchecked")
    void tamperedValuesAreIgnored() {
        assertThat(service.saveDistribution(request("E1", "999999", "666"), "tester")).isEqualTo(1);

        ArgumentCaptor<List<PaymentDistribution>> saved = ArgumentCaptor.forClass(List.class);
        verify(repository).saveAll(saved.capture());
        PaymentDistribution row = saved.getValue().get(0);
        assertThat(row.getPaidAmount()).isEqualByComparingTo("10000.00");
        assertThat(row.getBankAcNo()).isEqualTo("111");
        assertThat(row.getIfscCode()).isEqualTo("REAL0001");
        assertThat(row.getBankName()).isEqualTo("Real Bank");
        assertThat(row.getEmpName()).isEqualTo("Real Name");
    }

    @Test
    @DisplayName("an employee with no pending published payment is rejected and nothing is saved")
    void unknownEmployeeIsRejected() {
        assertThatThrownBy(() -> service.saveDistribution(request("E2", "500", "666"), "tester"))
                .isInstanceOf(ValidationException.class).hasMessageContaining("E2");
        verify(repository, never()).saveAll(anyList());
    }
}
