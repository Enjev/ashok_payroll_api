package com.jeevantech.payroll.repository.salary;

import com.jeevantech.payroll.entity.salary.PayrollRunEntry;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface PayrollRunEntryRepository extends JpaRepository<PayrollRunEntry, Long> {

    List<PayrollRunEntry> findByPayrollRun_Id(Long runId);

    Optional<PayrollRunEntry> findByPayrollRun_IdAndEmployee_EmpNo(Long runId, String empNo);

    /**
     * Bonus base: only PUBLISHED, active runs. A draft, computed or approved rerun must not be counted
     * (a month with a published run and a draft rerun would otherwise be double-counted). At most one
     * active run exists per (pay_month, run_type), so each month contributes once per run type.
     */
    @Query(value = "SELECT e.emp_no, pr.pay_month, " +
                   "COALESCE(SUM(lines.bonus_earning), 0) AS bonus_earning, " +
                   "COALESCE(SUM(e.gross_earnings), 0) AS gross_earning, " +
                   "COALESCE(SUM(COALESCE(e.worked_days, 0) + COALESCE(e.holiday_worked_days, 0)), 0) AS worked_days, " +
                   "COALESCE(SUM(COALESCE(e.worked_days, 0) + COALESCE(e.holiday_worked_days, 0)), 0) AS total_worked_days " +
                   "FROM payroll_run_entry e " +
                   "JOIN payroll_run pr ON e.run_id = pr.id " +
                   "LEFT JOIN ( " +
                   "    SELECT l.entry_id, " +
                   "           COALESCE(SUM(CASE WHEN mv.bonus IS TRUE THEN l.amount ELSE 0 END), 0) AS bonus_earning " +
                   "    FROM payroll_run_entry_line l " +
                   "    JOIN payroll_run_entry sub_e ON l.entry_id = sub_e.id " +
                   "    LEFT JOIN master_variable mv ON (l.variable_id = mv.id OR (l.variable_id IS NULL AND LOWER(TRIM(l.variable_name)) = LOWER(TRIM(mv.variable_name)))) " +
                   "    WHERE sub_e.emp_no IN :empNos " +
                   "    GROUP BY l.entry_id " +
                   ") lines ON lines.entry_id = e.id " +
                   "WHERE e.emp_no IN :empNos " +
                   "AND pr.pay_month IN :payMonths " +
                   "AND pr.is_active = true " +
                   "AND pr.status = 'PUBLISHED' " +
                   "GROUP BY e.emp_no, pr.pay_month " +
                   "ORDER BY e.emp_no, pr.pay_month", nativeQuery = true)
    List<Object[]> findEarningsByEmpNosAndPayMonths(@Param("empNos") List<String> empNos, @Param("payMonths") List<String> payMonths);


    @Query(value = "SELECT e.run_id, " +
                   "STRING_AGG(DISTINCT CAST(j.branch_id AS text), ',') as branch_ids, " +
                   "STRING_AGG(DISTINCT CAST(j.salary_category_fk AS text), ',') as category_ids, " +
                   "COUNT(DISTINCT e.id) as emp_count, " +
                   "STRING_AGG(DISTINCT CAST(j.division_fk AS text), ',') as division_ids, " +
                   "STRING_AGG(DISTINCT CAST(j.department_fk AS text), ',') as department_ids, " +
                   "STRING_AGG(DISTINCT CAST(j.designation_fk AS text), ',') as designation_ids, " +
                   "STRING_AGG(DISTINCT LOWER(CONCAT(e.emp_no, ' ', COALESCE(m.emp_name, ''))), ';') as emp_search " +
                   "FROM payroll_run_entry e " +
                   "LEFT JOIN emp_job_detail j ON e.emp_no = j.emp_no " +
                   "LEFT JOIN emp_master m ON e.emp_no = m.emp_no " +
                   "GROUP BY e.run_id", nativeQuery = true)
    List<Object[]> findRunBranchAndCategorySummary();
}

