package com.jeevantech.payroll.repository.salary;

import com.jeevantech.payroll.entity.salary.EmpPayslip;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface EmpPayslipRepository extends JpaRepository<EmpPayslip, Long> {

    Optional<EmpPayslip> findByEmployee_EmpNoAndPayMonth(String empNo, String payMonth);

    List<EmpPayslip> findByPayMonth(String payMonth);

    Page<EmpPayslip> findByEmployee_EmpNo(String empNo, Pageable pageable);

    @Query("SELECT p FROM EmpPayslip p WHERE p.employee.empNo = :empNo AND p.payMonth BETWEEN :fromMonth AND :toMonth ORDER BY p.payMonth")
    List<EmpPayslip> findByEmpNoAndPayMonthRange(
            @Param("empNo") String empNo,
            @Param("fromMonth") String fromMonth,
            @Param("toMonth") String toMonth);
}
