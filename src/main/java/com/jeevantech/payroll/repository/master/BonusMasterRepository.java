package com.jeevantech.payroll.repository.master;

import com.jeevantech.payroll.entity.master.BonusMaster;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface BonusMasterRepository extends JpaRepository<BonusMaster, Long>, JpaSpecificationExecutor<BonusMaster> {

    /** True when another bonus period of this branch/category overlaps [fromMonth, toMonth] (yyyy-MM compares as text). */
    @org.springframework.data.jpa.repository.Query("SELECT COUNT(b) > 0 FROM BonusMaster b WHERE b.branch.branchId = :branchId "
            + "AND b.salaryCategory.id = :categoryId AND b.fromMonth <= :toMonth AND b.toMonth >= :fromMonth "
            + "AND (:excludeId IS NULL OR b.id <> :excludeId)")
    boolean existsOverlappingPeriod(@org.springframework.data.repository.query.Param("branchId") Integer branchId,
                                    @org.springframework.data.repository.query.Param("categoryId") Integer categoryId,
                                    @org.springframework.data.repository.query.Param("fromMonth") String fromMonth,
                                    @org.springframework.data.repository.query.Param("toMonth") String toMonth,
                                    @org.springframework.data.repository.query.Param("excludeId") Long excludeId);

    boolean existsByBranch_BranchIdAndSalaryCategory_Id(Integer branchId, Integer salaryCategoryId);

    boolean existsByBranch_BranchIdAndSalaryCategory_IdAndIdNot(Integer branchId, Integer salaryCategoryId, Long id);

    @EntityGraph(attributePaths = {"branch", "salaryCategory"})
    Optional<BonusMaster> findWithDetailsById(Long id);

    @Override
    @EntityGraph(attributePaths = {"branch", "salaryCategory"})
    Page<BonusMaster> findAll(Specification<BonusMaster> spec, Pageable pageable);

    @EntityGraph(attributePaths = {"branch", "salaryCategory"})
    List<BonusMaster> findByBranch_Company_CompanyId(Integer companyId);

    @EntityGraph(attributePaths = {"branch", "salaryCategory"})
    Optional<BonusMaster> findByBranch_BranchIdAndSalaryCategory_Id(Integer branchId, Integer salaryCategoryId);
}