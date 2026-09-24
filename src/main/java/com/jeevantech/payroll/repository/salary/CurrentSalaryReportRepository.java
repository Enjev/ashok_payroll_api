package com.jeevantech.payroll.repository.salary;

import com.jeevantech.payroll.entity.salary.EmpSalaryAssignment;
import com.jeevantech.payroll.repository.salary.projection.CurrentSalaryReportRowProjection;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface CurrentSalaryReportRepository extends JpaRepository<EmpSalaryAssignment, Long> {

    @Query(value = "SELECT " +
            "  e.emp_no AS empNo, " +
            "  e.emp_name AS empName, " +
            "  COALESCE(dept_lookup.lookup_value, '-') AS department, " +
            "  COALESCE(div_lookup.lookup_value, '-') AS division, " +
            "  COALESCE(desig_lookup.lookup_value, '-') AS designation, " +
            "  COALESCE(msc.category_name, '-') AS salaryCategory, " +
            "  b.branch_id AS branchId, " +
            "  COALESCE(b.branch_name, '-') AS branchName, " +
            "  COALESCE(mwg.grade, '-') AS grade, " +
            "  COALESCE(sa.effective_date, ega.effective_date) AS dos, " +
            "  jd.date_of_joining AS doj, " +
            "  sa.id AS saId, " +
            "  sa.basic_salary AS saBasic, " +
            "  ega.total_salary AS egaTotal, " +
            "  ega.increment_salary AS egaIncrement " +
            "FROM emp_master e " +
            "LEFT JOIN emp_job_detail jd ON e.emp_no = jd.emp_no " +
            "LEFT JOIN master_common_lookup dept_lookup ON jd.department_fk = dept_lookup.lookup_id " +
            "LEFT JOIN master_common_lookup div_lookup ON jd.division_fk = div_lookup.lookup_id " +
            "LEFT JOIN master_common_lookup desig_lookup ON jd.designation_fk = desig_lookup.lookup_id " +
            "LEFT JOIN master_salary_category msc ON jd.salary_category_fk = msc.id " +
            "LEFT JOIN master_branch b ON jd.branch_id = b.branch_id " +
            "LEFT JOIN (" +
            "    SELECT DISTINCT ON (emp_no) id, emp_no, work_grade_id, effective_date, increment_salary, total_salary, status " +
            "    FROM emp_grade_assignment " +
            "    WHERE status = 'ACTIVE' " +
            "    ORDER BY emp_no, effective_date DESC, id DESC" +
            ") ega ON e.emp_no = ega.emp_no " +
            "LEFT JOIN master_work_grade mwg ON ega.work_grade_id = mwg.work_grade_id " +
            "LEFT JOIN (" +
            "    SELECT DISTINCT ON (emp_no) id, emp_no, category_id, basic_salary, increment_amount, effective_date, status " +
            "    FROM salary_assignment " +
            "    WHERE status = 'ACTIVE' " +
            "    ORDER BY emp_no, effective_date DESC, id DESC" +
            ") sa ON e.emp_no = sa.emp_no " +
            "WHERE e.status = 'ACTIVE' " +
            "  AND (:branchId IS NULL OR jd.branch_id = :branchId) " +
            "  AND (:divisionId IS NULL OR jd.division_fk = :divisionId) " +
            "  AND (:departmentId IS NULL OR jd.department_fk = :departmentId) " +
            "  AND (:designationId IS NULL OR jd.designation_fk = :designationId) " +
            "  AND (:salaryCategoryId IS NULL OR jd.salary_category_fk = :salaryCategoryId) " +
            "  AND (:grade IS NULL OR :grade = '' OR :grade = 'ALL' OR mwg.grade = :grade) " +
            "  AND (:searchTerm IS NULL OR :searchTerm = '' OR LOWER(e.emp_name) LIKE LOWER(CONCAT('%', :searchTerm, '%')) OR LOWER(e.emp_no) LIKE LOWER(CONCAT('%', :searchTerm, '%'))) " +
            "ORDER BY e.emp_no ASC",
            nativeQuery = true)
    List<CurrentSalaryReportRowProjection> findCurrentSalaryReport(
            @Param("branchId") Integer branchId,
            @Param("divisionId") Integer divisionId,
            @Param("departmentId") Integer departmentId,
            @Param("designationId") Integer designationId,
            @Param("salaryCategoryId") Integer salaryCategoryId,
            @Param("grade") String grade,
            @Param("searchTerm") String searchTerm);
}
