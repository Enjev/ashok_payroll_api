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
}

