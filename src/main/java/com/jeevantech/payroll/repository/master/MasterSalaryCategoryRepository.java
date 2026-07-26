package com.jeevantech.payroll.repository.master;

import com.jeevantech.payroll.entity.master.MasterSalaryCategory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface MasterSalaryCategoryRepository extends JpaRepository<MasterSalaryCategory, Integer> {
    Optional<MasterSalaryCategory> findByCategoryName(String categoryName);
    
    /**
     * Search salary categories with case-insensitive search on category name.
     */
    @Query("SELECT sc FROM MasterSalaryCategory sc " +
           "WHERE (:searchTerm IS NULL OR :searchTerm = '' OR " +
           "       LOWER(sc.categoryName) LIKE LOWER(CONCAT('%', :searchTerm, '%')))")
    Page<MasterSalaryCategory> searchCategories(
        @Param("searchTerm") String searchTerm,
        Pageable pageable
    );

    java.util.List<MasterSalaryCategory> findByCategoryNameIn(@org.springframework.data.repository.query.Param("categoryNames") java.util.Collection<String> categoryNames);
}
