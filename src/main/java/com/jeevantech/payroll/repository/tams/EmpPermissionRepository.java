package com.jeevantech.payroll.repository.tams;

import com.jeevantech.payroll.entity.tams.EmpPermission;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.util.List;

@Repository
public interface EmpPermissionRepository extends JpaRepository<EmpPermission, Long> {

    List<EmpPermission> findByEmployeeEmpNoOrderByReqDateDesc(String empNo);

    List<EmpPermission> findByEmployeeEmpNoAndStatus(String empNo, String status);

    List<EmpPermission> findByEmployeeEmpNoAndReqType(String empNo, String reqType);
    
    List<EmpPermission> findByEmployeeEmpNoAndReqDateAndStatus(String empNo, LocalDate reqDate, String status);

    @Query("SELECT p FROM EmpPermission p WHERE p.employee.empNo = :empNo AND " +
           "p.reqDate BETWEEN :startDate AND :endDate ORDER BY p.reqDate DESC")
    List<EmpPermission> findByEmployeeAndDateRange(
            @Param("empNo") String empNo,
            @Param("startDate") LocalDate startDate,
            @Param("endDate") LocalDate endDate);

    @Query("SELECT p FROM EmpPermission p WHERE p.approver.empNo = :approverEmpNo AND " +
           "p.status = 'PENDING' ORDER BY p.reqDate DESC")
    List<EmpPermission> findPendingByApprover(@Param("approverEmpNo") String approverEmpNo);

    @Query("SELECT p FROM EmpPermission p WHERE p.approver.empNo = :approverEmpNo " +
           "ORDER BY p.reqDate DESC, p.createdDateTime DESC")
    List<EmpPermission> findAllByApprover(@Param("approverEmpNo") String approverEmpNo);

    @Query("SELECT p FROM EmpPermission p WHERE p.status = 'PENDING' ORDER BY p.reqDate DESC")
    List<EmpPermission> findAllPending();

    @Query("SELECT p FROM EmpPermission p ORDER BY p.reqDate DESC, p.createdDateTime DESC")
    List<EmpPermission> findAllForReview();

    @Query("SELECT SUM(p.durationMins) FROM EmpPermission p WHERE p.employee.empNo = :empNo AND " +
           "p.reqType = 'PERMISSION' AND p.status = 'APPROVED' AND " +
           "YEAR(p.reqDate) = :year AND MONTH(p.reqDate) = :month")
    Integer sumApprovedPermissionMinutesForMonth(
            @Param("empNo") String empNo,
            @Param("year") Integer year,
            @Param("month") Integer month);

    @Query("SELECT COUNT(p) FROM EmpPermission p WHERE p.employee.empNo = :empNo AND " +
           "p.reqType = 'PERMISSION' AND p.status = 'APPROVED' AND " +
           "YEAR(p.reqDate) = :year AND MONTH(p.reqDate) = :month")
    Long countApprovedPermissionsForMonth(
            @Param("empNo") String empNo,
            @Param("year") Integer year,
            @Param("month") Integer month);

    @Query("SELECT SUM(p.durationMins) FROM EmpPermission p WHERE p.employee.empNo = :empNo AND " +
           "p.reqType = 'PERMISSION' AND p.status IN ('APPROVED', 'PENDING_APPROVAL') AND " +
           "YEAR(p.reqDate) = :year AND MONTH(p.reqDate) = :month")
    Integer sumApprovedAndPendingPermissionMinutesForMonth(
            @Param("empNo") String empNo,
            @Param("year") Integer year,
            @Param("month") Integer month);

    @Query("SELECT COUNT(p) FROM EmpPermission p WHERE p.employee.empNo = :empNo AND " +
           "p.reqType = 'PERMISSION' AND p.status IN ('APPROVED', 'PENDING_APPROVAL') AND " +
           "YEAR(p.reqDate) = :year AND MONTH(p.reqDate) = :month")
    Long countApprovedAndPendingPermissionsForMonth(
            @Param("empNo") String empNo,
            @Param("year") Integer year,
            @Param("month") Integer month);

    /**
     * Find permission/on-duty records with flexible filtering for reports
     * Supports optional filters: search (empName/empNo), status, reqType, departmentId, branchId, date range
     */
    @Query("SELECT p FROM EmpPermission p " +
           "JOIN FETCH p.employee e " +
           "LEFT JOIN FETCH p.approver " +
           "LEFT JOIN FETCH e.jobDetail jd " +
           "LEFT JOIN FETCH jd.department dept " +
           "WHERE (:search IS NULL OR :search = '' OR LOWER(e.empName) LIKE LOWER(CONCAT('%', :search, '%')) OR e.empNo LIKE CONCAT('%', :search, '%')) " +
           "AND (:status IS NULL OR p.status = :status) " +
           "AND (:reqType IS NULL OR p.reqType = :reqType) " +
           "AND (:departmentId IS NULL OR :departmentId = 0 OR dept.lookupId = :departmentId) " +
           "AND (:reqDate IS NULL OR p.reqDate >= :reqDate) " +
           "AND (:endDate IS NULL OR p.reqDate <= :endDate) " +
           "ORDER BY p.reqDate DESC")
    Page<EmpPermission> findByFilters(
            @Param("search") String search,
            @Param("status") String status,
            @Param("reqType") String reqType,
            @Param("departmentId") Integer departmentId,
            @Param("reqDate") LocalDate reqDate,
            @Param("endDate") LocalDate endDate,
            Pageable pageable);

    /**
     * Minutes of PERMISSION already approved or awaiting approval on one date, for the daily cap.
     * Pending requests count: two half-approved requests must not be able to pass the limit together.
     */
    @Query("""
            SELECT SUM(p.durationMins) FROM EmpPermission p
            WHERE p.employee.empNo = :empNo
              AND p.reqDate = :date
              AND p.reqType = 'PERMISSION'
              AND p.status IN ('APPROVED', 'PENDING')
            """)
    Integer sumApprovedAndPendingPermissionMinutesForDate(@Param("empNo") String empNo,
                                                          @Param("date") java.time.LocalDate date);

}

