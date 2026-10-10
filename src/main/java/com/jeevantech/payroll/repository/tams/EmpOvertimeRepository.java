package com.jeevantech.payroll.repository.tams;

import com.jeevantech.payroll.entity.tams.EmpOvertime;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.util.List;

@Repository
public interface EmpOvertimeRepository extends JpaRepository<EmpOvertime, Long> {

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

    /** Approved OT minutes per employee on one day; only APPROVED requests count. */
    @Query("SELECT o.employee.empNo, SUM(o.otMinutes) FROM EmpOvertime o WHERE " +
           "o.status = 'APPROVED' AND o.overtimeDate = :date GROUP BY o.employee.empNo")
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

    /**
     * Find overtime records with flexible filtering for reports
     * Supports optional filters: search (empName/empNo), status, divisionId, departmentId, designationId, branchId, date range
     */
    @Query(value = "SELECT o FROM EmpOvertime o " +
           "JOIN FETCH o.employee e " +
           "JOIN FETCH o.branch b " +
           "LEFT JOIN FETCH o.approver " +
           "LEFT JOIN FETCH e.jobDetail jd " +
           "LEFT JOIN FETCH jd.department dept " +
           "LEFT JOIN FETCH jd.division divn " +
           "LEFT JOIN FETCH jd.designation desig " +
           "WHERE (:search IS NULL OR :search = '' OR LOWER(e.empName) LIKE LOWER(CONCAT('%', :search, '%')) OR e.empNo LIKE CONCAT('%', :search, '%')) " +
           "AND (:status IS NULL OR :status = '' OR o.status = :status) " +
           "AND (:divisionId IS NULL OR (jd IS NOT NULL AND jd.division IS NOT NULL AND jd.division.lookupId = :divisionId)) " +
           "AND (:departmentId IS NULL OR (jd IS NOT NULL AND jd.department IS NOT NULL AND jd.department.lookupId = :departmentId)) " +
           "AND (:designationId IS NULL OR (jd IS NOT NULL AND jd.designation IS NOT NULL AND jd.designation.lookupId = :designationId)) " +
           "AND (:branchId IS NULL OR b.branchId = :branchId) " +
           "AND (CAST(:startDate AS date) IS NULL OR o.overtimeDate >= :startDate) " +
           "AND (CAST(:endDate AS date) IS NULL OR o.overtimeDate <= :endDate) " +
           "ORDER BY o.overtimeDate ASC, divn.lookupValue ASC, dept.lookupValue ASC, e.empNo ASC, o.overtimeId ASC",
           countQuery = "SELECT count(o) FROM EmpOvertime o " +
           "LEFT JOIN o.employee e " +
           "LEFT JOIN o.branch b " +
           "LEFT JOIN e.jobDetail jd " +
           "LEFT JOIN jd.department dept " +
           "LEFT JOIN jd.division divn " +
           "LEFT JOIN jd.designation desig " +
           "WHERE (:search IS NULL OR :search = '' OR LOWER(e.empName) LIKE LOWER(CONCAT('%', :search, '%')) OR e.empNo LIKE CONCAT('%', :search, '%')) " +
           "AND (:status IS NULL OR :status = '' OR o.status = :status) " +
           "AND (:divisionId IS NULL OR (jd IS NOT NULL AND jd.division IS NOT NULL AND jd.division.lookupId = :divisionId)) " +
           "AND (:departmentId IS NULL OR (jd IS NOT NULL AND jd.department IS NOT NULL AND jd.department.lookupId = :departmentId)) " +
           "AND (:designationId IS NULL OR (jd IS NOT NULL AND jd.designation IS NOT NULL AND jd.designation.lookupId = :designationId)) " +
           "AND (:branchId IS NULL OR b.branchId = :branchId) " +
           "AND (CAST(:startDate AS date) IS NULL OR o.overtimeDate >= :startDate) " +
           "AND (CAST(:endDate AS date) IS NULL OR o.overtimeDate <= :endDate)")
    Page<EmpOvertime> findByFilters(
            @Param("search") String search,
            @Param("status") String status,
            @Param("divisionId") Integer divisionId,
            @Param("departmentId") Integer departmentId,
            @Param("designationId") Integer designationId,
            @Param("branchId") Integer branchId,
            @Param("startDate") LocalDate startDate,
            @Param("endDate") LocalDate endDate,
            Pageable pageable);

    /**
     * Server-side totals for the overtime report: one row per status with the record count and the
     * summed OT minutes, for exactly the same filters as {@link #findByFilters}.
     * Row layout: [status (String), count (Long), sum of otMinutes (Long)].
     */
    @Query("SELECT o.status, COUNT(o), COALESCE(SUM(o.otMinutes), 0) FROM EmpOvertime o " +
           "LEFT JOIN o.employee e " +
           "LEFT JOIN o.branch b " +
           "LEFT JOIN e.jobDetail jd " +
           "WHERE (:search IS NULL OR :search = '' OR LOWER(e.empName) LIKE LOWER(CONCAT('%', :search, '%')) OR e.empNo LIKE CONCAT('%', :search, '%')) " +
           "AND (:status IS NULL OR :status = '' OR o.status = :status) " +
           "AND (:divisionId IS NULL OR (jd IS NOT NULL AND jd.division IS NOT NULL AND jd.division.lookupId = :divisionId)) " +
           "AND (:departmentId IS NULL OR (jd IS NOT NULL AND jd.department IS NOT NULL AND jd.department.lookupId = :departmentId)) " +
           "AND (:designationId IS NULL OR (jd IS NOT NULL AND jd.designation IS NOT NULL AND jd.designation.lookupId = :designationId)) " +
           "AND (:branchId IS NULL OR b.branchId = :branchId) " +
           "AND (CAST(:startDate AS date) IS NULL OR o.overtimeDate >= :startDate) " +
           "AND (CAST(:endDate AS date) IS NULL OR o.overtimeDate <= :endDate) " +
           "GROUP BY o.status")
    List<Object[]> summarizeByFilters(
            @Param("search") String search,
            @Param("status") String status,
            @Param("divisionId") Integer divisionId,
            @Param("departmentId") Integer departmentId,
            @Param("designationId") Integer designationId,
            @Param("branchId") Integer branchId,
            @Param("startDate") LocalDate startDate,
            @Param("endDate") LocalDate endDate);
}
