package com.jeevantech.payroll.repository.employee;

import com.jeevantech.payroll.entity.employee.EmpWorkGradeAssignment;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface EmpWorkGradeAssignmentRepository extends JpaRepository<EmpWorkGradeAssignment, Long> {

    @EntityGraph(attributePaths = {"employee", "workGrade", "additionalWorkGrade"})
    @Query("SELECT e FROM EmpWorkGradeAssignment e JOIN e.employee emp LEFT JOIN emp.jobDetail jd WHERE " +
           "(:status IS NULL OR :status = '' OR e.status = :status) AND " +
           "(:workGradeId IS NULL OR e.workGrade.workGradeId = :workGradeId OR (e.additionalWorkGrade IS NOT NULL AND e.additionalWorkGrade.workGradeId = :workGradeId)) AND " +
           "(:branchId IS NULL OR jd.branch.branchId = :branchId) AND " +
           "(:departmentId IS NULL OR jd.department.lookupId = :departmentId) AND " +
           "(:divisionId IS NULL OR jd.division.lookupId = :divisionId) AND (" +
           ":searchTerm IS NULL OR :searchTerm = '' OR " +
           "LOWER(emp.empName) LIKE LOWER(CONCAT('%', :searchTerm, '%')) OR " +
           "LOWER(emp.firstName) LIKE LOWER(CONCAT('%', :searchTerm, '%')) OR " +
           "LOWER(emp.empNo) LIKE LOWER(CONCAT('%', :searchTerm, '%')) OR " +
           "LOWER(e.workGrade.grade) LIKE LOWER(CONCAT('%', :searchTerm, '%')))")
    Page<EmpWorkGradeAssignment> searchWithFilters(
            @Param("searchTerm") String searchTerm,
            @Param("status") String status,
            @Param("workGradeId") Integer workGradeId,
            @Param("branchId") Integer branchId,
            @Param("departmentId") Integer departmentId,
            @Param("divisionId") Integer divisionId,
            Pageable pageable);

    @EntityGraph(attributePaths = {"employee", "workGrade", "additionalWorkGrade"})
    @Query("SELECT e FROM EmpWorkGradeAssignment e JOIN e.employee emp WHERE " +
           "(:status IS NULL OR e.status = :status) AND (" +
           "LOWER(emp.firstName) LIKE LOWER(CONCAT('%', :searchTerm, '%')) OR " +
           "LOWER(emp.empNo) LIKE LOWER(CONCAT('%', :searchTerm, '%')) OR " +
           "LOWER(e.workGrade.grade) LIKE LOWER(CONCAT('%', :searchTerm, '%')))")
    Page<EmpWorkGradeAssignment> search(@Param("searchTerm") String searchTerm, @Param("status") String status, Pageable pageable);

    @EntityGraph(attributePaths = {"employee", "workGrade", "additionalWorkGrade"})
    @Query("SELECT e FROM EmpWorkGradeAssignment e WHERE (:status IS NULL OR e.status = :status)")
    Page<EmpWorkGradeAssignment> findAllByStatus(@Param("status") String status, Pageable pageable);

    @EntityGraph(attributePaths = {"employee", "workGrade", "additionalWorkGrade"})
    Optional<EmpWorkGradeAssignment> findByEmployeeEmpNo(String empNo);

    /**
     * Fetch the most recent ACTIVE grade assignment for a given employee.
     * Used by EmployeeService to populate gradeSalary for Worker category employees.
     */
    @EntityGraph(attributePaths = {"workGrade"})
    Optional<EmpWorkGradeAssignment> findTopByEmployee_EmpNoAndStatusOrderByEffectiveDateDesc(
            String empNo, String status);

    @EntityGraph(attributePaths = {"workGrade"})
    java.util.List<EmpWorkGradeAssignment> findAllByEmployee_EmpNoInAndStatus(
            java.util.List<String> empNos, String status);
}
