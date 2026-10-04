package com.jeevantech.payroll.repository.salary;

import com.jeevantech.payroll.entity.salary.EmpLoanRepayment;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface EmpLoanRepaymentRepository extends JpaRepository<EmpLoanRepayment, Long> {

    List<EmpLoanRepayment> findByLoan_IdOrderByPayMonthAsc(Long loanId);

    /**
     * The instalments payroll must deduct for a pay month: pending rows on active loans, for the
     * given employees. Fetches the loan and its type so the payslip line can be named without
     * further queries.
     */
    @Query("SELECT r FROM EmpLoanRepayment r JOIN FETCH r.loan l JOIN FETCH l.employee e "
         + "JOIN FETCH l.loanType t "
         + "WHERE e.empNo IN :empNos AND r.payMonth = :payMonth AND r.status = 'PENDING' AND l.status = 'ACTIVE' "
         + "ORDER BY e.empNo, r.id")
    List<EmpLoanRepayment> findDueForPayroll(@Param("empNos") java.util.Collection<String> empNos,
                                             @Param("payMonth") String payMonth);

    /** Instalments that a payroll run marked as paid (used to restore them when the run is recalled). */
    @Query("SELECT r FROM EmpLoanRepayment r JOIN FETCH r.loan l WHERE r.payrollRunId = :runId")
    List<EmpLoanRepayment> findByPayrollRunId(@Param("runId") Long runId);
}
