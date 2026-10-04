package com.jeevantech.payroll.repository.master;

import com.jeevantech.payroll.entity.master.MasterAttendanceReward;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface MasterAttendanceRewardRepository extends JpaRepository<MasterAttendanceReward, Integer> {

    @Query(value = "SELECT r FROM MasterAttendanceReward r " +
           "LEFT JOIN FETCH r.salaryCategory " +
           "LEFT JOIN FETCH r.variable " +
           "WHERE (:categoryId IS NULL OR r.salaryCategory.id = :categoryId) AND " +
           "(:searchTerm IS NULL OR :searchTerm = '' OR " +
           "LOWER(r.salaryCategory.categoryName) LIKE LOWER(CONCAT('%', :searchTerm, '%')) OR " +
           "LOWER(r.variable.variableName) LIKE LOWER(CONCAT('%', :searchTerm, '%')))",
           countQuery = "SELECT count(r) FROM MasterAttendanceReward r " +
           "LEFT JOIN r.salaryCategory " +
           "LEFT JOIN r.variable " +
           "WHERE (:categoryId IS NULL OR r.salaryCategory.id = :categoryId) AND " +
           "(:searchTerm IS NULL OR :searchTerm = '' OR " +
           "LOWER(r.salaryCategory.categoryName) LIKE LOWER(CONCAT('%', :searchTerm, '%')) OR " +
           "LOWER(r.variable.variableName) LIKE LOWER(CONCAT('%', :searchTerm, '%')))")
    Page<MasterAttendanceReward> searchByTerm(@Param("searchTerm") String searchTerm, @Param("categoryId") Integer categoryId, Pageable pageable);

    /**
     * Bulk-fetch all active attendance rewards with salaryCategory JOIN FETCH to avoid N+1.
     * Used by the payroll engine during buildContext().
     */
    @Query("SELECT r FROM MasterAttendanceReward r LEFT JOIN FETCH r.salaryCategory WHERE r.status = :status")
    List<MasterAttendanceReward> findByStatus(@Param("status") Integer status);

    /** Active bands of one category, for overlap validation (reads that category only, not the table). */
    @Query("SELECT r FROM MasterAttendanceReward r WHERE r.salaryCategory.id = :categoryId AND r.status = 1")
    List<MasterAttendanceReward> findActiveByCategoryId(@Param("categoryId") Integer categoryId);
}
