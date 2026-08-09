package com.jeevantech.payroll.repository.master;

import com.jeevantech.payroll.entity.master.MasterFoodDeduction;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

@Repository
public interface MasterFoodDeductionRepository extends JpaRepository<MasterFoodDeduction, Integer> {

    @Query("SELECT r FROM MasterFoodDeduction r WHERE " +
           "(:categoryId IS NULL OR r.salaryCategory.id = :categoryId) AND " +
           "(:searchTerm IS NULL OR :searchTerm = '' OR " +
           "LOWER(r.variable.variableName) LIKE LOWER(CONCAT('%', :searchTerm, '%')) OR " +
           "LOWER(r.salaryCategory.categoryName) LIKE LOWER(CONCAT('%', :searchTerm, '%')))")
    Page<MasterFoodDeduction> searchByTerm(@Param("searchTerm") String searchTerm, @Param("categoryId") Integer categoryId, Pageable pageable);
}
