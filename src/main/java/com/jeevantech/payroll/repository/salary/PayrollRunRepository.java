package com.jeevantech.payroll.repository.salary;

import com.jeevantech.payroll.entity.salary.PayrollRun;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface PayrollRunRepository extends JpaRepository<PayrollRun, Long> {

    /**
     * @deprecated <b>Do not use.</b> {@code (pay_month, run_type)} is NOT unique ?" a month can have
     *             many attempts, and reverting keeps the old run rather than deleting it. Calling
     *             this once a month has been rerun throws
     *             {@code IncorrectResultSizeDataAccessException} and surfaces as HTTP 500.
     *
     *             <p>This was a hard defect: after one revert plus one rerun there were two rows for
     *             the month, so the NEXT attempt failed permanently ?" a month could be rerun exactly
     *             once. Use {@link #findActiveByPayMonthAndRunType} to find the live run, or
     *             {@link #findAttempts} for the history.</p>
     */
    @Deprecated
    Optional<PayrollRun> findByPayMonthAndRunType(String payMonth, String runType);

    List<PayrollRun> findByPayMonth(String payMonth);

    /** True if the employee has an entry in any run for the month that was not reverted or failed. */
    @Query("SELECT COUNT(e) > 0 FROM PayrollRunEntry e " +
           "WHERE e.payrollRun.payMonth = :payMonth AND e.employee.empNo = :empNo " +
           "AND e.payrollRun.status NOT IN ('REVERTED', 'FAILED')")
    boolean existsActiveEntryForEmployee(@Param("payMonth") String payMonth, @Param("empNo") String empNo);

    /**
     * The single ACTIVE run for a month and type, if there is one.
     *
     * <p>At most one can exist ?" the partial unique index {@code uq_payroll_run_active_month}
     * guarantees it at the database level, so this can safely return {@link Optional}. Reverted,
     * discarded and superseded attempts are excluded, which is what allows a month to be rerun
     * without limit.</p>
     */
    @Query("SELECT r FROM PayrollRun r "
         + "WHERE r.payMonth = :payMonth AND r.runType = :runType AND r.isActive = true")
    Optional<PayrollRun> findActiveByPayMonthAndRunType(@Param("payMonth") String payMonth,
                                                        @Param("runType") String runType);

    /** Every attempt for a month and type, newest first ?" the run history. */
    @Query("SELECT r FROM PayrollRun r "
         + "WHERE r.payMonth = :payMonth AND r.runType = :runType "
         + "ORDER BY r.attemptNo DESC")
    List<PayrollRun> findAttempts(@Param("payMonth") String payMonth, @Param("runType") String runType);

    /** The highest attempt number used for a month and type, or null when there is none yet. */
    @Query("SELECT MAX(r.attemptNo) FROM PayrollRun r "
         + "WHERE r.payMonth = :payMonth AND r.runType = :runType")
    Integer findMaxAttemptNo(@Param("payMonth") String payMonth, @Param("runType") String runType);

    @Query("SELECT DISTINCT r.payMonth FROM PayrollRun r WHERE r.isActive = true AND r.status = 'PUBLISHED' ORDER BY r.payMonth DESC")
    List<String> findDistinctPayMonths();
}