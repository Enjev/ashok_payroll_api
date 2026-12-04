package com.jeevantech.payroll.service.report;

import com.jeevantech.payroll.dto.request.salary.PayrollPaymentRequest;
import com.jeevantech.payroll.dto.response.report.PayrollDocumentsResponse;
import com.jeevantech.payroll.entity.employee.EmpMaster;
import com.jeevantech.payroll.entity.master.MasterCompany;
import com.jeevantech.payroll.entity.master.MasterCompanyBankAccount;
import com.jeevantech.payroll.entity.salary.PaymentDistribution;
import com.jeevantech.payroll.exception.ValidationException;
import com.jeevantech.payroll.repository.employee.EmpMasterRepository;
import com.jeevantech.payroll.repository.master.MasterCompanyBankAccountRepository;
import com.jeevantech.payroll.repository.master.MasterCompanyRepository;
import com.jeevantech.payroll.repository.salary.PaymentDistributionRepository;
import com.jeevantech.payroll.repository.salary.PayrollDocumentRepository;
import com.jeevantech.payroll.service.salary.engine.BenefitNormsResolver;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class PayrollPaymentServiceTest {

    @Mock PayrollDocumentRepository repository;
    @Mock MasterCompanyRepository companyRepository;
    @Mock MasterCompanyBankAccountRepository companyBankRepository;
    @Mock BenefitNormsResolver normsResolver;
    @Mock PaymentDistributionRepository paymentRepository;
    @Mock EmpMasterRepository employeeRepository;
    @Captor ArgumentCaptor<List<PaymentDistribution>> saved;

    private PayrollDocumentService documents;
    private PayrollPaymentService service;

    private static BigDecimal d(String v) { return new BigDecimal(v); }

    private static Object[] slip(String empNo, String net) {
        return new Object[]{empNo, "TEST " + empNo, 1L, d(net), d("26"), d("0"), d("0"), d("0"),
                d("0"), d("0"), d("0"), d("0"), d("0"), d("0"), d(net), "PUBLISHED"};
    }

    private static Object[] account(String empNo, String number, String ifsc) {
        return new Object[]{empNo, number, ifsc, "A BANK", true, "Operative", "SALARY", 1};
    }

    private static MasterCompanyBankAccount companyAccount(int id, String ifsc) {
        return MasterCompanyBankAccount.builder().bankAccountId(id).bankName("COMPANY BANK " + id)
                .accountNumber("90000" + id).ifscCode(ifsc).accountPurpose("Salary").city("Namakkal").build();
    }

    @BeforeEach
    void setUp() {
        documents = new PayrollDocumentService(repository, companyRepository, companyBankRepository, normsResolver);
        service = new PayrollPaymentService(documents, repository, paymentRepository, employeeRepository,
                companyRepository);
        when(repository.publishedRows(anyString(), any(), any()))
                .thenReturn(List.of(slip("1", "1000"), slip("2", "2000"), slip("3", "3000")));
        when(repository.bankAccounts(any())).thenReturn(List.of(
                account("1", "1111", "TMBL0000001"), account("2", "2222", "IDIB000N001")));
        when(companyRepository.findByIsActiveTrue()).thenReturn(List.of(
                MasterCompany.builder().companyId(1).companyName("TEST MILLS").build()));
        when(companyBankRepository.findByCompanyCompanyIdAndIsActiveTrue(1))
                .thenReturn(List.of(companyAccount(7, "IDIB000N002"), companyAccount(8, "TMBL0000009")));
        when(employeeRepository.getReferenceById(anyString())).thenAnswer(i -> {
            EmpMaster e = new EmpMaster();
            e.setEmpNo(i.getArgument(0));
            return e;
        });
    }

    private static PayrollPaymentRequest request(Long runId, int count, long total, String... modes) {
        return PayrollPaymentRequest.builder().payMonth("2026-10").runId(runId).companyBankAccountId(7)
                .paidDate(LocalDate.of(2026, 11, 5)).modes(Set.of(modes))
                .expectedCount(count).expectedTotal(total).build();
    }

    /** (empNo, empName, mode, amount, date, status, account, ifsc, bank, companyBank, companyAc, companyIfsc) */
    private static Object[] paid(String empNo, String mode, String amount, String account) {
        return new Object[]{empNo, "TEST " + empNo, mode, d(amount), LocalDate.of(2026, 11, 5), "PAID",
                account, "HDFC0000001", "OLD BANK", "COMPANY BANK 7", "900007", "IDIB000N002"};
    }

    @Test
    void recordsEachPaymentTypeWithBothAccounts() {
        assertEquals(3, service.markPaid(request(null, 3, 6000, "NEFT", "TRANSFER", "CASH")));

        verify(paymentRepository).saveAll(saved.capture());
        List<PaymentDistribution> rows = saved.getValue();
        assertEquals(List.of("NEFT", "TRANSFER", "CASH"), rows.stream().map(PaymentDistribution::getPaymentMode).toList());
        assertEquals("1111", rows.get(0).getBankAcNo());
        assertEquals("900007", rows.get(0).getCompanyBankAcNo());
        assertNull(rows.get(2).getBankAcNo());
        assertNull(rows.get(2).getCompanyBankAcNo());
        assertEquals("2026-10", rows.get(2).getEarningPeriod());
        assertEquals("SALARY", rows.get(2).getEarningsType());
    }

    @Test
    void theChosenCompanyAccountDecidesWhatIsATransfer() {
        PayrollDocumentsResponse r = documents.build("2026-10", null, null, false, null, 8);

        assertEquals(List.of("1"), r.getTransfer().getRows().stream().map(x -> x.getEmpNo()).toList());
        assertEquals(List.of("2"), r.getNeft().getRows().stream().map(x -> x.getEmpNo()).toList());
        assertThrows(ValidationException.class, () -> documents.build("2026-10", null, null, false, null, 99));
    }

    @Test
    void aRecordedMonthKeepsTheAccountsThatWerePaidAndSkipsThoseEmployees() {
        when(repository.salaryPayments(eq("2026-10"), isNull()))
                .thenReturn(List.of(paid("1", "NEFT", "1000", "OLD-1111"), paid("2", "CASH", "1500", "")));
        PayrollDocumentsResponse r = documents.build("2026-10", null, null, false, null, 7);

        assertEquals("OLD-1111", r.getNeft().getRows().get(0).getAccountNumber());
        assertTrue(r.getNeft().getRows().get(0).isPaid());
        assertEquals(List.of("2", "3"), r.getCash().getRows().stream().map(x -> x.getEmpNo()).toList());
        assertEquals(2, r.getPaid().size());
        assertTrue(r.getIssues().stream()
                .anyMatch(i -> i.getType().equals("PAID_AMOUNT_DIFFERS") && i.getEmpNo().equals("2")));

        assertEquals(1, service.markPaid(request(null, 1, 3000, "NEFT", "TRANSFER", "CASH")));
        verify(paymentRepository).saveAll(saved.capture());
        assertEquals("3", saved.getValue().get(0).getEmployee().getEmpNo());
    }

    @Test
    void refusesWhenTheFiguresMovedOrOnlyPartOfAMonthWouldBeRecorded() {
        assertThrows(ValidationException.class,
                () -> service.markPaid(request(null, 3, 5999, "NEFT", "TRANSFER", "CASH")));

        when(repository.publishedRows(anyString(), eq(1L), any())).thenReturn(List.<Object[]>of(slip("1", "400")));
        assertThrows(ValidationException.class, () -> service.markPaid(request(1L, 1, 400, "NEFT")));

        verify(paymentRepository, never()).saveAll(any());
    }
}
