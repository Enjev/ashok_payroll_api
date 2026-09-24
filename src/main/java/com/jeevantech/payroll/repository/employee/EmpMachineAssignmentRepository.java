package com.jeevantech.payroll.repository.employee;

import com.jeevantech.payroll.entity.employee.EmpMachineAssignment;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.util.List;

@Repository
public interface EmpMachineAssignmentRepository extends JpaRepository<EmpMachineAssignment, Long> {

    /**
     * Active assignments for a date (any shift).
     * Includes BOTH pending-performance and completed, so that assigned employees
     * are excluded from Tab 1 (unassigned list).
     */
    @EntityGraph(attributePaths = {"machineIds"})
    @Query("SELECT ema FROM EmpMachineAssignment ema WHERE ema.effectiveFrom = :date")
    List<EmpMachineAssignment> findActiveAssignmentsForDate(@Param("date") LocalDate date);

    /**
     * Active assignments for a specific date AND shift.
     * Used for machine availability checks and unassigned-employee filtering.
     */
    @EntityGraph(attributePaths = {"machineIds"})
    @Query("SELECT ema FROM EmpMachineAssignment ema WHERE ema.effectiveFrom = :date AND ema.shiftId = :shiftId")
    List<EmpMachineAssignment> findActiveAssignmentsForDateAndShift(@Param("date") LocalDate date, @Param("shiftId") Integer shiftId);

    /**
     * Tab 2 — Pending performance: assigned today but performance not yet logged.
     */
    @EntityGraph(attributePaths = {"machineIds"})
    @Query("SELECT ema FROM EmpMachineAssignment ema WHERE ema.effectiveFrom = :date AND (ema.performance IS NULL OR ema.performance = '')")
    List<EmpMachineAssignment> findPendingPerformanceAssignmentsForDate(@Param("date") LocalDate date);

    /**
     * Tab 3 — Completed shifts: assigned on the given date AND performance is logged.
     */
    @EntityGraph(attributePaths = {"machineIds"})
    @Query("SELECT ema FROM EmpMachineAssignment ema WHERE ema.effectiveFrom = :date AND ema.performance IS NOT NULL AND ema.performance != ''")
    List<EmpMachineAssignment> findCompletedAssignmentsForDate(@Param("date") LocalDate date);

    /**
     * Report range query — completed assignments between two dates.
     */
    @EntityGraph(attributePaths = {"machineIds"})
    @Query("SELECT ema FROM EmpMachineAssignment ema WHERE ema.performance IS NOT NULL AND ema.performance != '' AND ema.effectiveFrom >= :startDate AND ema.effectiveFrom <= :endDate")
    List<EmpMachineAssignment> findCompletedAssignmentsBetween(@Param("startDate") LocalDate startDate, @Param("endDate") LocalDate endDate);

    /**
     * Work Validation Report — ALL assignments (pending + completed) between two dates.
     * Used to detect employees who were assigned but never punched in.
     */
    @EntityGraph(attributePaths = {"machineIds", "employee", "employee.jobDetail",
            "employee.jobDetail.division", "employee.jobDetail.department",
            "employee.jobDetail.salaryCategory", "employee.jobDetail.branch", "shift"})
    @Query("SELECT ema FROM EmpMachineAssignment ema WHERE ema.effectiveFrom >= :startDate AND ema.effectiveFrom <= :endDate")
    List<EmpMachineAssignment> findAllAssignmentsBetween(@Param("startDate") LocalDate startDate, @Param("endDate") LocalDate endDate);

    @Query(value = "SELECT e.emp_no as empNo, " +
            "CONCAT(e.first_name, ' ', e.last_name) as empName, " +
            "d_emp.lookup_value as department, " +
            "dv_emp.lookup_value as division, " +
            "wg.grade as grade, " +
            "wc.capacity_name as workCapacity, " +
            "jd.job_name as jobDescription, " +
            "s.shift_name as shiftName, " +
            "s.id as shiftId, " +
            "CAST(COALESCE(att.first_in_time, early_punch.punch_time::time) AS VARCHAR) as punchInTime, " +
            "CAST(wg.efficiency AS VARCHAR) as displayEfficiency, " +
            "jd_emp.branch_id as branchId, " +
            "b_emp.branch_name as branchName, " +
            "jd_emp.designation_fk as designationId, " +
            "desg_emp.lookup_value as designationName, " +
            "jd_emp.department_fk as departmentId, " +
            "wgc.capacity_id as workCapacityId, " +
            "wgjd.job_detail_id as jobDetailId, " +
            "wga.skill as skill " +
            "FROM emp_master e " +
            // Removed: AND att.first_in_time IS NOT NULL — that was hiding early-shift employees
            "JOIN emp_attend_daily_summary att ON att.emp_no = e.emp_no AND att.attend_date = CAST(:date AS date) " +
            // Lateral: find earliest IN punch before 06:00 on the requested date (early Shift-1 arrivals)
            "LEFT JOIN LATERAL (" +
            "  SELECT r.punch_time FROM emp_attend_raw_punch r " +
            "  WHERE r.emp_no = e.emp_no " +
            "    AND r.punch_time::date = CAST(:date AS date) " +
            "    AND r.punch_time::time < '06:00:00' " +
            "    AND r.punch_direction = 'IN' " +
            "  ORDER BY r.punch_time ASC LIMIT 1" +
            ") early_punch ON TRUE " +
            "LEFT JOIN emp_grade_assignment wga ON wga.emp_no = e.emp_no AND wga.effective_date <= CAST(:date AS date) AND wga.status = 'ACTIVE' " +
            "LEFT JOIN master_work_grade wg ON wg.work_grade_id = wga.work_grade_id " +
            "LEFT JOIN master_work_grade_capacity wgc ON wgc.work_grade_id = wg.work_grade_id " +
            "LEFT JOIN master_work_capacity wc ON wc.capacity_id = wgc.capacity_id " +
            "LEFT JOIN master_work_grade_job_detail wgjd ON wgjd.work_grade_id = wg.work_grade_id " +
            "LEFT JOIN master_job_detail jd ON jd.job_detail_id = wgjd.job_detail_id " +
            "LEFT JOIN master_shift s ON s.id = att.shift_id " +
            "LEFT JOIN emp_job_detail jd_emp ON jd_emp.emp_no = e.emp_no " +
            "LEFT JOIN master_common_lookup d_emp ON d_emp.lookup_id = jd_emp.department_fk " +
            "LEFT JOIN master_common_lookup dv_emp ON dv_emp.lookup_id = jd_emp.division_fk " +
            "LEFT JOIN master_branch b_emp ON b_emp.branch_id = jd_emp.branch_id " +
            "LEFT JOIN master_common_lookup desg_emp ON desg_emp.lookup_id = jd_emp.designation_fk " +
            // Only show employees who actually punched in (either normally or as early Shift-1 punch)
            "WHERE att.first_in_time IS NOT NULL OR early_punch.punch_time IS NOT NULL " +
            "ORDER BY COALESCE(att.first_in_time, early_punch.punch_time::time) DESC", nativeQuery = true)
    List<Object[]> findPunchedInEmployeesForDate(@Param("date") LocalDate date);

    @Query(value = "SELECT e.emp_no as empNo, " +
            "CONCAT(e.first_name, ' ', e.last_name) as empName, " +
            "d_emp.lookup_value as department, " +
            "dv_emp.lookup_value as division, " +
            "wg.grade as grade, " +
            "wc.capacity_name as workCapacity, " +
            "jd.job_name as jobDescription, " +
            "s.shift_name as shiftName, " +
            "s.id as shiftId, " +
            "CAST(COALESCE(att.first_in_time, early_punch.punch_time::time) AS VARCHAR) as punchInTime, " +
            "CAST(wg.efficiency AS VARCHAR) as displayEfficiency, " +
            "jd_emp.branch_id as branchId, " +
            "b_emp.branch_name as branchName, " +
            "jd_emp.designation_fk as designationId, " +
            "desg_emp.lookup_value as designationName, " +
            "jd_emp.department_fk as departmentId, " +
            "wgc.capacity_id as workCapacityId, " +
            "wgjd.job_detail_id as jobDetailId, " +
            "wga.skill as skill " +
            "FROM emp_master e " +
            "LEFT JOIN emp_attend_daily_summary att ON att.emp_no = e.emp_no AND att.attend_date = CAST(:date AS date) " +
            "LEFT JOIN LATERAL (" +
            "  SELECT r.punch_time FROM emp_attend_raw_punch r " +
            "  WHERE r.emp_no = e.emp_no " +
            "    AND r.punch_time::date = CAST(:date AS date) " +
            "    AND r.punch_time::time < '06:00:00' " +
            "    AND r.punch_direction = 'IN' " +
            "  ORDER BY r.punch_time ASC LIMIT 1" +
            ") early_punch ON TRUE " +
            "LEFT JOIN emp_grade_assignment wga ON wga.emp_no = e.emp_no AND wga.effective_date <= CAST(:date AS date) AND wga.status = 'ACTIVE' " +
            "LEFT JOIN master_work_grade wg ON wg.work_grade_id = wga.work_grade_id " +
            "LEFT JOIN master_work_grade_capacity wgc ON wgc.work_grade_id = wg.work_grade_id " +
            "LEFT JOIN master_work_capacity wc ON wc.capacity_id = wgc.capacity_id " +
            "LEFT JOIN master_work_grade_job_detail wgjd ON wgjd.work_grade_id = wg.work_grade_id " +
            "LEFT JOIN master_job_detail jd ON jd.job_detail_id = wgjd.job_detail_id " +
            "LEFT JOIN master_shift s ON s.id = att.shift_id " +
            "LEFT JOIN emp_job_detail jd_emp ON jd_emp.emp_no = e.emp_no " +
            "LEFT JOIN master_common_lookup d_emp ON d_emp.lookup_id = jd_emp.department_fk " +
            "LEFT JOIN master_common_lookup dv_emp ON dv_emp.lookup_id = jd_emp.division_fk " +
            "LEFT JOIN master_branch b_emp ON b_emp.branch_id = jd_emp.branch_id " +
            "LEFT JOIN master_common_lookup desg_emp ON desg_emp.lookup_id = jd_emp.designation_fk " +
            "WHERE e.emp_no = :empNo " +
            "ORDER BY COALESCE(att.first_in_time, early_punch.punch_time::time) DESC", nativeQuery = true)
    List<Object[]> findPunchedInEmployeeByEmpNoAndDate(@Param("empNo") String empNo, @Param("date") LocalDate date);

    @EntityGraph(attributePaths = {"machineIds", "shift"})
    @Query("SELECT ema FROM EmpMachineAssignment ema WHERE ema.empNo = :empNo AND ema.effectiveFrom >= :startDate AND ema.effectiveFrom <= :endDate ORDER BY ema.effectiveFrom DESC")
    List<EmpMachineAssignment> findByEmpNoAndDateRange(
            @Param("empNo") String empNo,
            @Param("startDate") LocalDate startDate,
            @Param("endDate") LocalDate endDate);
}
