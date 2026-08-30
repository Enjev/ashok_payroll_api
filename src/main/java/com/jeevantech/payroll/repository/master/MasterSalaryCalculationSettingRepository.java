package com.jeevantech.payroll.repository.master;

import com.jeevantech.payroll.entity.master.MasterSalaryCalculationSetting;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface MasterSalaryCalculationSettingRepository extends JpaRepository<MasterSalaryCalculationSetting, Integer> {

    Optional<MasterSalaryCalculationSetting> findBySalaryCategoryId(Integer salaryCategoryId);

    /**
     * Bulk load the salary-type and denominator settings for a payroll run.
     *
     * <p><b>Until now this table was CRUD-only — the salary engine never read it</b>, so the whole
     * Salary Calculation Settings screen was inert: choosing ACTUAL_MONTH_DAYS or FIXED_26_DAYS had
     * no effect on any payslip, and DAILY was not even offered. This is the query that connects it.</p>
     */
    @Query("SELECT s FROM MasterSalaryCalculationSetting s JOIN FETCH s.salaryCategory c "
         + "WHERE s.isActive = true AND c.id IN :categoryIds")
    List<MasterSalaryCalculationSetting> findActiveByCategoryIdIn(@Param("categoryIds") List<Integer> categoryIds);

    @Query("SELECT s FROM MasterSalaryCalculationSetting s " +
           "WHERE (CAST(:search AS text) IS NULL OR LOWER(s.salaryCategory.categoryName) LIKE LOWER(CONCAT('%', CAST(:search AS text), '%')))")
    Page<MasterSalaryCalculationSetting> searchSalaryCalculationSettings(@Param("search") String search, Pageable pageable);
}
