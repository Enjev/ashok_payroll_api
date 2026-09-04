package com.jeevantech.payroll.repository.master;

import com.jeevantech.payroll.entity.master.MasterTravelDeduction;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import java.util.List;

@Repository
public interface MasterTravelDeductionRepository extends JpaRepository<MasterTravelDeduction, Integer> {

    @Query("SELECT r FROM MasterTravelDeduction r LEFT JOIN FETCH r.salaryCategory WHERE r.status = 1")
    List<MasterTravelDeduction> findAllActive();

    List<MasterTravelDeduction> findBySalaryCategoryIdAndStatus(Integer salaryCategoryId, Integer status);

    @Query(value = "SELECT r FROM MasterTravelDeduction r " +
           "LEFT JOIN FETCH r.salaryCategory " +
           "LEFT JOIN FETCH r.variable " +
           "WHERE (:categoryId IS NULL OR r.salaryCategory.id = :categoryId) AND " +
           "(:searchTerm IS NULL OR :searchTerm = '' OR " +
           "LOWER(r.variable.variableName) LIKE LOWER(CONCAT('%', :searchTerm, '%')) OR " +
           "LOWER(r.salaryCategory.categoryName) LIKE LOWER(CONCAT('%', :searchTerm, '%')) OR " +
           "LOWER(r.distanceType) LIKE LOWER(CONCAT('%', :searchTerm, '%')))",
           countQuery = "SELECT count(r) FROM MasterTravelDeduction r " +
           "LEFT JOIN r.salaryCategory " +
           "LEFT JOIN r.variable " +
           "WHERE (:categoryId IS NULL OR r.salaryCategory.id = :categoryId) AND " +
           "(:searchTerm IS NULL OR :searchTerm = '' OR " +
           "LOWER(r.variable.variableName) LIKE LOWER(CONCAT('%', :searchTerm, '%')) OR " +
           "LOWER(r.salaryCategory.categoryName) LIKE LOWER(CONCAT('%', :searchTerm, '%')) OR " +
           "LOWER(r.distanceType) LIKE LOWER(CONCAT('%', :searchTerm, '%')))")
    Page<MasterTravelDeduction> searchByTerm(@Param("searchTerm") String searchTerm, @Param("categoryId") Integer categoryId, Pageable pageable);
}
