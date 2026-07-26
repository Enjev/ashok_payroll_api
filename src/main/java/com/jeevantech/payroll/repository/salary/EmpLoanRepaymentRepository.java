package com.jeevantech.payroll.repository.salary;

import com.jeevantech.payroll.entity.salary.EmpLoanRepayment;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface EmpLoanRepaymentRepository extends JpaRepository<EmpLoanRepayment, Long> {

    List<EmpLoanRepayment> findByLoan_IdOrderByPayMonthAsc(Long loanId);
}
