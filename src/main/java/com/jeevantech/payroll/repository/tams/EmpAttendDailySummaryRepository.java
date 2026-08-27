package com.jeevantech.payroll.repository.tams;

import com.jeevantech.payroll.entity.tams.EmpAttendDailySummary;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

@Repository
public interface EmpAttendDailySummaryRepository extends JpaRepository<EmpAttendDailySummary, Long>, JpaSpecificationExecutor<EmpAttendDailySummary> {

    Optional<EmpAttendDailySummary> findByEmployeeEmpNoAndAttendDate(String empNo, LocalDate attendDate);

    List<EmpAttendDailySummary> findByEmployeeEmpNoOrderByAttendDateDesc(String empNo);

    @EntityGraph(attributePaths = {"employee", "branch", "shift", "punches"})
    @Query("SELECT s FROM EmpAttendDailySummary s WHERE s.employee.empNo = :empNo AND " +
           "s.attendDate BETWEEN :startDate AND :endDate ORDER BY s.attendDate ASC")
    List<EmpAttendDailySummary> findByEmployeeAndDateRange(
            @Param("empNo") String empNo,
            @Param("startDate") LocalDate startDate,
            @Param("endDate") LocalDate endDate);

    @Query("SELECT s FROM EmpAttendDailySummary s WHERE s.attendDate BETWEEN :startDate AND :endDate ORDER BY s.employee.empNo ASC, s.attendDate ASC")
    List<EmpAttendDailySummary> findAllByDateRange(
            @Param("startDate") LocalDate startDate,
            @Param("endDate") LocalDate endDate);

    @Query("SELECT s FROM EmpAttendDailySummary s WHERE s.employee.empNo IN :empNos AND s.attendDate BETWEEN :startDate AND :endDate ORDER BY s.employee.empNo ASC, s.attendDate ASC")
    List<EmpAttendDailySummary> findByEmployeeInAndDateRange(
            @Param("empNos") List<String> empNos,
            @Param("startDate") LocalDate startDate,
            @Param("endDate") LocalDate endDate);

    @Query("SELECT s FROM EmpAttendDailySummary s WHERE s.branch.branchId = :branchId AND " +
           "s.attendDate = :date ORDER BY s.employee.empNo ASC")
    List<EmpAttendDailySummary> findByBranchAndDate(@Param("branchId") Integer branchId, @Param("date") LocalDate date);

    @EntityGraph(attributePaths = {"employee", "branch", "shift", "punches"})
    @Query("SELECT s FROM EmpAttendDailySummary s WHERE s.employee.empNo = :empNo AND " +
           "YEAR(s.attendDate) = :year AND MONTH(s.attendDate) = :month ORDER BY s.attendDate ASC")
    List<EmpAttendDailySummary> findByEmployeeAndMonth(
            @Param("empNo") String empNo,
            @Param("year") Integer year,
            @Param("month") Integer month);

    @Query("SELECT s FROM EmpAttendDailySummary s WHERE s.employee.empNo IN :empNos AND " +
           "YEAR(s.attendDate) = :year AND MONTH(s.attendDate) = :month ORDER BY s.attendDate ASC")
    List<EmpAttendDailySummary> findByEmployeeInAndMonth(
            @Param("empNos") List<String> empNos,
            @Param("year") Integer year,
            @Param("month") Integer month);

    @Query("SELECT COUNT(s) FROM EmpAttendDailySummary s WHERE s.employee.empNo = :empNo AND " +
           "s.attendDate BETWEEN :startDate AND :endDate AND s.status = :status")
    Long countByEmployeeAndDateRangeAndStatus(
            @Param("empNo") String empNo,
            @Param("startDate") LocalDate startDate,
            @Param("endDate") LocalDate endDate,
            @Param("status") String status);

    @Query("SELECT s FROM EmpAttendDailySummary s WHERE s.employee.empNo = :empNo AND " +
           "s.status = 'PRESENT' AND s.attendDate BETWEEN :startDate AND :endDate")
    List<EmpAttendDailySummary> findPresentDaysByEmployeeAndDateRange(
            @Param("empNo") String empNo,
            @Param("startDate") LocalDate startDate,
            @Param("endDate") LocalDate endDate);

    // ── Attendance register report ────────────────────────────────────────────────────────────────
    //
    // The register is a month × employee grid. For the whole company that is ~595 employees × 31
    // days ≈ 18,000 rows. Loading EmpAttendDailySummary ENTITIES for that would drag the lazy
    // employee association behind every row, and at ~49ms round-trip latency to staging the
    // per-row queries alone would take minutes.
    //
    // These are flat projections instead: exactly the columns the report prints, one query, no
    // entities, no lazy loading. Ordering is done in SQL so the service can group by employee in a
    // single pass without sorting 18,000 rows in memory.

    /** Register cells for named employees. Columns: empNo, date, status, firstIn, lastOut, hours, otMins, permMins, onDutyMins. */
    @Query("""
            SELECT e.empNo, s.attendDate, s.status, s.firstInTime, s.lastOutTime,
                   s.totalWorkHours, s.overtimeMins, s.permissionMins, s.onDutyMins
            FROM EmpAttendDailySummary s JOIN s.employee e
            WHERE e.empNo IN :empNos AND s.attendDate BETWEEN :fromDate AND :toDate
            ORDER BY e.empNo, s.attendDate
            """)
    List<Object[]> findRegisterCellsForEmployees(@Param("empNos") List<String> empNos,
                                                 @Param("fromDate") LocalDate fromDate,
                                                 @Param("toDate") LocalDate toDate);

    /** Register cells for every employee with attendance in the window. Same column order. */
    @Query("""
            SELECT e.empNo, s.attendDate, s.status, s.firstInTime, s.lastOutTime,
                   s.totalWorkHours, s.overtimeMins, s.permissionMins, s.onDutyMins
            FROM EmpAttendDailySummary s JOIN s.employee e
            WHERE s.attendDate BETWEEN :fromDate AND :toDate
            ORDER BY e.empNo, s.attendDate
            """)
    List<Object[]> findRegisterCellsForAll(@Param("fromDate") LocalDate fromDate,
                                           @Param("toDate") LocalDate toDate);

}
