package com.jeevantech.payroll.repository.salary;

import com.jeevantech.payroll.entity.salary.EmpLoan;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

public interface EmpLoanRepository extends JpaRepository<EmpLoan, Long>, JpaSpecificationExecutor<EmpLoan> {

    Page<EmpLoan> findByEmployee_EmpNo(String empNo, Pageable pageable);
}
