package com.jeevantech.payroll.repository.employee;

import com.jeevantech.payroll.entity.employee.EmpTravelDeductionAssignment;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface EmpTravelDeductionAssignmentRepository extends JpaRepository<EmpTravelDeductionAssignment, Long> {

    @Query("SELECT a FROM EmpTravelDeductionAssignment a " +
           "JOIN FETCH a.employee e " +
           "LEFT JOIN FETCH e.jobDetail j " +
           "LEFT JOIN FETCH j.department " +
           "LEFT JOIN FETCH j.branch " +
           "LEFT JOIN FETCH j.designation " +
           "LEFT JOIN FETCH j.accommodation " +
           "WHERE a.travelDeduction.id = :travelDeductionId " +
           "AND (:searchPattern IS NULL OR LOWER(e.empName) LIKE :searchPattern OR LOWER(e.empNo) LIKE :searchPattern) " +
           "AND (:departmentId IS NULL OR j.department.lookupId = :departmentId) " +
           "AND (:branchId IS NULL OR j.branch.branchId = :branchId) " +
           "AND (:status IS NULL OR a.status = :status)")
    Page<EmpTravelDeductionAssignment> searchAssignments(
            @Param("travelDeductionId") Integer travelDeductionId,
            @Param("searchPattern") String searchPattern,
            @Param("departmentId") Integer departmentId,
            @Param("branchId") Integer branchId,
            @Param("status") String status,
            Pageable pageable);

    Optional<EmpTravelDeductionAssignment> findByTravelDeduction_IdAndEmployee_EmpNo(Integer travelDeductionId, String empNo);

    List<EmpTravelDeductionAssignment> findByTravelDeduction_IdAndEmployee_EmpNoIn(Integer travelDeductionId, List<String> empNos);

    @Query("SELECT a.employee.empNo FROM EmpTravelDeductionAssignment a WHERE a.travelDeduction.id = :travelDeductionId")
    List<String> findAssignedEmpNos(@Param("travelDeductionId") Integer travelDeductionId);

    void deleteByTravelDeduction_IdAndId(Integer travelDeductionId, Long id);

    @Query("SELECT a FROM EmpTravelDeductionAssignment a JOIN FETCH a.travelDeduction td WHERE a.employee.empNo IN :empNos AND a.status = :status")
    List<EmpTravelDeductionAssignment> findByEmployee_EmpNoInAndStatus(@Param("empNos") List<String> empNos, @Param("status") String status);
}
