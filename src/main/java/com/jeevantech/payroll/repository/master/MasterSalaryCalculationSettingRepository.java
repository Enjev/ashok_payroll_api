package com.jeevantech.payroll.repository.master;

import com.jeevantech.payroll.entity.master.MasterSalaryCalculationSetting;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface MasterSalaryCalculationSettingRepository extends JpaRepository<MasterSalaryCalculationSetting, Integer> {

    Optional<MasterSalaryCalculationSetting> findBySalaryCategoryId(Integer salaryCategoryId);

    @Query("SELECT s FROM MasterSalaryCalculationSetting s " +
           "WHERE (CAST(:search AS text) IS NULL OR LOWER(s.salaryCategory.categoryName) LIKE LOWER(CONCAT('%', CAST(:search AS text), '%')))")
    Page<MasterSalaryCalculationSetting> searchSalaryCalculationSettings(@Param("search") String search, Pageable pageable);
}
