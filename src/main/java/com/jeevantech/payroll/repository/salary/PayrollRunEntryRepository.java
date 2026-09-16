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

    @Query(value = "SELECT e.emp_no, pr.pay_month, " +
                   "COALESCE(SUM(lines.bonus_earning), 0) AS bonus_earning, " +
                   "COALESCE(SUM(e.gross_earnings), 0) AS gross_earning, " +
                   "COALESCE(SUM(e.worked_days), 0) AS worked_days, " +
                   "COALESCE(SUM(COALESCE(e.worked_days, 0) + COALESCE(e.week_off_days, 0) + COALESCE(e.holiday_days, 0) + COALESCE(e.holiday_worked_days, 0) + COALESCE(e.paid_leave_days, 0)), 0) AS total_worked_days " +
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
                   "AND pr.status != 'DELETED' " +
                   "GROUP BY e.emp_no, pr.pay_month " +
                   "ORDER BY e.emp_no, pr.pay_month", nativeQuery = true)
    List<Object[]> findEarningsByEmpNosAndPayMonths(@Param("empNos") List<String> empNos, @Param("payMonths") List<String> payMonths);
}
