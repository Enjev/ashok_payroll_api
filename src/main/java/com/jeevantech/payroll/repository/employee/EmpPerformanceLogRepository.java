package com.jeevantech.payroll.repository.employee;

import com.jeevantech.payroll.entity.employee.EmpPerformanceLog;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import org.springframework.stereotype.Repository;

import java.time.LocalDate;

@Repository
public interface EmpPerformanceLogRepository extends JpaRepository<EmpPerformanceLog, Long> {

    @Query(value = "SELECT p FROM EmpPerformanceLog p " +
           "LEFT JOIN FETCH p.employee e " +
           "LEFT JOIN e.jobDetail j " +
           "WHERE p.managerEmpNo = :managerEmpNo " +
           "AND (CAST(:startDate AS date) IS NULL OR p.logDate >= :startDate) " +
           "AND (CAST(:endDate AS date) IS NULL OR p.logDate <= :endDate) " +
           "AND (:branchId IS NULL OR (j IS NOT NULL AND j.branch IS NOT NULL AND j.branch.branchId = :branchId)) " +
           "AND (:divisionId IS NULL OR (j IS NOT NULL AND j.division IS NOT NULL AND j.division.lookupId = :divisionId)) " +
           "AND (:departmentId IS NULL OR (j IS NOT NULL AND j.department IS NOT NULL AND j.department.lookupId = :departmentId)) " +
           "AND (:designationId IS NULL OR (j IS NOT NULL AND j.designation IS NOT NULL AND j.designation.lookupId = :designationId)) " +
           "AND (:categoryId IS NULL OR (j IS NOT NULL AND ((j.salaryCategory IS NOT NULL AND j.salaryCategory.id = :categoryId) OR (j.category IS NOT NULL AND j.category.lookupId = :categoryId)))) " +
           "AND (:search IS NULL OR :search = '' OR LOWER(e.empNo) LIKE LOWER(CONCAT('%', :search, '%')) OR LOWER(e.empName) LIKE LOWER(CONCAT('%', :search, '%')))",
           countQuery = "SELECT count(p) FROM EmpPerformanceLog p " +
           "LEFT JOIN p.employee e " +
           "LEFT JOIN e.jobDetail j " +
           "WHERE p.managerEmpNo = :managerEmpNo " +
           "AND (CAST(:startDate AS date) IS NULL OR p.logDate >= :startDate) " +
           "AND (CAST(:endDate AS date) IS NULL OR p.logDate <= :endDate) " +
           "AND (:branchId IS NULL OR (j IS NOT NULL AND j.branch IS NOT NULL AND j.branch.branchId = :branchId)) " +
           "AND (:divisionId IS NULL OR (j IS NOT NULL AND j.division IS NOT NULL AND j.division.lookupId = :divisionId)) " +
           "AND (:departmentId IS NULL OR (j IS NOT NULL AND j.department IS NOT NULL AND j.department.lookupId = :departmentId)) " +
           "AND (:designationId IS NULL OR (j IS NOT NULL AND j.designation IS NOT NULL AND j.designation.lookupId = :designationId)) " +
           "AND (:categoryId IS NULL OR (j IS NOT NULL AND ((j.salaryCategory IS NOT NULL AND j.salaryCategory.id = :categoryId) OR (j.category IS NOT NULL AND j.category.lookupId = :categoryId)))) " +
           "AND (:search IS NULL OR :search = '' OR LOWER(e.empNo) LIKE LOWER(CONCAT('%', :search, '%')) OR LOWER(e.empName) LIKE LOWER(CONCAT('%', :search, '%')))")
    Page<EmpPerformanceLog> findByManagerEmpNoAndFilters(
            @Param("managerEmpNo") String managerEmpNo, 
            @Param("search") String search, 
            @Param("startDate") LocalDate startDate,
            @Param("endDate") LocalDate endDate,
            @Param("branchId") Integer branchId,
            @Param("divisionId") Integer divisionId,
            @Param("departmentId") Integer departmentId,
            @Param("designationId") Integer designationId,
            @Param("categoryId") Integer categoryId,
            Pageable pageable);

    @Query(value = "SELECT p FROM EmpPerformanceLog p " +
           "LEFT JOIN FETCH p.employee e " +
           "LEFT JOIN e.jobDetail j " +
           "WHERE (CAST(:startDate AS date) IS NULL OR p.logDate >= :startDate) " +
           "AND (CAST(:endDate AS date) IS NULL OR p.logDate <= :endDate) " +
           "AND (:branchId IS NULL OR (j IS NOT NULL AND j.branch IS NOT NULL AND j.branch.branchId = :branchId)) " +
           "AND (:divisionId IS NULL OR (j IS NOT NULL AND j.division IS NOT NULL AND j.division.lookupId = :divisionId)) " +
           "AND (:departmentId IS NULL OR (j IS NOT NULL AND j.department IS NOT NULL AND j.department.lookupId = :departmentId)) " +
           "AND (:designationId IS NULL OR (j IS NOT NULL AND j.designation IS NOT NULL AND j.designation.lookupId = :designationId)) " +
           "AND (:categoryId IS NULL OR (j IS NOT NULL AND ((j.salaryCategory IS NOT NULL AND j.salaryCategory.id = :categoryId) OR (j.category IS NOT NULL AND j.category.lookupId = :categoryId)))) " +
           "AND (:empNo IS NULL OR e.empNo = :empNo) " +
           "AND (:search IS NULL OR :search = '' OR LOWER(e.empNo) LIKE LOWER(CONCAT('%', :search, '%')) OR LOWER(e.empName) LIKE LOWER(CONCAT('%', :search, '%')))",
           countQuery = "SELECT count(p) FROM EmpPerformanceLog p " +
           "LEFT JOIN p.employee e " +
           "LEFT JOIN e.jobDetail j " +
           "WHERE (CAST(:startDate AS date) IS NULL OR p.logDate >= :startDate) " +
           "AND (CAST(:endDate AS date) IS NULL OR p.logDate <= :endDate) " +
           "AND (:branchId IS NULL OR (j IS NOT NULL AND j.branch IS NOT NULL AND j.branch.branchId = :branchId)) " +
           "AND (:divisionId IS NULL OR (j IS NOT NULL AND j.division IS NOT NULL AND j.division.lookupId = :divisionId)) " +
           "AND (:departmentId IS NULL OR (j IS NOT NULL AND j.department IS NOT NULL AND j.department.lookupId = :departmentId)) " +
           "AND (:designationId IS NULL OR (j IS NOT NULL AND j.designation IS NOT NULL AND j.designation.lookupId = :designationId)) " +
           "AND (:categoryId IS NULL OR (j IS NOT NULL AND ((j.salaryCategory IS NOT NULL AND j.salaryCategory.id = :categoryId) OR (j.category IS NOT NULL AND j.category.lookupId = :categoryId)))) " +
           "AND (:empNo IS NULL OR e.empNo = :empNo) " +
           "AND (:search IS NULL OR :search = '' OR LOWER(e.empNo) LIKE LOWER(CONCAT('%', :search, '%')) OR LOWER(e.empName) LIKE LOWER(CONCAT('%', :search, '%')))")
    Page<EmpPerformanceLog> findAllWithFilters(
            @Param("search") String search, 
            @Param("startDate") LocalDate startDate,
            @Param("endDate") LocalDate endDate,
            @Param("branchId") Integer branchId,
            @Param("divisionId") Integer divisionId,
            @Param("departmentId") Integer departmentId,
            @Param("designationId") Integer designationId,
            @Param("categoryId") Integer categoryId,
            @Param("empNo") String empNo,
            Pageable pageable);

    @Query(value = "SELECT p FROM EmpPerformanceLog p " +
           "LEFT JOIN FETCH p.employee e " +
           "LEFT JOIN e.jobDetail j " +
           "WHERE e.empNo = :empNo",
           countQuery = "SELECT count(p) FROM EmpPerformanceLog p " +
           "JOIN p.employee e " +
           "WHERE e.empNo = :empNo")
    Page<EmpPerformanceLog> findByEmployeeEmpNo(
            @Param("empNo") String empNo, 
            Pageable pageable);
}
