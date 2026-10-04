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
           "LOWER(r.multiplier) LIKE LOWER(CONCAT('%', :searchTerm, '%'))) AND " +
           "(:categoryId IS NULL OR r.masterSalaryCategory.id = :categoryId) AND " +
           "(:entity IS NULL OR :entity = '' OR LOWER(r.salaryCategory) = LOWER(:entity))")
    Page<MasterRateMultiplier> searchByFilters(
            @Param("searchTerm") String searchTerm, 
            @Param("categoryId") Integer categoryId, 
            @Param("entity") String entity, 
            Pageable pageable);

    List<MasterRateMultiplier> findByStatus(Integer status);

    List<MasterRateMultiplier> findBySalaryCategoryAndStatus(String salaryCategory, Integer status);

    List<MasterRateMultiplier> findBySalaryCategoryAndMasterSalaryCategory_IdAndStatus(String salaryCategory, Integer categoryId, Integer status);

    List<MasterRateMultiplier> findBySalaryCategoryAndStatusAndMasterSalaryCategoryIsNull(String salaryCategory, Integer status);

    /** Global (no category) rules, latest updated first, so the fallback is deterministic. */
    List<MasterRateMultiplier> findBySalaryCategoryAndStatusAndMasterSalaryCategoryIsNullOrderByUpdatedDateTimeDescIdDesc(String salaryCategory, Integer status);

    /** Category rules for one category, latest updated first. */
    List<MasterRateMultiplier> findBySalaryCategoryAndMasterSalaryCategory_IdAndStatusOrderByUpdatedDateTimeDescIdDesc(String salaryCategory, Integer categoryId, Integer status);
}
