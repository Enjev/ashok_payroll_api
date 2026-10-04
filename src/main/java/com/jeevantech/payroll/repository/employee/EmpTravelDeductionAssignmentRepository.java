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

    /** Employees already on a live travel rule. Assignments under a soft-deleted rule (status 0) do not count. */
    @Query("SELECT DISTINCT a.employee.empNo FROM EmpTravelDeductionAssignment a "
         + "WHERE a.status = 'ACTIVE' AND a.travelDeduction.status = 1")
    List<String> findAllAssignedEmpNos();

    void deleteByTravelDeduction_IdAndId(Integer travelDeductionId, Long id);

    /**
     * Assignments that are actually chargeable for a pay period.
     *
     * <p>Filters on the parent rule's status as well as the assignment's own. A rule that has
     * been soft-deleted ({@code td.status = 0}) must stop deducting immediately — without this
     * predicate an administrator "deletes" a rule, the UI confirms, and every assigned
     * employee keeps being charged.</p>
     *
     * <p>Also honours the effective window, so an expired assignment stops charging on its own.</p>
     */
    @Query("SELECT a FROM EmpTravelDeductionAssignment a JOIN FETCH a.travelDeduction td "
         + "WHERE a.employee.empNo IN :empNos "
         + "AND a.status = :status "
         + "AND td.status = 1 "
         + "AND (a.effectiveFrom IS NULL OR a.effectiveFrom <= :periodEnd) "
         + "AND (a.effectiveTo IS NULL OR a.effectiveTo >= :periodStart)")
    List<EmpTravelDeductionAssignment> findChargeableForPeriod(
            @Param("empNos") List<String> empNos,
            @Param("status") String status,
            @Param("periodStart") java.time.LocalDate periodStart,
            @Param("periodEnd") java.time.LocalDate periodEnd);

    /** True when the employee has a live (rule status 1) ACTIVE travel assignment whose window covers the date. */
    @Query("SELECT COUNT(a) > 0 FROM EmpTravelDeductionAssignment a "
         + "WHERE a.employee.empNo = :empNo AND a.status = 'ACTIVE' AND a.travelDeduction.status = 1 "
         + "AND (a.effectiveFrom IS NULL OR a.effectiveFrom <= :date) "
         + "AND (a.effectiveTo IS NULL OR a.effectiveTo >= :date)")
    boolean existsCoveringDate(@Param("empNo") String empNo, @Param("date") java.time.LocalDate date);
}
