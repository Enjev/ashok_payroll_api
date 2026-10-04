package com.jeevantech.payroll.repository.tams;

import com.jeevantech.payroll.entity.tams.EmpAttendMonthlySummary;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface EmpAttendMonthlySummaryRepository extends JpaRepository<EmpAttendMonthlySummary, Long> {

    // ── Single-employee lookups ───────────────────────────────────────────

    Optional<EmpAttendMonthlySummary> findByEmployee_EmpNoAndSummaryYearAndSummaryMonth(
            String empNo, Integer year, Integer month);

    List<EmpAttendMonthlySummary> findByEmployee_EmpNoAndSummaryYearOrderBySummaryMonthAsc(
            String empNo, Integer year);

    @Query("""
            SELECT m FROM EmpAttendMonthlySummary m
            JOIN FETCH m.employee e
            WHERE m.summaryYear = :year
            """)
    List<EmpAttendMonthlySummary> findBySummaryYear(@Param("year") Integer year);

    // ── Month-wide lookups ────────────────────────────────────────────────

    /**
     * Fetch ALL monthly summaries for a given year/month.
     * JOIN FETCH prevents N+1 on employee and branch associations.
     */
    @Query("""
            SELECT m FROM EmpAttendMonthlySummary m
            JOIN FETCH m.employee e
            JOIN FETCH m.branch b
            LEFT JOIN FETCH e.jobDetail j
            LEFT JOIN FETCH j.division div
            LEFT JOIN FETCH j.department dept
            LEFT JOIN FETCH j.designation desg
            LEFT JOIN FETCH j.salaryCategory scat
            LEFT JOIN FETCH j.accommodation accom
            WHERE m.summaryYear = :year
              AND m.summaryMonth = :month
            ORDER BY e.empNo ASC
            """)
    List<EmpAttendMonthlySummary> findByYearAndMonth(
            @Param("year") Integer year,
            @Param("month") Integer month);

    /**
     * Fetch only FINALIZED monthly summaries for a given year/month.
     * Used by the payroll engine gate check.
     */
    @Query("""
            SELECT m FROM EmpAttendMonthlySummary m
            JOIN FETCH m.employee e
            JOIN FETCH m.branch b
            LEFT JOIN FETCH e.jobDetail j
            LEFT JOIN FETCH j.division div
            LEFT JOIN FETCH j.department dept
            LEFT JOIN FETCH j.designation desg
            LEFT JOIN FETCH j.salaryCategory scat
            LEFT JOIN FETCH j.accommodation accom
            WHERE m.summaryYear = :year
              AND m.summaryMonth = :month
              AND m.status = 'FINALIZED'
            ORDER BY e.empNo ASC
            """)
    List<EmpAttendMonthlySummary> findFinalizedByYearAndMonth(
            @Param("year") Integer year,
            @Param("month") Integer month);

    /**
     * Bulk fetch by empNos + year/month in a single query.
     * JOIN FETCH on employee and branch prevents N+1 when iterating results in the salary context builder.
     */
    @Query("""
            SELECT m FROM EmpAttendMonthlySummary m
            JOIN FETCH m.employee e
            JOIN FETCH m.branch b
            WHERE e.empNo IN :empNos
              AND m.summaryYear = :year
              AND m.summaryMonth = :month
            ORDER BY e.empNo ASC
            """)
    List<EmpAttendMonthlySummary> findByEmployeeEmpNoInAndYearAndMonth(
            @Param("empNos") List<String> empNos,
            @Param("year") Integer year,
            @Param("month") Integer month);

    /**
     * Bulk fetch only FINALIZED records for a specific set of employees.
     * Used by the payroll engine to load the salary context in a single round-trip.
     */
    /**
     * Employee numbers whose attendance for the month IS finalized — a projection.
     *
     * <p>The eligibility check only needs to know <em>who</em> is ready, not their summaries, and
     * materialising the summary graph (each row JOIN FETCHes employee and branch) for hundreds of
     * employees is what made that check unusably slow.</p>
     */
    @Query("SELECT m.employee.empNo FROM EmpAttendMonthlySummary m "
         + "WHERE m.employee.empNo IN :empNos "
         + "  AND m.summaryYear = :year AND m.summaryMonth = :month "
         + "  AND m.status = 'FINALIZED'")
    List<String> findFinalizedEmpNos(@Param("empNos") List<String> empNos,
                                     @Param("year") int year,
                                     @Param("month") int month);

    @Query("""
            SELECT m FROM EmpAttendMonthlySummary m
            JOIN FETCH m.employee e
            JOIN FETCH m.branch b
            WHERE e.empNo IN :empNos
              AND m.summaryYear = :year
              AND m.summaryMonth = :month
              AND m.status = 'FINALIZED'
            ORDER BY e.empNo ASC
            """)
    List<EmpAttendMonthlySummary> findFinalizedByEmployeeEmpNoInAndYearAndMonth(
            @Param("empNos") List<String> empNos,
            @Param("year") Integer year,
            @Param("month") Integer month);

    // ── Unresolved-action guard ───────────────────────────────────────────

    /**
     * Count daily summaries that still have unresolved action-required flags
     * for a given employee in a given month.
     * Used to block finalization when anomalies are pending.
     */
    @Query("""
            SELECT COUNT(d)
            FROM EmpAttendDailySummary d
            WHERE d.employee.empNo = :empNo
              AND EXTRACT(YEAR  FROM d.attendDate) = :year
              AND EXTRACT(MONTH FROM d.attendDate) = :month
              AND d.requiresAction = true
              AND d.isResolved = false
            """)
    long countUnresolvedActionsForEmployee(
            @Param("empNo") String empNo,
            @Param("year") int year,
            @Param("month") int month);

    /**
     * For a whole month: returns empNos that still have unresolved action-required flags.
     * Used by bulk-finalize to report which employees are blocking finalization.
     */
    @Query("""
            SELECT DISTINCT d.employee.empNo
            FROM EmpAttendDailySummary d
            WHERE EXTRACT(YEAR  FROM d.attendDate) = :year
              AND EXTRACT(MONTH FROM d.attendDate) = :month
              AND d.requiresAction = true
              AND d.isResolved = false
            """)
    List<String> findEmpNosWithUnresolvedActions(
            @Param("year") int year,
            @Param("month") int month);
}
