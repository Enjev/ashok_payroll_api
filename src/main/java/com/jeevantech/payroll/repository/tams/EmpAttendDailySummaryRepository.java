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

    @EntityGraph(attributePaths = {"employee", "employee.jobDetail", "employee.jobDetail.branch", "employee.jobDetail.division", "employee.jobDetail.department", "employee.jobDetail.designation", "employee.jobDetail.category", "employee.fitnessDetail", "employee.benefitDetail", "branch", "shift", "punches"})
    @Query("SELECT s FROM EmpAttendDailySummary s WHERE s.employee.empNo = :empNo AND " +
           "s.attendDate BETWEEN :startDate AND :endDate ORDER BY s.attendDate ASC")
    List<EmpAttendDailySummary> findByEmployeeAndDateRange(
            @Param("empNo") String empNo,
            @Param("startDate") LocalDate startDate,
            @Param("endDate") LocalDate endDate);

    @EntityGraph(attributePaths = {"employee", "employee.jobDetail", "employee.jobDetail.branch", "employee.jobDetail.division", "employee.jobDetail.department", "employee.jobDetail.designation", "employee.jobDetail.category", "employee.fitnessDetail", "employee.benefitDetail", "branch", "shift", "punches"})
    @Query("SELECT s FROM EmpAttendDailySummary s WHERE s.attendDate BETWEEN :startDate AND :endDate ORDER BY s.employee.empNo ASC, s.attendDate ASC")
    List<EmpAttendDailySummary> findAllByDateRange(
            @Param("startDate") LocalDate startDate,
            @Param("endDate") LocalDate endDate);

    @EntityGraph(attributePaths = {"employee", "employee.jobDetail", "employee.jobDetail.branch", "employee.jobDetail.division", "employee.jobDetail.department", "employee.jobDetail.designation", "employee.jobDetail.category", "employee.fitnessDetail", "employee.benefitDetail", "branch", "shift", "punches"})
    @Query("SELECT s FROM EmpAttendDailySummary s WHERE s.employee.empNo IN :empNos AND s.attendDate BETWEEN :startDate AND :endDate ORDER BY s.employee.empNo ASC, s.attendDate ASC")
    List<EmpAttendDailySummary> findByEmployeeInAndDateRange(
            @Param("empNos") List<String> empNos,
            @Param("startDate") LocalDate startDate,
            @Param("endDate") LocalDate endDate);

    @EntityGraph(attributePaths = {"employee", "employee.jobDetail", "employee.jobDetail.branch", "employee.jobDetail.division", "employee.jobDetail.department", "employee.jobDetail.designation", "employee.jobDetail.category", "employee.fitnessDetail", "employee.benefitDetail", "branch", "shift", "punches"})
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
     * Absenteeism / Exception Report fetch.
     * Eager-loads salaryCategory (separate FK on EmpJobDetail) which the generic
     * findAllByDateRange does not include.
     */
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
}
