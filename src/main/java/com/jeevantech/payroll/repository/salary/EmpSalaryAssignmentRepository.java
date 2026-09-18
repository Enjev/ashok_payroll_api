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

    @Query("SELECT s FROM EmpSalaryAssignment s JOIN FETCH s.employee e LEFT JOIN FETCH s.salaryCategory WHERE s.status = :status AND s.effectiveTo IS NULL")
    List<EmpSalaryAssignment> findByStatusAndEffectiveToIsNull(@Param("status") String status);

    /**
     * Bulk-load active assignments for a payroll run, <b>fully hydrated</b>.
     *
     * <p>{@code JOIN FETCH}es everything the salary engine reads: the employee, the salary category
     * (for its salary-type lookup), and each assignment variable with its master variable (for the
     * {@code pf} / {@code esi} flags that build the statutory bases).</p>
     *
     * <p><b>Why hydration matters here.</b> Those associations are {@code FetchType.LAZY}, so
     * touching them later requires an open Hibernate session. That makes the pre-fetched
     * {@code SalaryCalculationContext} a half-truth: it looks self-contained but silently issues a
     * query per employee for the category and per variable for the flags — reintroducing exactly the
     * N+1 the context exists to remove — and throws {@code LazyInitializationException} the moment
     * it is used outside a transaction. Fetching once, here, makes the context genuinely complete.</p>
     *
     * <p>{@code DISTINCT} is required because the collection joins multiply rows.</p>
     */
    /**
     * Employee numbers that HAVE an active assignment — a projection, for the eligibility check.
     * Avoids materialising the assignment graph just to count who is missing one.
     */
    @Query("SELECT a.employee.empNo FROM EmpSalaryAssignment a "
         + "WHERE a.employee.empNo IN :empNos AND a.status = :status AND a.effectiveTo IS NULL")
    List<String> findEmpNosWithActiveAssignment(@Param("empNos") List<String> empNos,
                                                @Param("status") String status);

    @Query("SELECT DISTINCT a FROM EmpSalaryAssignment a "
         + "JOIN FETCH a.employee e "
         + "LEFT JOIN FETCH a.salaryCategory c "
         + "LEFT JOIN FETCH a.variables v "
         + "LEFT JOIN FETCH v.variable mv "
         + "WHERE e.empNo IN :empNos AND a.status = :status AND a.effectiveTo IS NULL")
    List<EmpSalaryAssignment> findActiveForPayroll(@Param("empNos") List<String> empNos,
                                                   @Param("status") String status);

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
