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

    /** One employee's salary category and whether it earns overtime. */
    interface OvertimeCategoryRow {
        String getEmpNo();
        String getCategoryName();
        Boolean getOtEligible();
    }

    /**
     * The salary category each employee is paid under, resolved the way the overtime payout
     * resolves it: the active salary assignment first, the job detail's category otherwise. An
     * employee with neither earns overtime, as every employee did before categories decided it.
     */
    @Query(value = """
            SELECT e.emp_no AS empNo,
                   COALESCE(sa.category_name, jd.category_name) AS categoryName,
                   COALESCE(sa.ot_eligible, jd.ot_eligible, TRUE) AS otEligible
              FROM emp_master e
              LEFT JOIN LATERAL (
                    SELECT c.category_name, c.ot_eligible
                      FROM salary_assignment a
                      JOIN master_salary_category c ON c.id = a.category_id
                     WHERE a.emp_no = e.emp_no AND a.status = 'ACTIVE' AND a.effective_to IS NULL
                     ORDER BY a.effective_date DESC
                     LIMIT 1) sa ON TRUE
              LEFT JOIN LATERAL (
                    SELECT c.category_name, c.ot_eligible
                      FROM emp_job_detail j
                      JOIN master_salary_category c ON c.id = j.salary_category_fk
                     WHERE j.emp_no = e.emp_no
                     LIMIT 1) jd ON TRUE
             WHERE e.emp_no IN (:empNos)
            """, nativeQuery = true)
    java.util.List<OvertimeCategoryRow> findOvertimeCategories(@Param("empNos") java.util.Collection<String> empNos);
}
