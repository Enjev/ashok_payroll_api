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
        // Fetched even though this screen never reads them.
        //
        // EmpMaster.fitnessDetail and benefitDetail are inverse-side @OneToOne. Hibernate cannot
        // honour LAZY on those without bytecode enhancement — it must run a SELECT just to learn
        // whether the row exists — so it was issuing two extra queries PER employee, 18 for a page
        // of ten. Both are to-one, so join-fetching them here costs two LEFT JOINs and cannot
        // multiply rows or disturb the SQL pagination above.
        "employee.fitnessDetail",
        "employee.benefitDetail"
        // The two additional-grade @ManyToMany collections are deliberately NOT fetched here.
        //
        // Join-fetching a collection together with a Pageable forces Hibernate to give up on SQL
        // pagination: it logs "firstResult/maxResults specified with collection fetch; applying in
        // memory", loads EVERY matching row with the full cartesian product of both collections,
        // and then slices the page in Java. That made one page of ten rows a ~6 second request.
        // Both collections carry @BatchSize(50) on the entity, so leaving them out lets Hibernate
        // batch-load them in a couple of extra round trips while the page itself is a real
        // LIMIT/OFFSET query. The to-one paths above are safe — they cannot multiply rows.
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
        // Fetched even though this screen never reads them.
        //
        // EmpMaster.fitnessDetail and benefitDetail are inverse-side @OneToOne. Hibernate cannot
        // honour LAZY on those without bytecode enhancement — it must run a SELECT just to learn
        // whether the row exists — so it was issuing two extra queries PER employee, 18 for a page
        // of ten. Both are to-one, so join-fetching them here costs two LEFT JOINs and cannot
        // multiply rows or disturb the SQL pagination above.
        "employee.fitnessDetail",
        "employee.benefitDetail"
        // The two additional-grade @ManyToMany collections are deliberately NOT fetched here.
        //
        // Join-fetching a collection together with a Pageable forces Hibernate to give up on SQL
        // pagination: it logs "firstResult/maxResults specified with collection fetch; applying in
        // memory", loads EVERY matching row with the full cartesian product of both collections,
        // and then slices the page in Java. That made one page of ten rows a ~6 second request.
        // Both collections carry @BatchSize(50) on the entity, so leaving them out lets Hibernate
        // batch-load them in a couple of extra round trips while the page itself is a real
        // LIMIT/OFFSET query. The to-one paths above are safe — they cannot multiply rows.
    })
    @Query("SELECT p FROM EmpWorkerGradePromotion p " +
           "JOIN p.employee e " +
           "LEFT JOIN e.jobDetail jd " +
           "WHERE (:status IS NULL OR :status = '' OR " +
           "      (:status = 'PENDING' AND p.status LIKE 'PENDING_%') OR " +
           // 'DECIDED' is what the Audit History asks for: requests that have actually been
           // settled. It is a history, so a request still moving through the levels does not
           // belong in it — and "Level 3 Pending Review" is not an audit entry.
           "      (:status = 'DECIDED' AND p.status IN ('APPROVED', 'REJECTED')) OR " +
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
