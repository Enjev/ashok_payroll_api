package com.jeevantech.payroll.repository.tams;

import com.jeevantech.payroll.entity.tams.EmpAttendDailySummary;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.Collection;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

@Repository
public interface EmpAttendDailySummaryRepository extends JpaRepository<EmpAttendDailySummary, Long>, JpaSpecificationExecutor<EmpAttendDailySummary> {

    /**
     * Days each employee was expected to work in the window — every day except weekly offs and
     * holidays. The denominator for "what share of their working days were irregular".
     */
    @Query("SELECT s.employee.empNo, COUNT(s) FROM EmpAttendDailySummary s " +
           "WHERE s.attendDate BETWEEN :startDate AND :endDate " +
           "AND s.status NOT IN ('WEEK_OFF', 'HOLIDAY') GROUP BY s.employee.empNo")
    List<Object[]> countWorkingDaysByEmployee(@Param("startDate") LocalDate startDate,
                                              @Param("endDate") LocalDate endDate);

    /**
     * Days an attendance record still flags as needing action, but that have no open (pending or
     * edited) correction. They block finalising the month and cannot be seen or acted on in Attendance
     * Correction. Columns: summaryId, empNo, attendDate, actionType, status, empName.
     */
    @Query("SELECT d.summaryId, d.employee.empNo, d.attendDate, d.actionType, d.status, d.employee.empName " +
           "FROM EmpAttendDailySummary d " +
           "WHERE d.requiresAction = true AND d.isResolved = false " +
           "AND d.attendDate BETWEEN :startDate AND :endDate " +
           "AND NOT EXISTS (SELECT 1 FROM EmpAttendDecideStaging s " +
           "                WHERE s.dailySummary.summaryId = d.summaryId AND s.decision IN ('PENDING', 'EDITED')) " +
           "ORDER BY d.attendDate, d.employee.empNo")
    List<Object[]> findFlaggedWithoutOpenCorrection(@Param("startDate") LocalDate startDate,
                                                    @Param("endDate") LocalDate endDate);

    Optional<EmpAttendDailySummary> findByEmployeeEmpNoAndAttendDate(String empNo, LocalDate attendDate);

    List<EmpAttendDailySummary> findByEmployeeEmpNoOrderByAttendDateDesc(String empNo);

    @EntityGraph(attributePaths = {"employee", "employee.jobDetail",
            "employee.jobDetail.division", "employee.jobDetail.department",
            "employee.jobDetail.salaryCategory", "employee.jobDetail.branch",
            "shift"})
    @Query("SELECT s FROM EmpAttendDailySummary s WHERE s.employee.empNo IN :empNos AND s.attendDate BETWEEN :startDate AND :endDate " +
           "AND s.status IN :statuses ORDER BY s.employee.empNo ASC, s.attendDate ASC")
    List<EmpAttendDailySummary> findByEmpNosAndDateRangeAndStatuses(
            @Param("empNos") Collection<String> empNos,
            @Param("startDate") LocalDate startDate,
            @Param("endDate") LocalDate endDate,
            @Param("statuses") List<String> statuses);

    /**
     * One day's summaries with only what headcount dashboards read (employee, division, department,
     * branch, shift). Skips punches, fitness and benefit details that findAllByDateRange loads.
     */
    @EntityGraph(attributePaths = {"employee", "employee.jobDetail", "employee.jobDetail.division",
            "employee.jobDetail.department", "employee.jobDetail.salaryCategory", "branch", "shift"})
    @Query("SELECT s FROM EmpAttendDailySummary s WHERE s.attendDate BETWEEN :startDate AND :endDate")
    List<EmpAttendDailySummary> findAllByDateRangeLight(
            @Param("startDate") LocalDate startDate,
            @Param("endDate") LocalDate endDate);

    @EntityGraph(attributePaths = {"employee", "employee.jobDetail", "employee.jobDetail.branch", "employee.jobDetail.division", "employee.jobDetail.department", "employee.jobDetail.designation", "employee.jobDetail.category", "branch", "shift", "punches"})
    @Query("SELECT s FROM EmpAttendDailySummary s WHERE s.employee.empNo = :empNo AND " +
           "s.attendDate BETWEEN :startDate AND :endDate ORDER BY s.attendDate ASC")
    List<EmpAttendDailySummary> findByEmployeeAndDateRange(
            @Param("empNo") String empNo,
            @Param("startDate") LocalDate startDate,
            @Param("endDate") LocalDate endDate);

    /**
     * Every employee's summaries in a range, to-one relations only.
     *
     * <p>{@code punches} is deliberately NOT in the graph. Join-fetching a collection next to eight
     * to-one joins multiplied every summary row by its punch count, and over a month for the whole
     * workforce that made this call take about 6 seconds at p95. Punches load lazily instead, in
     * batches (hibernate.default_batch_fetch_size), so callers must read them inside their
     * transaction.</p>
     */
    @EntityGraph(attributePaths = {"employee", "employee.jobDetail", "employee.jobDetail.branch", "employee.jobDetail.division", "employee.jobDetail.department", "employee.jobDetail.designation", "employee.jobDetail.category", "employee.jobDetail.salaryCategory", "branch", "shift"})
    @Query("SELECT s FROM EmpAttendDailySummary s WHERE s.attendDate BETWEEN :startDate AND :endDate ORDER BY s.employee.empNo ASC, s.attendDate ASC")
    List<EmpAttendDailySummary> findAllByDateRange(
            @Param("startDate") LocalDate startDate,
            @Param("endDate") LocalDate endDate);

    /**
     * Fills {@code punches} for the summaries already loaded by {@link #findAllByDateRange} in the
     * same transaction. One query, where batched lazy loading ran a couple of hundred.
     */
    @Query("SELECT s FROM EmpAttendDailySummary s LEFT JOIN FETCH s.punches p LEFT JOIN FETCH p.shift "
         + "WHERE s.attendDate BETWEEN :startDate AND :endDate ORDER BY p.punchTime")
    List<EmpAttendDailySummary> loadPunchesByDateRange(
            @Param("startDate") LocalDate startDate,
            @Param("endDate") LocalDate endDate);

    @EntityGraph(attributePaths = {"employee", "employee.jobDetail", "employee.jobDetail.branch", "employee.jobDetail.division", "employee.jobDetail.department", "employee.jobDetail.designation", "employee.jobDetail.category", "branch", "shift", "punches"})
    @Query("SELECT s FROM EmpAttendDailySummary s WHERE s.employee.empNo IN :empNos AND s.attendDate BETWEEN :startDate AND :endDate ORDER BY s.employee.empNo ASC, s.attendDate ASC")
    List<EmpAttendDailySummary> findByEmployeeInAndDateRange(
            @Param("empNos") List<String> empNos,
            @Param("startDate") LocalDate startDate,
            @Param("endDate") LocalDate endDate);

    @EntityGraph(attributePaths = {"employee", "employee.jobDetail", "employee.jobDetail.branch", "employee.jobDetail.division", "employee.jobDetail.department", "employee.jobDetail.designation", "employee.jobDetail.category", "branch", "shift", "punches"})
    @Query("SELECT s FROM EmpAttendDailySummary s WHERE s.branch.branchId = :branchId AND " +
           "s.attendDate = :date ORDER BY s.employee.empNo ASC")
    List<EmpAttendDailySummary> findByBranchAndDate(@Param("branchId") Integer branchId, @Param("date") LocalDate date);

    @EntityGraph(attributePaths = {"employee", "branch", "shift"})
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

    /**
     * Work Validation Report — All attendance records within a date range.
     * Fetches PRESENT and HALF_DAY employees (active workers) with their shift.
     * ABSENT employees are excluded by default; filtered in service if needed.
     */
    @EntityGraph(attributePaths = {"employee", "employee.jobDetail",
            "employee.jobDetail.division", "employee.jobDetail.department",
            "employee.jobDetail.salaryCategory", "employee.jobDetail.branch",
            "shift"})
    @Query("SELECT s FROM EmpAttendDailySummary s WHERE s.attendDate BETWEEN :startDate AND :endDate " +
           "AND s.status IN :statuses ORDER BY s.employee.empNo ASC, s.attendDate ASC")
    List<EmpAttendDailySummary> findByDateRangeAndStatuses(
            @Param("startDate") LocalDate startDate,
            @Param("endDate") LocalDate endDate,
            @Param("statuses") List<String> statuses);

    @Query("SELECT s.employee.empNo, s.attendDate, s.status, s.firstInTime, s.lastOutTime, s.totalWorkHours, s.overtimeMins, s.permissionMins, s.onDutyMins " +
           "FROM EmpAttendDailySummary s WHERE s.attendDate BETWEEN :startDate AND :endDate")
    List<Object[]> findRegisterCellsForAll(
            @Param("startDate") LocalDate startDate,
            @Param("endDate") LocalDate endDate);

    @Query("SELECT s.employee.empNo, s.attendDate, s.status, s.firstInTime, s.lastOutTime, s.totalWorkHours, s.overtimeMins, s.permissionMins, s.onDutyMins " +
           "FROM EmpAttendDailySummary s WHERE s.employee.empNo IN :empNos AND s.attendDate BETWEEN :startDate AND :endDate")
    List<Object[]> findRegisterCellsForEmployees(
            @Param("empNos") List<String> empNos,
            @Param("startDate") LocalDate startDate,
            @Param("endDate") LocalDate endDate);

    /**
     * Punched days in a range, as scalars, for the shift-inference comparison.
     *
     * <p>A projection rather than entities on purpose. The comparison reads a whole month at a
     * time and needs each day's shift thresholds; loading entities would either lazy-load
     * {@code s.shift} once per row or drag {@code EmpMaster} and its own relations along with it.
     * Selecting the columns directly is one round-trip and cannot N+1.
     *
     * <p>Only days with at least one punch are returned: a day with no punch has nothing to match
     * a shift against, so it can neither agree nor disagree with the matcher.
     *
     * <p>returns: empNo, attendDate, status, firstInTime, lastOutTime, permissionMins, onDutyMins,
     * shiftId, workDurationMins, breakDurationMins, graceInTime, graceOutTime, isNextDay,
     * isLateEntry, isEarlyExit, overtimeMins, rosteredShiftId
     */
    @Query("SELECT s.employee.empNo, s.attendDate, s.status, s.firstInTime, s.lastOutTime, " +
           "s.permissionMins, s.onDutyMins, " +
           "sh.shiftId, sh.workDurationMins, sh.breakDurationMins, sh.graceInTime, sh.graceOutTime, sh.isNextDay, " +
           "s.isLateEntry, s.isEarlyExit, s.overtimeMins, s.rosteredShiftId " +
           "FROM EmpAttendDailySummary s LEFT JOIN s.shift sh " +
           "WHERE s.attendDate BETWEEN :startDate AND :endDate " +
           "AND (s.firstInTime IS NOT NULL OR s.lastOutTime IS NOT NULL) " +
           "AND (s.isManualOverride IS NULL OR s.isManualOverride = false) " +
           "ORDER BY s.employee.empNo ASC, s.attendDate ASC")
    List<Object[]> findPunchedDaysForShiftComparison(
            @Param("startDate") LocalDate startDate,
            @Param("endDate") LocalDate endDate);
    /**
     * Absenteeism / Exception Report — Step 2 of the two-step optimized fetch.
     *
     * <p>Selects only the scalar columns that {@link com.jeevantech.payroll.service.report.impl.AbsenteeismReportServiceImpl}
     * actually reads.  Uses an {@code IN (:empNos)} clause so Hibernate issues a
     * single parameterised SELECT rather than N per-employee queries.
     *
     * <p>Projection order (0-based index → field name):
     * <pre>
     *  0  empNo           (String)
     *  1  empName         (String)
     *  2  attendDate      (LocalDate)
     *  3  status          (String)
     *  4  isLateEntry     (Boolean)
     *  5  isEarlyExit     (Boolean)
     *  6  firstInTime     (LocalTime)
     *  7  lastOutTime     (LocalTime)
     *  8  shiftId         (Integer)  — may be null
     *  9  shiftName       (String)   — may be null
     * 10  shiftStartTime  (LocalTime)— may be null
     * 11  shiftEndTime    (LocalTime)— may be null
     * 12  earlyInMins     (Integer)  — may be null
     * 13  lateOutMins     (Integer)  — may be null
     * 14  branchName      (String)
     * 15  categoryName    (String)   — salary category, may be null
     * 16  divisionName    (String)   — may be null
     * 17  departmentName  (String)   — may be null
     * 18  designationName (String)   — may be null
     * </pre>
     */
    @Query("SELECT " +
           "  s.employee.empNo, " +
           "  s.employee.empName, " +
           "  s.attendDate, " +
           "  s.status, " +
           "  s.isLateEntry, " +
           "  s.isEarlyExit, " +
           "  s.firstInTime, " +
           "  s.lastOutTime, " +
           "  sh.shiftId, " +
           "  sh.shiftName, " +
           "  sh.startTime, " +
           "  sh.endTime, " +
           "  sh.earlyInMins, " +
           "  sh.lateOutMins, " +
           "  b.branchName, " +
           "  sc.categoryName, " +
           "  jd.division.lookupValue, " +
           "  jd.department.lookupValue, " +
           "  jd.designation.lookupValue " +
           "FROM EmpAttendDailySummary s " +
           "LEFT JOIN s.shift sh " +
           "LEFT JOIN s.branch b " +
           "LEFT JOIN s.employee.jobDetail jd " +
           "LEFT JOIN jd.salaryCategory sc " +
           "WHERE s.employee.empNo IN :empNos " +
           "AND   s.attendDate BETWEEN :startDate AND :endDate " +
           "AND   (:shiftId IS NULL OR sh.shiftId = :shiftId) " +
           "ORDER BY s.employee.empNo ASC, s.attendDate ASC")
    List<Object[]> findReportRowsByEmpNosAndDateRange(
            @Param("empNos")     List<String>  empNos,
            @Param("startDate")  LocalDate     startDate,
            @Param("endDate")    LocalDate     endDate,
            @Param("shiftId")    Integer       shiftId);

    /**
     * @deprecated Replaced by the two-step optimised fetch:
     *   {@link com.jeevantech.payroll.repository.employee.EmpJobDetailRepository#findQualifyingEmpNos} +
     *   {@link #findReportRowsByEmpNosAndDateRange}.
     *   Kept so no other call-site breaks until they are migrated.
     */
    @Deprecated
    @EntityGraph(attributePaths = {
            "employee", "employee.jobDetail",
            "employee.jobDetail.division",
            "employee.jobDetail.department",
            "employee.jobDetail.designation",
            "employee.jobDetail.salaryCategory",
            "branch", "shift"})
    @Query("SELECT s FROM EmpAttendDailySummary s " +
           "WHERE s.attendDate BETWEEN :startDate AND :endDate " +
           "AND (:branchId IS NULL OR s.branch.branchId = :branchId) " +
           "AND (:divisionId IS NULL OR s.employee.jobDetail.division.lookupId = :divisionId) " +
           "AND (:departmentId IS NULL OR s.employee.jobDetail.department.lookupId = :departmentId) " +
           "AND (:designationId IS NULL OR s.employee.jobDetail.designation.lookupId = :designationId) " +
           "AND (:categoryId IS NULL OR s.employee.jobDetail.salaryCategory.id = :categoryId) " +
           "AND (:shiftId IS NULL OR s.shift.shiftId = :shiftId) " +
           "ORDER BY s.employee.empNo ASC, s.attendDate ASC")
    List<EmpAttendDailySummary> findAllByDateRangeForReport(
            @Param("startDate") LocalDate startDate,
            @Param("endDate") LocalDate endDate,
            @Param("branchId") Integer branchId,
            @Param("divisionId") Integer divisionId,
            @Param("departmentId") Integer departmentId,
            @Param("designationId") Integer designationId,
            @Param("categoryId") Integer categoryId,
            @Param("shiftId") Integer shiftId);

    /**
     * Days per status for each employee, from their date of joining to {@code asOf}:
     * {@code [empNo, status, count]}. Without a date of joining, every recorded day counts.
     */
    @Query("SELECT e.empNo, s.status, COUNT(s) FROM EmpAttendDailySummary s " +
           "JOIN s.employee e LEFT JOIN e.jobDetail j " +
           "WHERE e.empNo IN :empNos AND s.attendDate <= :asOf " +
           "AND (j.dateOfJoining IS NULL OR s.attendDate >= j.dateOfJoining) " +
           "GROUP BY e.empNo, s.status")
    List<Object[]> countDaysByStatusSinceJoining(@Param("empNos") List<String> empNos,
                                                 @Param("asOf") LocalDate asOf);
}
