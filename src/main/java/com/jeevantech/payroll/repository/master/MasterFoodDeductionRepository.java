package com.jeevantech.payroll.repository.master;

import com.jeevantech.payroll.entity.master.MasterFoodDeduction;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface MasterFoodDeductionRepository extends JpaRepository<MasterFoodDeduction, Integer> {

    @Query(value = "SELECT r FROM MasterFoodDeduction r " +
           "LEFT JOIN FETCH r.salaryCategory " +
           "LEFT JOIN FETCH r.variable " +
           "WHERE (:categoryId IS NULL OR r.salaryCategory.id = :categoryId) AND " +
           "(:searchTerm IS NULL OR :searchTerm = '' OR " +
           "LOWER(r.variable.variableName) LIKE LOWER(CONCAT('%', :searchTerm, '%')) OR " +
           "LOWER(r.salaryCategory.categoryName) LIKE LOWER(CONCAT('%', :searchTerm, '%')))",
           countQuery = "SELECT count(r) FROM MasterFoodDeduction r " +
           "LEFT JOIN r.salaryCategory " +
           "LEFT JOIN r.variable " +
           "WHERE (:categoryId IS NULL OR r.salaryCategory.id = :categoryId) AND " +
           "(:searchTerm IS NULL OR :searchTerm = '' OR " +
           "LOWER(r.variable.variableName) LIKE LOWER(CONCAT('%', :searchTerm, '%')) OR " +
           "LOWER(r.salaryCategory.categoryName) LIKE LOWER(CONCAT('%', :searchTerm, '%')))")
    Page<MasterFoodDeduction> searchByTerm(@Param("searchTerm") String searchTerm, @Param("categoryId") Integer categoryId, Pageable pageable);

    /**
     * Bulk-fetch all active food deductions with salaryCategory JOIN FETCH to avoid N+1.
     * Used by the payroll engine during buildContext().
     */
    @Query("SELECT f FROM MasterFoodDeduction f LEFT JOIN FETCH f.salaryCategory WHERE f.status = 1")
    List<MasterFoodDeduction> findAllActive();

    List<MasterFoodDeduction> findBySalaryCategoryIdAndStatus(Integer salaryCategoryId, Integer status);
}
