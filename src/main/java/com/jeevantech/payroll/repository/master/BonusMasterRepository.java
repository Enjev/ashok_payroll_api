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