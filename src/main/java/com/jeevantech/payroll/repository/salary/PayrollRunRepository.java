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
     *             once. Use {@link #findLiveRunMembership} to find the live runs, or
     *             {@link #findAttempts} for the history.</p>
     */
    @Deprecated
    Optional<PayrollRun> findByPayMonthAndRunType(String payMonth, String runType);

    List<PayrollRun> findByPayMonth(String payMonth);

    /** True if the employee has an entry in any run for the month that was not reverted or failed. */
    @Query("SELECT COUNT(e) > 0 FROM PayrollRunEntry e " +
           "WHERE e.payrollRun.payMonth = :payMonth AND e.employee.empNo = :empNo " +
           "AND e.payrollRun.status NOT IN ('REVERTED', 'FAILED', 'DISCARDED')")
    boolean existsActiveEntryForEmployee(@Param("payMonth") String payMonth, @Param("empNo") String empNo);

    /**
     * Employees of the given list that already sit in a live run for the month, with the run they
     * are in. A month may have several active runs (batches); what must not happen is the same
     * employee being in two of them. Each row is {@code [empNo, runId, status]}.
     */
    @Query("SELECT e.employee.empNo, e.payrollRun.id, e.payrollRun.status FROM PayrollRunEntry e "
         + "WHERE e.payrollRun.payMonth = :payMonth AND e.payrollRun.isActive = true "
         + "AND e.payrollRun.status IN ('DRAFT', 'COMPUTED', 'APPROVED', 'PUBLISHING', 'PUBLISHED') "
         + "AND e.employee.empNo IN :empNos")
    List<Object[]> findLiveRunMembership(@Param("payMonth") String payMonth,
                                         @Param("empNos") List<String> empNos);

    /**
     * Employees sitting in a run that has not been published yet (draft, computed, approved), as
     * {@code [empNo, runId, status]}. They have no payslip, so they are "in a run", not "processed".
     */
    @Query("SELECT e.employee.empNo, e.payrollRun.id, e.payrollRun.status FROM PayrollRunEntry e "
         + "WHERE e.payrollRun.payMonth = :payMonth AND e.payrollRun.isActive = true "
         + "AND e.payrollRun.status IN ('DRAFT', 'COMPUTED', 'APPROVED', 'PUBLISHING')")
    List<Object[]> findUnpublishedRunMembership(@Param("payMonth") String payMonth);

    /** Every attempt for a month and type, newest first ?" the run history. */
    @Query("SELECT r FROM PayrollRun r "
         + "WHERE r.payMonth = :payMonth AND r.runType = :runType "
         + "ORDER BY r.attemptNo DESC")
    List<PayrollRun> findAttempts(@Param("payMonth") String payMonth, @Param("runType") String runType);

    /** The highest attempt number used for a month and type, or null when there is none yet. */
    @Query("SELECT MAX(r.attemptNo) FROM PayrollRun r "
         + "WHERE r.payMonth = :payMonth AND r.runType = :runType")
    Integer findMaxAttemptNo(@Param("payMonth") String payMonth, @Param("runType") String runType);

    /** The month of the earliest payroll run, or null before any run exists (the system's opening month). */
    @Query("SELECT MIN(r.payMonth) FROM PayrollRun r WHERE r.isActive = true")
    String findFirstPayMonth();

    @Query("SELECT DISTINCT r.payMonth FROM PayrollRun r WHERE r.isActive = true AND r.status = 'PUBLISHED' ORDER BY r.payMonth DESC")
    List<String> findDistinctPayMonths();
}