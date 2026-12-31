package com.jeevantech.payroll.repository.tams;

import com.jeevantech.payroll.entity.tams.EmpOvertime;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.util.List;

@Repository
public interface EmpOvertimeRepository extends JpaRepository<EmpOvertime, Long>, EmpOvertimeRepositoryCustom {

    @Query("SELECT o FROM EmpOvertime o " +
           "LEFT JOIN FETCH o.employee " +
           "LEFT JOIN FETCH o.branch " +
           "LEFT JOIN FETCH o.approver " +
           "WHERE o.employee.empNo = :empNo " +
           "ORDER BY o.overtimeDate DESC")
    List<EmpOvertime> findByEmployeeEmpNoOrderByOvertimeDateDesc(@Param("empNo") String empNo);

    @Query("SELECT o FROM EmpOvertime o " +
           "LEFT JOIN FETCH o.employee " +
           "LEFT JOIN FETCH o.branch " +
           "LEFT JOIN FETCH o.approver " +
           "WHERE o.employee.empNo = :empNo AND o.status = :status " +
           "ORDER BY o.overtimeDate DESC")
    List<EmpOvertime> findByEmployeeEmpNoAndStatus(@Param("empNo") String empNo, @Param("status") String status);

    @Query("SELECT o FROM EmpOvertime o " +
           "LEFT JOIN FETCH o.employee " +
           "LEFT JOIN FETCH o.branch " +
           "LEFT JOIN FETCH o.approver " +
           "WHERE o.employee.empNo = :empNo AND " +
           "o.overtimeDate BETWEEN :startDate AND :endDate " +
           "ORDER BY o.overtimeDate DESC")
    List<EmpOvertime> findByEmployeeAndDateRange(
            @Param("empNo") String empNo,
            @Param("startDate") LocalDate startDate,
            @Param("endDate") LocalDate endDate);

    @Query("SELECT o FROM EmpOvertime o " +
           "LEFT JOIN FETCH o.employee " +
           "LEFT JOIN FETCH o.branch " +
           "LEFT JOIN FETCH o.approver " +
           "WHERE o.branch.branchId = :branchId AND " +
           "o.status = :status " +
           "ORDER BY o.overtimeDate DESC")
    List<EmpOvertime> findByBranchAndStatus(@Param("branchId") Integer branchId, @Param("status") String status);

    /**
     * Requests this approver has to act on.
     *
     * Rows with no approver are included deliberately. An approver is resolved from the
     * employee's reporting manager with an HR_ADMIN fallback, and when neither exists the
     * request is saved unassigned — under a strict {@code o.approver.empNo = :approverEmpNo}
     * match those rows were invisible to every approver, so nobody could ever clear them.
     * Anyone holding OVERTIME:APPROVE can act on an unassigned request.
     */
    @Query("SELECT o FROM EmpOvertime o " +
           "LEFT JOIN FETCH o.employee e " +
           "LEFT JOIN FETCH e.jobDetail jd " +
           "LEFT JOIN FETCH jd.department " +
           "LEFT JOIN FETCH jd.division " +
           "LEFT JOIN FETCH jd.designation " +
           "LEFT JOIN FETCH jd.salaryCategory " +
           "LEFT JOIN FETCH jd.accommodation " +
           "LEFT JOIN FETCH o.dailySummary ds " +
           "LEFT JOIN FETCH ds.shift " +
           "LEFT JOIN FETCH o.branch " +
           "LEFT JOIN FETCH o.approver " +
           "WHERE (o.approver.empNo = :approverEmpNo OR o.approver IS NULL) AND " +
           "o.status = 'PENDING' " +
           "ORDER BY o.overtimeDate DESC")
    List<EmpOvertime> findPendingByApprover(@Param("approverEmpNo") String approverEmpNo);

    @Query("SELECT o FROM EmpOvertime o " +
           "LEFT JOIN FETCH o.employee e " +
           "LEFT JOIN FETCH e.jobDetail jd " +
           "LEFT JOIN FETCH jd.department " +
           "LEFT JOIN FETCH jd.division " +
           "LEFT JOIN FETCH jd.designation " +
           "LEFT JOIN FETCH jd.salaryCategory " +
           "LEFT JOIN FETCH jd.accommodation " +
           "LEFT JOIN FETCH o.dailySummary ds " +
           "LEFT JOIN FETCH ds.shift " +
           "LEFT JOIN FETCH o.branch " +
           "LEFT JOIN FETCH o.approver " +
           "WHERE o.approver.empNo = :approverEmpNo OR o.approver IS NULL " +
           "ORDER BY o.overtimeDate DESC")
    List<EmpOvertime> findAllByApprover(@Param("approverEmpNo") String approverEmpNo);

    /** Minutes of approved employee- or manually-raised overtime on one day. Correction overtime is excluded: it is gated separately. */
    @Query("SELECT COALESCE(SUM(o.otMinutes), 0) FROM EmpOvertime o " +
           "WHERE o.employee.empNo = :empNo AND o.overtimeDate = :overtimeDate " +
           "AND o.status = 'APPROVED' AND o.source = 'EMPLOYEE_REQUEST'")
    Long sumApprovedManualMinutes(@Param("empNo") String empNo, @Param("overtimeDate") LocalDate overtimeDate);

    /** The single work-management request for an employee-day ({@code uk_ot_work_emp_date}). */
    @Query("SELECT o FROM EmpOvertime o WHERE o.employee.empNo = :empNo AND o.overtimeDate = :overtimeDate " +
           "AND o.source = 'WORK_MANAGEMENT'")
    java.util.Optional<EmpOvertime> findWorkRequest(
            @Param("empNo") String empNo,
            @Param("overtimeDate") LocalDate overtimeDate);

    /** Approved work-management minutes as [empNo, date, minutes]. */
    @Query("SELECT o.employee.empNo, o.overtimeDate, o.otMinutes FROM EmpOvertime o WHERE o.employee.empNo IN :empNos " +
           "AND o.status = 'APPROVED' AND o.source = 'WORK_MANAGEMENT' AND o.overtimeDate BETWEEN :startDate AND :endDate")
    List<Object[]> findApprovedWorkMinutes(
            @Param("empNos") List<String> empNos,
            @Param("startDate") LocalDate startDate,
            @Param("endDate") LocalDate endDate);

    /** Employees with a request still waiting for approval on the day. */
    @Query("SELECT DISTINCT o.employee.empNo FROM EmpOvertime o WHERE o.status = 'PENDING' AND o.overtimeDate = :date")
    List<String> findPendingEmpNosByDate(@Param("date") LocalDate date);

    /**
     * Every pending request whoever it is assigned to, for someone who can see all overtime. The
     * assigned-approver queue above hides a request from anyone but its manager, yet approving one
     * is not limited to its manager, so an administrator could not find what they were able to act on.
     */
    @Query("SELECT o FROM EmpOvertime o " +
           "LEFT JOIN FETCH o.employee e " +
           "LEFT JOIN FETCH e.jobDetail jd " +
           "LEFT JOIN FETCH jd.department " +
           "LEFT JOIN FETCH jd.division " +
           "LEFT JOIN FETCH jd.designation " +
           "LEFT JOIN FETCH jd.salaryCategory " +
           "LEFT JOIN FETCH jd.accommodation " +
           "LEFT JOIN FETCH o.dailySummary ds " +
           "LEFT JOIN FETCH ds.shift " +
           "LEFT JOIN FETCH o.branch " +
           "LEFT JOIN FETCH o.approver " +
           "WHERE o.status = 'PENDING' " +
           "ORDER BY o.overtimeDate DESC")
    List<EmpOvertime> findAllPending();

    /** Every request from a date on, whoever it is assigned to — the history for someone who can see all overtime. */
    @Query("SELECT o FROM EmpOvertime o " +
           "LEFT JOIN FETCH o.employee e " +
           "LEFT JOIN FETCH e.jobDetail jd " +
           "LEFT JOIN FETCH jd.department " +
           "LEFT JOIN FETCH jd.division " +
           "LEFT JOIN FETCH jd.designation " +
           "LEFT JOIN FETCH jd.salaryCategory " +
           "LEFT JOIN FETCH jd.accommodation " +
           "LEFT JOIN FETCH o.dailySummary ds " +
           "LEFT JOIN FETCH ds.shift " +
           "LEFT JOIN FETCH o.branch " +
           "LEFT JOIN FETCH o.approver " +
           "WHERE o.overtimeDate >= :since " +
           "ORDER BY o.overtimeDate DESC")
    List<EmpOvertime> findAllSince(@Param("since") LocalDate since);

    @Query("SELECT o FROM EmpOvertime o " +
           "LEFT JOIN FETCH o.employee " +
           "LEFT JOIN FETCH o.branch " +
           "LEFT JOIN FETCH o.approver " +
           "WHERE o.overtimeId = :overtimeId")
    java.util.Optional<EmpOvertime> findByIdWithDetails(@Param("overtimeId") Long overtimeId);

    @Query("SELECT SUM(o.otMinutes) FROM EmpOvertime o WHERE o.employee.empNo = :empNo AND " +
           "o.status = 'APPROVED' AND o.overtimeDate BETWEEN :startDate AND :endDate")
    Integer sumApprovedOvertimeMinutes(
            @Param("empNo") String empNo,
            @Param("startDate") LocalDate startDate,
            @Param("endDate") LocalDate endDate);

    /**
     * Approved minutes per employee on one day. Work-management extra can cover the same time as a
     * request raised another way, so the larger of the two counts, not their sum.
     */
    @Query("SELECT o.employee.empNo, " +
           "CASE WHEN SUM(CASE WHEN o.source = 'WORK_MANAGEMENT' THEN o.otMinutes ELSE 0 END) " +
           "        > SUM(CASE WHEN o.source = 'WORK_MANAGEMENT' THEN 0 ELSE o.otMinutes END) " +
           "     THEN SUM(CASE WHEN o.source = 'WORK_MANAGEMENT' THEN o.otMinutes ELSE 0 END) " +
           "     ELSE SUM(CASE WHEN o.source = 'WORK_MANAGEMENT' THEN 0 ELSE o.otMinutes END) END " +
           "FROM EmpOvertime o WHERE o.status = 'APPROVED' AND o.overtimeDate = :date GROUP BY o.employee.empNo")
    List<Object[]> sumApprovedOvertimeMinutesByDate(@Param("date") LocalDate date);

    @Query("SELECT o.employee.empNo, SUM(o.otMinutes) FROM EmpOvertime o WHERE o.employee.empNo IN :empNos AND " +
           "o.status = 'APPROVED' AND o.overtimeDate BETWEEN :startDate AND :endDate GROUP BY o.employee.empNo")
    List<Object[]> sumApprovedOvertimeMinutesByEmpNos(
            @Param("empNos") List<String> empNos,
            @Param("startDate") LocalDate startDate,
            @Param("endDate") LocalDate endDate);

    /**
     * The single correction-sourced request for an employee-day, if one has been raised.
     * Matches the {@code uk_ot_correction_emp_date} partial unique index: one row per
     * employee-day however many staging flags that day carries.
     */
    @Query("SELECT o FROM EmpOvertime o " +
           "LEFT JOIN FETCH o.employee " +
           "LEFT JOIN FETCH o.branch " +
           "LEFT JOIN FETCH o.approver " +
           "WHERE o.employee.empNo = :empNo AND o.overtimeDate = :overtimeDate " +
           "AND o.source = 'ATTENDANCE_CORRECTION'")
    java.util.Optional<EmpOvertime> findCorrectionRequest(
            @Param("empNo") String empNo,
            @Param("overtimeDate") LocalDate overtimeDate);

    /**
     * Every correction-sourced request in a date window, for showing OT approval status on the
     * correction page. Keyed on employee-day rather than decide_id: a day with several flags has
     * one shared request, and decide_id only records whichever flag raised it last.
     */
    @Query("SELECT o FROM EmpOvertime o " +
           "LEFT JOIN FETCH o.employee " +
           "WHERE o.source = 'ATTENDANCE_CORRECTION' " +
           "AND o.overtimeDate BETWEEN :startDate AND :endDate")
    List<EmpOvertime> findCorrectionRequestsInRange(
            @Param("startDate") LocalDate startDate,
            @Param("endDate") LocalDate endDate);
}
