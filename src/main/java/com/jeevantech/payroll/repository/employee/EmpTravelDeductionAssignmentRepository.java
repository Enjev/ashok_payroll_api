package com.jeevantech.payroll.repository.employee;

import com.jeevantech.payroll.entity.employee.EmpTravelDeductionAssignment;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;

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
           "AND (:status IS NULL " +
           "     OR (:status = 'ACTIVE' AND a.status = 'ACTIVE' AND (a.effectiveTo IS NULL OR a.effectiveTo >= CURRENT_DATE)) " +
           "     OR (:status = 'ENDED' AND a.status = 'ACTIVE' AND a.effectiveTo < CURRENT_DATE) " +
           "     OR (:status NOT IN ('ACTIVE', 'ENDED') AND a.status = :status))")
    Page<EmpTravelDeductionAssignment> searchAssignments(
            @Param("travelDeductionId") Integer travelDeductionId,
            @Param("searchPattern") String searchPattern,
            @Param("departmentId") Integer departmentId,
            @Param("branchId") Integer branchId,
            @Param("status") String status,
            Pageable pageable);

    /** Periods that can charge (ACTIVE, on a live rule), for overlap checks. */
    @Query("SELECT a FROM EmpTravelDeductionAssignment a "
         + "WHERE a.employee.empNo IN :empNos AND a.status = 'ACTIVE' AND a.travelDeduction.status = 1")
    List<EmpTravelDeductionAssignment> findLivePeriods(@Param("empNos") List<String> empNos);

    /** Bus travel report: travel periods of all employees on live rules that touch {@code from..to}. */
    @Query("SELECT a FROM EmpTravelDeductionAssignment a " +
           "JOIN FETCH a.employee e " +
           "JOIN FETCH a.travelDeduction td " +
           "LEFT JOIN FETCH td.variable " +
           "LEFT JOIN FETCH td.salaryCategory " +
           "LEFT JOIN FETCH e.jobDetail j " +
           "LEFT JOIN FETCH j.department " +
           "LEFT JOIN FETCH j.branch " +
           "LEFT JOIN FETCH j.designation " +
           "LEFT JOIN FETCH j.accommodation " +
           "WHERE td.status = 1 " +
           "AND (:searchPattern IS NULL OR LOWER(e.empName) LIKE :searchPattern OR LOWER(e.empNo) LIKE :searchPattern) " +
           "AND (:departmentId IS NULL OR j.department.lookupId = :departmentId) " +
           "AND (:branchId IS NULL OR j.branch.branchId = :branchId) " +
           "AND (a.effectiveFrom IS NULL OR a.effectiveFrom <= :to) " +
           "AND (a.effectiveTo IS NULL OR a.effectiveTo >= :from) " +
           "AND (:status IS NULL " +
           "     OR (:status = 'ACTIVE' AND a.status = 'ACTIVE' AND (a.effectiveTo IS NULL OR a.effectiveTo >= CURRENT_DATE)) " +
           "     OR (:status = 'ENDED' AND a.status = 'ACTIVE' AND a.effectiveTo < CURRENT_DATE) " +
           "     OR (:status NOT IN ('ACTIVE', 'ENDED') AND a.status = :status))")
    Page<EmpTravelDeductionAssignment> searchReport(
            @Param("searchPattern") String searchPattern,
            @Param("departmentId") Integer departmentId,
            @Param("branchId") Integer branchId,
            @Param("status") String status,
            @Param("from") java.time.LocalDate from,
            @Param("to") java.time.LocalDate to,
            Pageable pageable);

    @Query("SELECT a.employee.empNo FROM EmpTravelDeductionAssignment a WHERE a.travelDeduction.id = :travelDeductionId")
    List<String> findAssignedEmpNos(@Param("travelDeductionId") Integer travelDeductionId);

    /**
     * Employees on a live travel rule with no till date. Assignments under a soft-deleted rule
     * (status 0) do not count, and a period with a till date can be followed by a new one.
     */
    @Query("SELECT DISTINCT a.employee.empNo FROM EmpTravelDeductionAssignment a "
         + "WHERE a.status = 'ACTIVE' AND a.travelDeduction.status = 1 AND a.effectiveTo IS NULL")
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
