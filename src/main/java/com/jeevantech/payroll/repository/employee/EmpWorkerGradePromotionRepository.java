package com.jeevantech.payroll.repository.employee;

import com.jeevantech.payroll.entity.employee.EmpWorkerGradePromotion;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.EntityGraph;

@Repository
public interface EmpWorkerGradePromotionRepository extends JpaRepository<EmpWorkerGradePromotion, Long> {

    @EntityGraph(attributePaths = {
        "employee", 
        "employee.jobDetail", 
        "employee.jobDetail.branch", 
        "employee.jobDetail.department", 
        "employee.jobDetail.division", 
        "currentGrade", 
        "proposedGrade",
        "additionalProposedWorkGrades",
        "additionalCurrentWorkGrades"
    })
    Optional<EmpWorkerGradePromotion> findById(Long id);

    List<EmpWorkerGradePromotion> findByEmployee_EmpNoOrderByRequestDateDesc(String empNo);

    Optional<EmpWorkerGradePromotion> findFirstByEmployee_EmpNoAndStatusIn(String empNo, List<String> statuses);

    @EntityGraph(attributePaths = {
        "employee", 
        "employee.jobDetail", 
        "employee.jobDetail.branch", 
        "employee.jobDetail.department", 
        "employee.jobDetail.division", 
        "currentGrade", 
        "proposedGrade",
        "additionalProposedWorkGrades",
        "additionalCurrentWorkGrades"
    })
    @Query("SELECT p FROM EmpWorkerGradePromotion p " +
           "JOIN p.employee e " +
           "LEFT JOIN e.jobDetail jd " +
           "WHERE (:status IS NULL OR :status = '' OR " +
           "      (:status = 'PENDING' AND p.status LIKE 'PENDING_%') OR " +
           "      (p.status = :status)) " +
           "AND (:level IS NULL OR p.currentLevel = :level) " +
           "AND (:branchId IS NULL OR jd.branch.branchId = :branchId) " +
           "AND (:departmentId IS NULL OR jd.department.lookupId = :departmentId) " +
           "AND (:divisionId IS NULL OR jd.division.lookupId = :divisionId) " +
           "AND (:search IS NULL OR :search = '' OR " +
           "     LOWER(e.empNo) LIKE LOWER(CONCAT('%', :search, '%')) OR " +
           "     LOWER(e.empName) LIKE LOWER(CONCAT('%', :search, '%')) OR " +
           "     LOWER(p.proposedGrade.grade) LIKE LOWER(CONCAT('%', :search, '%')))")
    Page<EmpWorkerGradePromotion> searchPromotions(
            @Param("search") String search,
            @Param("status") String status,
            @Param("level") Integer level,
            @Param("branchId") Integer branchId,
            @Param("departmentId") Integer departmentId,
            @Param("divisionId") Integer divisionId,
            Pageable pageable
    );

    long countByStatus(String status);

    @Query("SELECT COUNT(p) FROM EmpWorkerGradePromotion p WHERE p.status LIKE 'PENDING_%'")
    long countPending();
}
