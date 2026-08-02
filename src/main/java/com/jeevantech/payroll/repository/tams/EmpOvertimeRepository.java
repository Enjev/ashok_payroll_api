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

    @Query("SELECT o FROM EmpOvertime o " +
           "LEFT JOIN FETCH o.employee " +
           "LEFT JOIN FETCH o.branch " +
           "LEFT JOIN FETCH o.approver " +
           "WHERE o.approver.empNo = :approverEmpNo AND " +
           "o.status = 'PENDING' " +
           "ORDER BY o.overtimeDate DESC")
    List<EmpOvertime> findPendingByApprover(@Param("approverEmpNo") String approverEmpNo);

    @Query("SELECT o FROM EmpOvertime o " +
           "LEFT JOIN FETCH o.employee " +
           "LEFT JOIN FETCH o.branch " +
           "LEFT JOIN FETCH o.approver " +
           "WHERE o.approver.empNo = :approverEmpNo " +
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

    @Query("SELECT o.employee.empNo, SUM(o.otMinutes) FROM EmpOvertime o WHERE o.employee.empNo IN :empNos AND " +
           "o.status = 'APPROVED' AND o.overtimeDate BETWEEN :startDate AND :endDate GROUP BY o.employee.empNo")
    List<Object[]> sumApprovedOvertimeMinutesByEmpNos(
            @Param("empNos") List<String> empNos,
            @Param("startDate") LocalDate startDate,
            @Param("endDate") LocalDate endDate);

    /**
     * Find overtime records with flexible filtering for reports
     * Supports optional filters: search (empName/empNo), status, departmentId, branchId, date range
     */
    @Query("SELECT o FROM EmpOvertime o " +
           "JOIN FETCH o.employee e " +
           "JOIN FETCH o.branch b " +
           "LEFT JOIN FETCH o.approver " +
           "LEFT JOIN FETCH e.jobDetail jd " +
           "LEFT JOIN FETCH jd.department dept " +
           "WHERE (:search IS NULL OR LOWER(e.empName) LIKE LOWER(CONCAT('%', :search, '%')) OR e.empNo LIKE CONCAT('%', :search, '%')) " +
           "AND (:status IS NULL OR o.status = :status) " +
           "AND (:departmentId IS NULL OR dept.lookupId = :departmentId) " +
           "AND (:branchId IS NULL OR b.branchId = :branchId) " +
           "AND (:startDate IS NULL OR o.overtimeDate >= :startDate) " +
           "AND (:endDate IS NULL OR o.overtimeDate <= :endDate) " +
           "ORDER BY o.overtimeDate DESC")
    Page<EmpOvertime> findByFilters(
            @Param("search") String search,
            @Param("status") String status,
            @Param("departmentId") Integer departmentId,
            @Param("branchId") Integer branchId,
            @Param("startDate") LocalDate startDate,
            @Param("endDate") LocalDate endDate,
            Pageable pageable);
}

