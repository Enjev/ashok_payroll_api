package com.jeevantech.payroll.repository.salary;

import com.jeevantech.payroll.entity.salary.EmpSalaryAssignment;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface EmpSalaryAssignmentRepository
        extends JpaRepository<EmpSalaryAssignment, Long>, JpaSpecificationExecutor<EmpSalaryAssignment> {

    Optional<EmpSalaryAssignment> findFirstByEmployee_EmpNoAndEffectiveToIsNull(String empNo);

    Optional<EmpSalaryAssignment> findFirstByEmployee_EmpNoAndStatusAndEffectiveToIsNull(String empNo, String status);

    List<EmpSalaryAssignment> findByEmployee_EmpNoInAndStatusAndEffectiveToIsNull(List<String> empNos, String status);

    List<EmpSalaryAssignment> findByEmployee_EmpNoOrderByEffectiveDateDesc(String empNo);

    /**
     * Wage history for the personal-file report's WAGES HISTORY sheet.
     *
     * <p>Status-filtered on purpose. {@link #findByEmployee_EmpNoOrderByEffectiveDateDesc}
     * returns every row regardless of status, so a PENDING_APPROVAL or REJECTED salary
     * proposal would print as fact on a sheet the employee and manager physically sign —
     * and would also feed the wage figure on the appointment letter.
     *
     * <p>The whitelist is "was paid, or is being paid": ACTIVE (in force), REVISED and
     * INACTIVE (superseded, but genuinely paid at the time). Anything awaiting approval or
     * rejected never took effect and must not appear.
     */
    @Query("""
           SELECT a FROM EmpSalaryAssignment a
           WHERE a.employee.empNo = :empNo
             AND a.status IN ('ACTIVE', 'REVISED', 'INACTIVE')
           ORDER BY a.effectiveDate DESC
           """)
    List<EmpSalaryAssignment> findWageHistoryForReport(@Param("empNo") String empNo);

    Page<EmpSalaryAssignment> findByEmployee_EmpNo(String empNo, Pageable pageable);

    boolean existsByEmployee_EmpNoAndEffectiveToIsNull(String empNo);
    
    boolean existsByEmployee_EmpNoAndStatusInAndEffectiveToIsNull(String empNo, List<String> statuses);
}
