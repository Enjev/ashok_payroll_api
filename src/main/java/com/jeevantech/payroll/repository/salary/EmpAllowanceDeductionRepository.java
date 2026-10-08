package com.jeevantech.payroll.repository.salary;

import com.jeevantech.payroll.entity.salary.EmpAllowanceDeduction;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;

/**
 * Repository for emp_allowance_deduction batch assignments
 * 
 * Supports batch model where multiple employees can be grouped by assign_id
 */
public interface EmpAllowanceDeductionRepository extends JpaRepository<EmpAllowanceDeduction, Long>, JpaSpecificationExecutor<EmpAllowanceDeduction> {

    // Find assignments by batch ID (assign_id)
    Page<EmpAllowanceDeduction> findByAssignId(Integer assignId, Pageable pageable);

    // Find by employee
    Page<EmpAllowanceDeduction> findByEmployee_EmpNo(String empNo, Pageable pageable);

    // Find active assignments by employee
    List<EmpAllowanceDeduction> findByEmployee_EmpNoAndStatus(String empNo, String status);

    List<EmpAllowanceDeduction> findByEmployee_EmpNoInAndStatus(List<String> empNos, String status);

    // Check if employee already assigned to this batch
    Optional<EmpAllowanceDeduction> findByAssignIdAndEmployee_EmpNo(Integer assignId, String empNo);

    // Duplicate guard: one ACTIVE assignment per employee, variable and pay month
    boolean existsByEmployee_EmpNoAndVariableIdAndPayMonthAndStatus(String empNo, Integer variableId, String payMonth, String status);

    // Get all assignments by variable type and status
    Page<EmpAllowanceDeduction> findByVariableTypeAndStatus(String variableType, String status, Pageable pageable);

    // Get count of employees in a batch assignment
    long countByAssignId(Integer assignId);

    // Find all assignments by variable ID
    Page<EmpAllowanceDeduction> findByVariableId(Integer variableId, Pageable pageable);

    // Find active assignments by variable type
    List<EmpAllowanceDeduction> findByVariableTypeAndStatus(String variableType, String status);

    // Get distinct assign_ids for grouped view
    @Query("SELECT DISTINCT new map(e.assignId as assignId, e.variableType as variableType, " +
            "e.variableId as variableId, e.amount as amount, e.effectiveFromDate as effectiveFromDate, " +
            "e.status as status, COUNT(e.id) as employeeCount) " +
            "FROM EmpAllowanceDeduction e " +
            "WHERE e.status = 'ACTIVE' " +
            "GROUP BY e.assignId, e.variableType, e.variableId, e.amount, e.effectiveFromDate, e.status " +
            "ORDER BY e.assignId DESC")
    List<Object> findDistinctAssignments();
}

