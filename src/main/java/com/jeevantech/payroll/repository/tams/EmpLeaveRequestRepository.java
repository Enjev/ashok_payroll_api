package com.jeevantech.payroll.repository.tams;

import com.jeevantech.payroll.entity.tams.EmpLeaveRequest;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

/**
 * Repository for the unified EmpLeaveRequest entity
 */
@Repository
public interface EmpLeaveRequestRepository extends JpaRepository<EmpLeaveRequest, Long> {

    // ==================== Basic Queries ====================

    /**
     * Find leave request by ID with all related entities eagerly loaded
     */
    @Query("SELECT lr FROM EmpLeaveRequest lr " +
            "JOIN FETCH lr.employee " +
            "JOIN FETCH lr.leaveType " +
            "LEFT JOIN FETCH lr.approver " +
            "WHERE lr.leaveRequestId = :id")
    Optional<EmpLeaveRequest> findByIdWithDetails(@Param("id") Long id);

    /**
     * Find all leave requests for an employee ordered by date
     */
    List<EmpLeaveRequest> findByEmployeeEmpNoOrderByFromDateDesc(String empNo);

    /**
     * Find all leave requests for an employee with pagination
     */
    Page<EmpLeaveRequest> findByEmployeeEmpNoOrderByFromDateDesc(String empNo, Pageable pageable);

    /**
     * Find leave requests by employee and status
     */
    List<EmpLeaveRequest> findByEmployeeEmpNoAndStatusOrderByFromDateDesc(String empNo, String status);

    // ==================== Approval Queries ====================

    /**
     * Find pending leave requests for an approver
     */
    @Query("SELECT lr FROM EmpLeaveRequest lr " +
            "JOIN FETCH lr.employee " +
            "JOIN FETCH lr.leaveType " +
            "WHERE lr.approver.empNo = :approverEmpNo AND lr.status = 'PENDING' " +
            "ORDER BY lr.createdDateTime DESC")
    List<EmpLeaveRequest> findPendingByApprover(@Param("approverEmpNo") String approverEmpNo);

    /**
     * Find all leave requests for an approver (Pending, Approved, Rejected)
     */
    @Query("SELECT lr FROM EmpLeaveRequest lr " +
            "JOIN FETCH lr.employee " +
            "JOIN FETCH lr.leaveType " +
            "WHERE lr.approver.empNo = :approverEmpNo " +
            "ORDER BY lr.createdDateTime DESC")
    List<EmpLeaveRequest> findAllByApprover(@Param("approverEmpNo") String approverEmpNo);

    @Query("SELECT lr FROM EmpLeaveRequest lr " +
            "JOIN FETCH lr.employee e " +
            "JOIN FETCH lr.leaveType " +
            "LEFT JOIN FETCH e.jobDetail jd " +
            "LEFT JOIN FETCH jd.department dept " +
            "WHERE (cast(:approverEmpNo as text) IS NULL OR lr.approver.empNo = :approverEmpNo) " +
            "AND (cast(:departmentId as integer) IS NULL OR dept.lookupId = :departmentId) " +
            "AND (cast(:startDate as date) IS NULL OR lr.fromDate >= :startDate) " +
            "AND (cast(:endDate as date) IS NULL OR lr.toDate <= :endDate) " +
            "AND (cast(:search as text) IS NULL OR LOWER(e.empName) LIKE LOWER(CONCAT('%', cast(:search as text), '%')) OR e.empNo LIKE CONCAT('%', cast(:search as text), '%')) " +
            "AND (cast(:leaveTypeId as integer) IS NULL OR lr.leaveType.leaveTypeId = :leaveTypeId) " +
            "ORDER BY lr.createdDateTime DESC")
    List<EmpLeaveRequest> findAllByApproverWithFilters(
            @Param("approverEmpNo") String approverEmpNo,
            @Param("departmentId") Integer departmentId,
            @Param("startDate") LocalDate startDate,
            @Param("endDate") LocalDate endDate,
            @Param("search") String search,
            @Param("leaveTypeId") Integer leaveTypeId);

    /**
     * Find all pending leave requests (for HR/Admin)
     */
    @Query("SELECT lr FROM EmpLeaveRequest lr " +
            "JOIN FETCH lr.employee " +
            "JOIN FETCH lr.leaveType " +
            "LEFT JOIN FETCH lr.approver " +
            "WHERE lr.status = 'PENDING' " +
            "ORDER BY lr.createdDateTime DESC")
    List<EmpLeaveRequest> findAllPending();

    // ==================== Date Range Queries ====================

    /**
     * Find leave requests for an employee within a date range
     */
    @Query("SELECT lr FROM EmpLeaveRequest lr " +
            "WHERE lr.employee.empNo = :empNo " +
            "AND ((lr.fromDate BETWEEN :startDate AND :endDate) " +
            "     OR (lr.toDate BETWEEN :startDate AND :endDate) " +
            "     OR (lr.fromDate <= :startDate AND lr.toDate >= :endDate)) " +
            "ORDER BY lr.fromDate DESC")
    List<EmpLeaveRequest> findByEmployeeAndDateRange(
            @Param("empNo") String empNo,
            @Param("startDate") LocalDate startDate,
            @Param("endDate") LocalDate endDate);

    /**
     * Find approved leaves for an employee within a date range
     */
    @Query("SELECT lr FROM EmpLeaveRequest lr " +
            "WHERE lr.employee.empNo = :empNo " +
            "AND lr.status = 'APPROVED' " +
            "AND ((lr.fromDate BETWEEN :startDate AND :endDate) " +
            "     OR (lr.toDate BETWEEN :startDate AND :endDate) " +
            "     OR (lr.fromDate <= :startDate AND lr.toDate >= :endDate)) " +
            "ORDER BY lr.fromDate DESC")
    List<EmpLeaveRequest> findApprovedByEmployeeAndDateRange(
            @Param("empNo") String empNo,
            @Param("startDate") LocalDate startDate,
            @Param("endDate") LocalDate endDate);

    /**
     * Check if employee has any overlapping leave requests (pending or approved)
     */
    @Query("SELECT COUNT(lr) > 0 FROM EmpLeaveRequest lr " +
            "WHERE lr.employee.empNo = :empNo " +
            "AND lr.status IN ('PENDING', 'APPROVED') " +
            "AND lr.leaveRequestId != COALESCE(:excludeId, -1) " +
            "AND ((lr.fromDate BETWEEN :fromDate AND :toDate) " +
            "     OR (lr.toDate BETWEEN :fromDate AND :toDate) " +
            "     OR (lr.fromDate <= :fromDate AND lr.toDate >= :toDate))")
    boolean hasOverlappingLeave(
            @Param("empNo") String empNo,
            @Param("fromDate") LocalDate fromDate,
            @Param("toDate") LocalDate toDate,
            @Param("excludeId") Long excludeId);

    // ==================== Leave Type Queries ====================

    /**
     * Find leave requests by employee and leave type
     */
    List<EmpLeaveRequest> findByEmployeeEmpNoAndLeaveTypeLeaveTypeIdOrderByFromDateDesc(
            String empNo, Integer leaveTypeId);

    /**
     * Count approved leave days by employee, leave type, and year
     */
    @Query("SELECT COALESCE(SUM(lr.numberOfDays), 0) FROM EmpLeaveRequest lr " +
            "WHERE lr.employee.empNo = :empNo " +
            "AND lr.leaveType.leaveTypeId = :leaveTypeId " +
            "AND lr.status = 'APPROVED' " +
            "AND YEAR(lr.fromDate) = :year")
    BigDecimal sumApprovedLeaveDaysByTypeAndYear(
            @Param("empNo") String empNo,
            @Param("leaveTypeId") Integer leaveTypeId,
            @Param("year") Integer year);

    /**
     * Count approved leave days by employee and financial year
     */
    @Query("SELECT COALESCE(SUM(lr.numberOfDays), 0) FROM EmpLeaveRequest lr " +
            "WHERE lr.employee.empNo = :empNo " +
            "AND lr.leaveType.leaveTypeId = :leaveTypeId " +
            "AND lr.status = 'APPROVED' " +
            "AND ((lr.fromDate >= :startDate AND lr.fromDate <= :endDate) " +
            "     OR (lr.toDate >= :startDate AND lr.toDate <= :endDate))")
    BigDecimal sumApprovedLeaveDaysByTypeAndDateRange(
            @Param("empNo") String empNo,
            @Param("leaveTypeId") Integer leaveTypeId,
            @Param("startDate") LocalDate startDate,
            @Param("endDate") LocalDate endDate);

    /**
     * Count approved Earned Leave (EL) days by employee and date range
     */
    @Query("SELECT COALESCE(SUM(lr.numberOfDays), 0) FROM EmpLeaveRequest lr " +
            "WHERE lr.employee.empNo = :empNo " +
            "AND UPPER(lr.leaveType.leaveCode) = 'EL' " +
            "AND lr.status = 'APPROVED' " +
            "AND ((lr.fromDate >= :startDate AND lr.fromDate <= :endDate) " +
            "     OR (lr.toDate >= :startDate AND lr.toDate <= :endDate))")
    BigDecimal sumApprovedElDaysByDateRange(
            @Param("empNo") String empNo,
            @Param("startDate") LocalDate startDate,
            @Param("endDate") LocalDate endDate);

    // ==================== Active Leave Queries ====================

    /**
     * Find active (pending or approved) leave requests for an employee
     */
    @Query("SELECT lr FROM EmpLeaveRequest lr " +
            "JOIN FETCH lr.leaveType " +
            "WHERE lr.employee.empNo = :empNo " +
            "AND lr.status IN ('PENDING', 'APPROVED') " +
            "ORDER BY lr.fromDate DESC")
    List<EmpLeaveRequest> findActiveByEmployee(@Param("empNo") String empNo);

    /**
     * Find upcoming approved leaves for an employee
     */
    @Query("SELECT lr FROM EmpLeaveRequest lr " +
            "JOIN FETCH lr.leaveType " +
            "WHERE lr.employee.empNo = :empNo " +
            "AND lr.status = 'APPROVED' " +
            "AND lr.fromDate >= :fromDate " +
            "ORDER BY lr.fromDate ASC")
    List<EmpLeaveRequest> findUpcomingApprovedLeaves(
            @Param("empNo") String empNo,
            @Param("fromDate") LocalDate fromDate);

    /**
     * Check if employee is on leave on a specific date
     */
    @Query("SELECT lr FROM EmpLeaveRequest lr " +
            "WHERE lr.employee.empNo = :empNo " +
            "AND lr.status = 'APPROVED' " +
            "AND :date BETWEEN lr.fromDate AND lr.toDate")
    Optional<EmpLeaveRequest> findApprovedLeaveOnDate(
            @Param("empNo") String empNo,
            @Param("date") LocalDate date);

    // ==================== Statistics Queries ====================

    /**
     * Count leave requests by status for an employee
     */
    @Query("SELECT lr.status, COUNT(lr) FROM EmpLeaveRequest lr " +
            "WHERE lr.employee.empNo = :empNo " +
            "GROUP BY lr.status")
    List<Object[]> countByStatusForEmployee(@Param("empNo") String empNo);

    /**
     * Get leave summary by type for an employee in a date range
     */
    @Query("SELECT lr.leaveType.leaveCode, lr.leaveType.leaveName, SUM(lr.numberOfDays) " +
            "FROM EmpLeaveRequest lr " +
            "WHERE lr.employee.empNo = :empNo " +
            "AND lr.status = 'APPROVED' " +
            "AND lr.fromDate >= :startDate AND lr.toDate <= :endDate " +
            "GROUP BY lr.leaveType.leaveCode, lr.leaveType.leaveName")
    List<Object[]> getLeaveSummaryByType(
            @Param("empNo") String empNo,
            @Param("startDate") LocalDate startDate,
            @Param("endDate") LocalDate endDate);

    // ==================== Branch/Team Queries ====================

    /**
     * Find all leave requests for employees in a branch
     */
    @Query("SELECT lr FROM EmpLeaveRequest lr " +
            "JOIN FETCH lr.employee e " +
            "JOIN FETCH lr.leaveType " +
            "JOIN e.jobDetail jd " +
            "WHERE jd.branch.branchId = :branchId " +
            "AND lr.fromDate >= :startDate AND lr.toDate <= :endDate " +
            "ORDER BY lr.fromDate DESC")
    List<EmpLeaveRequest> findByBranchAndDateRange(
            @Param("branchId") Integer branchId,
            @Param("startDate") LocalDate startDate,
            @Param("endDate") LocalDate endDate);

    @Query("SELECT lr FROM EmpLeaveRequest lr " +
            "JOIN FETCH lr.employee e " +
            "JOIN FETCH lr.leaveType lt " +
            "JOIN e.jobDetail jd " +
            "JOIN jd.reportingManagers rm " +
            "WHERE rm.manager.empNo = :managerEmpNo " +
            "AND (CAST(:status AS text) IS NULL OR lr.status = :status) " +
            "AND (CAST(:leaveTypeId AS integer) IS NULL OR lt.leaveTypeId = :leaveTypeId) " +
            "AND (CAST(:leaveTypeName AS text) IS NULL OR lt.leaveName = :leaveTypeName) " +
            "AND (CAST(:startDate AS date) IS NULL OR lr.fromDate >= :startDate) " +
            "AND (CAST(:endDate AS date) IS NULL OR lr.toDate <= :endDate) " +
            "AND (CAST(:search AS text) IS NULL OR LOWER(e.empName) LIKE LOWER(CONCAT('%', CAST(:search AS text), '%')) OR e.empNo LIKE CONCAT('%', CAST(:search AS text), '%') OR LOWER(lr.reason) LIKE LOWER(CONCAT('%', CAST(:search AS text), '%'))) " +
            "ORDER BY lr.fromDate DESC")
    List<EmpLeaveRequest> findByReportingManagerWithFilters(
            @Param("managerEmpNo") String managerEmpNo,
            @Param("status") String status,
            @Param("leaveTypeId") Integer leaveTypeId,
            @Param("leaveTypeName") String leaveTypeName,
            @Param("startDate") LocalDate startDate,
            @Param("endDate") LocalDate endDate,
            @Param("search") String search);

    @Query("SELECT lr FROM EmpLeaveRequest lr " +
           "JOIN FETCH lr.employee e " +
           "JOIN FETCH lr.leaveType lt " +
           "LEFT JOIN FETCH e.jobDetail jd " +
           "LEFT JOIN FETCH jd.department dept " +
           "LEFT JOIN FETCH jd.branch br " +
           "LEFT JOIN FETCH lr.approver " +
           "WHERE (CAST(:empNo AS text) IS NULL OR e.empNo = :empNo) " +
           "AND (CAST(:search AS text) IS NULL OR LOWER(e.empName) LIKE LOWER(CONCAT('%', CAST(:search AS text), '%')) OR e.empNo LIKE CONCAT('%', CAST(:search AS text), '%')) " +
           "AND (CAST(:status AS text) IS NULL OR lr.status = :status) " +
           "AND (CAST(:departmentId AS integer) IS NULL OR dept.lookupId = :departmentId) " +
           "AND (CAST(:branchId AS integer) IS NULL OR br.branchId = :branchId) " +
           "AND (CAST(:startDate AS date) IS NULL OR lr.fromDate >= :startDate) " +
           "AND (CAST(:endDate AS date) IS NULL OR lr.toDate <= :endDate) " +
           "AND (CAST(:leaveTypeId AS integer) IS NULL OR lt.leaveTypeId = :leaveTypeId) " +
           "AND (CAST(:leaveTypeName AS text) IS NULL OR lt.leaveName = :leaveTypeName) " +
           "ORDER BY lr.fromDate DESC")
    Page<EmpLeaveRequest> findByFilters(
            @Param("empNo") String empNo,
            @Param("search") String search, 
            @Param("status") String status, 
            @Param("departmentId") Integer departmentId,
            @Param("branchId") Integer branchId,
            @Param("startDate") LocalDate startDate,
            @Param("endDate") LocalDate endDate,
            @Param("leaveTypeId") Integer leaveTypeId,
            @Param("leaveTypeName") String leaveTypeName,
            Pageable pageable);

    /**
     * Same filters as {@link #findByFilters}, but the date range selects every request that
     * OVERLAPS it (a leave from 30 Dec to 2 Jan belongs to both months), not only requests that lie
     * wholly inside it. Used by the leave report.
     */
    @Query("SELECT lr FROM EmpLeaveRequest lr " +
           "JOIN FETCH lr.employee e " +
           "JOIN FETCH lr.leaveType lt " +
           "LEFT JOIN FETCH e.jobDetail jd " +
           "LEFT JOIN FETCH jd.department dept " +
           "LEFT JOIN FETCH jd.branch br " +
           "LEFT JOIN FETCH lr.approver " +
           "WHERE (CAST(:empNo AS text) IS NULL OR e.empNo = :empNo) " +
           "AND (CAST(:search AS text) IS NULL OR LOWER(e.empName) LIKE LOWER(CONCAT('%', CAST(:search AS text), '%')) OR e.empNo LIKE CONCAT('%', CAST(:search AS text), '%')) " +
           "AND (CAST(:status AS text) IS NULL OR lr.status = :status) " +
           "AND (CAST(:departmentId AS integer) IS NULL OR dept.lookupId = :departmentId) " +
           "AND (CAST(:branchId AS integer) IS NULL OR br.branchId = :branchId) " +
           "AND (CAST(:startDate AS date) IS NULL OR lr.toDate >= :startDate) " +
           "AND (CAST(:endDate AS date) IS NULL OR lr.fromDate <= :endDate) " +
           "AND (CAST(:leaveTypeId AS integer) IS NULL OR lt.leaveTypeId = :leaveTypeId) " +
           "AND (CAST(:leaveTypeName AS text) IS NULL OR lt.leaveName = :leaveTypeName) " +
           "ORDER BY lr.fromDate DESC")
    Page<EmpLeaveRequest> findReportByFilters(
            @Param("empNo") String empNo,
            @Param("search") String search, 
            @Param("status") String status, 
            @Param("departmentId") Integer departmentId,
            @Param("branchId") Integer branchId,
            @Param("startDate") LocalDate startDate,
            @Param("endDate") LocalDate endDate,
            @Param("leaveTypeId") Integer leaveTypeId,
            @Param("leaveTypeName") String leaveTypeName,
            Pageable pageable);
}
