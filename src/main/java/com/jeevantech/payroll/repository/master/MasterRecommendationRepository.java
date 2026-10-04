package com.jeevantech.payroll.repository.master;

import com.jeevantech.payroll.entity.master.MasterRecommendation;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface MasterRecommendationRepository extends JpaRepository<MasterRecommendation, Integer> {

    @Query("SELECT r FROM MasterRecommendation r WHERE " +
           "(CAST(:search AS text) IS NULL OR LOWER(r.name) LIKE LOWER(CONCAT('%', CAST(:search AS text), '%')) OR LOWER(r.phoneNumber) LIKE LOWER(CONCAT('%', CAST(:search AS text), '%')))")
    Page<MasterRecommendation> searchRecommendations(@Param("search") String search, Pageable pageable);

    @Query("SELECT r FROM MasterRecommendation r WHERE r.isActive = 1 ORDER BY r.name ASC")
    List<MasterRecommendation> findAllActive();

    boolean existsByNameIgnoreCase(String name);
}
