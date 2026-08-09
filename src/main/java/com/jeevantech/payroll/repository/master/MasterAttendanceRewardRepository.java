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

    @Query("SELECT r FROM MasterAttendanceReward r WHERE " +
           "(:categoryId IS NULL OR r.salaryCategory.id = :categoryId) AND " +
           "(:searchTerm IS NULL OR :searchTerm = '' OR " +
           "LOWER(r.salaryCategory.categoryName) LIKE LOWER(CONCAT('%', :searchTerm, '%')) OR " +
           "LOWER(r.variable.variableName) LIKE LOWER(CONCAT('%', :searchTerm, '%')))")
    Page<MasterAttendanceReward> searchByTerm(@Param("searchTerm") String searchTerm, @Param("categoryId") Integer categoryId, Pageable pageable);

    List<MasterAttendanceReward> findByStatus(Integer status);
}
