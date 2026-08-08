package com.jeevantech.payroll.repository.master;

import com.jeevantech.payroll.entity.master.MasterRateMultiplier;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface MasterRateMultiplierRepository extends JpaRepository<MasterRateMultiplier, Integer> {

    @Query("SELECT r FROM MasterRateMultiplier r WHERE " +
           "(:searchTerm IS NULL OR :searchTerm = '' OR " +
           "LOWER(r.salaryCategory) LIKE LOWER(CONCAT('%', :searchTerm, '%')) OR " +
           "LOWER(r.multiplier) LIKE LOWER(CONCAT('%', :searchTerm, '%')))")
    Page<MasterRateMultiplier> searchByTerm(@Param("searchTerm") String searchTerm, Pageable pageable);

    List<MasterRateMultiplier> findByStatus(Integer status);
}
