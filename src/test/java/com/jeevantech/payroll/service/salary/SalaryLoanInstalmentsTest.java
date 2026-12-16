package com.jeevantech.payroll.service.salary;

import com.jeevantech.payroll.entity.employee.EmpMaster;
import com.jeevantech.payroll.entity.salary.EmpLoan;
import com.jeevantech.payroll.entity.salary.EmpLoanRepayment;
import com.jeevantech.payroll.exception.ValidationException;
import com.jeevantech.payroll.repository.salary.EmpLoanRepaymentRepository;
import com.jeevantech.payroll.repository.salary.EmpLoanRepository;
import com.jeevantech.payroll.service.process.PayrollPrerequisiteGuard;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@DisplayName("Loan instalments follow the payroll run: paid on publish, restored on recall")
class SalaryLoanInstalmentsTest {

    private final EmpLoanRepository loanRepository = mock(EmpLoanRepository.class);
    private final EmpLoanRepaymentRepository repaymentRepository = mock(EmpLoanRepaymentRepository.class);
    private final PayrollPrerequisiteGuard guard = mock(PayrollPrerequisiteGuard.class);
    private final SalaryLoanService service = new SalaryLoanService(
            loanRepository, repaymentRepository, null, null, null, guard);

    private EmpLoan loanWith(int instalments) {
        EmpLoan loan = EmpLoan.builder()
                .principal(new BigDecimal("3000"))
                .outstandingBalance(new BigDecimal("3000"))
                .status("ACTIVE")
                .repayments(new ArrayList<>())
                .build();
        for (int i = 1; i <= instalments; i++) {
            loan.getRepayments().add(EmpLoanRepayment.builder()
                    .loan(loan).payMonth("2026-0" + (8 + i)).emiAmount(new BigDecimal("1000"))
                    .principalPaid(new BigDecimal("1000")).interestPaid(BigDecimal.ZERO)
                    .status("PENDING").build());
        }
        return loan;
    }

    @Test
    @DisplayName("publishing marks the month's instalment paid, links the run and reduces the balance")
    void publishMarksPaid() {
        EmpLoan loan = loanWith(3);
        EmpLoanRepayment sep = loan.getRepayments().get(0);
        when(repaymentRepository.findDueForPayroll(anyCollection(), eq("2026-09"))).thenReturn(List.of(sep));

        int n = service.markInstalmentsPaid(List.of("10212"), "2026-09", 77L, LocalDate.of(2026, 9, 30));

        assertEquals(1, n);
        assertEquals("PAID", sep.getStatus());
        assertEquals(77L, sep.getPayrollRunId());
        assertEquals(LocalDate.of(2026, 9, 30), sep.getPaymentDate());
        assertEquals(0, new BigDecimal("2000").compareTo(loan.getOutstandingBalance()));
        assertEquals("ACTIVE", loan.getStatus(), "two instalments are still pending");
    }

    @Test
    @DisplayName("paying the last pending instalment closes the loan")
    void lastInstalmentClosesLoan() {
        EmpLoan loan = loanWith(1);
        EmpLoanRepayment only = loan.getRepayments().get(0);
        when(repaymentRepository.findDueForPayroll(anyCollection(), eq("2026-09"))).thenReturn(List.of(only));

        service.markInstalmentsPaid(List.of("10212"), "2026-09", 77L, LocalDate.of(2026, 9, 30));

        assertEquals("CLOSED", loan.getStatus());
        assertEquals(0, new BigDecimal("2000").compareTo(loan.getOutstandingBalance()));
    }

    @Test
    @DisplayName("recalling the run puts the instalment back to pending, restores the balance and reopens a closed loan")
    void recallRestores() {
        EmpLoan loan = loanWith(1);
        EmpLoanRepayment only = loan.getRepayments().get(0);
        only.setStatus("PAID");
        only.setPayrollRunId(77L);
        only.setPaymentDate(LocalDate.of(2026, 9, 30));
        loan.setOutstandingBalance(new BigDecimal("2000"));
        loan.setStatus("CLOSED");
        when(repaymentRepository.findByPayrollRunId(77L)).thenReturn(List.of(only));

        int n = service.restoreInstalments(77L);

        assertEquals(1, n);
        assertEquals("PENDING", only.getStatus());
        assertEquals(null, only.getPayrollRunId());
        assertEquals(null, only.getPaymentDate());
        assertEquals(0, new BigDecimal("3000").compareTo(loan.getOutstandingBalance()));
        assertEquals("ACTIVE", loan.getStatus());
    }

    @Test
    @DisplayName("a loan cannot be closed or repaid while the month's run is calculated but not published")
    void openRunBlocksCloseAndRepayment() {
        EmpLoan loan = loanWith(1);
        loan.setEmployee(EmpMaster.builder().empNo("10212").build());
        when(loanRepository.findById(5L)).thenReturn(Optional.of(loan));
        Mockito.doThrow(new ValidationException("run is open"))
                .when(guard).assertNotInUnpublishedRun("2026-09", "10212", "loan repayments");

        assertThrows(ValidationException.class, () -> service.closeLoan(5L));
        assertThrows(ValidationException.class, () -> service.recordManualRepayment(
                5L, "PRE_PAYMENT", null, null, null, LocalDate.of(2026, 9, 15)));

        assertEquals("ACTIVE", loan.getStatus());
        assertEquals("PENDING", loan.getRepayments().get(0).getStatus());
        Mockito.verify(loanRepository, Mockito.never()).save(any());
    }

    @Test
    @DisplayName("nothing happens when no employees are given")
    void emptyInput() {
        assertEquals(0, service.markInstalmentsPaid(List.of(), "2026-09", 1L, LocalDate.now()));
        Mockito.verifyNoInteractions(repaymentRepository);
    }
}
