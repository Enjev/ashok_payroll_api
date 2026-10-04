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

    /** Duplicate check for one employee/date/shift (a null shift matches a null shift). */
    @Query("SELECT COUNT(ema) > 0 FROM EmpMachineAssignment ema WHERE ema.empNo = :empNo AND ema.effectiveFrom = :date "
         + "AND ema.status = :status AND ((:shiftId IS NULL AND ema.shiftId IS NULL) OR ema.shiftId = :shiftId)")
    boolean existsByEmpNoAndEffectiveFromAndShiftIdAndStatus(@Param("empNo") String empNo, @Param("date") LocalDate date,
            @Param("shiftId") Integer shiftId, @Param("status") String status);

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
    @Query("SELECT ema FROM EmpMachineAssignment ema WHERE ema.empNo IN :empNos AND ema.effectiveFrom >= :startDate AND ema.effectiveFrom <= :endDate")
    List<EmpMachineAssignment> findByEmpNosAndAssignmentsBetween(
            @Param("empNos") java.util.Collection<String> empNos,
            @Param("startDate") LocalDate startDate, 
            @Param("endDate") LocalDate endDate);

    @EntityGraph(attributePaths = {"machineIds", "employee", "employee.jobDetail",
            "employee.jobDetail.division", "employee.jobDetail.department",
            "employee.jobDetail.salaryCategory", "employee.jobDetail.branch", "shift"})
    @Query("SELECT ema FROM EmpMachineAssignment ema WHERE ema.effectiveFrom >= :startDate AND ema.effectiveFrom <= :endDate")
    List<EmpMachineAssignment> findAllAssignmentsBetween(@Param("startDate") LocalDate startDate, @Param("endDate") LocalDate endDate);

    /**
     * Attendance days and the taps linked to them, for working out who came in on a date (see
     * {@code WorkDayArrivals}). Callers ask for the day before to the day after, because the date a
     * punch is filed under can be a day off from the date the person actually came in.
     *
     * <p>One row per linked tap (a day with no linked tap gives one row with a NULL tap), then one
     * row per morning tap (04:00-12:00) that is linked to no day at all, with the day columns NULL.
     * Columns: emp_no, attend_date, first_in_time, shift_id, shift_name, shift start_time,
     * punch_time, summary_id, last_out_time, device_id. The reader's registered type is looked up
     * from device_id; the direction a reader wrote into its own record is never read.
     */
    String ARRIVAL_CANDIDATES =
            "SELECT s.emp_no, s.attend_date, s.first_in_time, s.shift_id, ms.shift_name, ms.start_time, " +
            "       r.punch_time, s.summary_id, s.last_out_time, r.device_id " +
            "FROM emp_attend_daily_summary s " +
            "LEFT JOIN master_shift ms ON ms.id = s.shift_id " +
            "LEFT JOIN emp_attend_raw_punch r ON r.summary_id = s.summary_id " +
            "WHERE s.attend_date BETWEEN CAST(:from AS date) AND CAST(:to AS date) " +
            "  AND (s.first_in_time IS NOT NULL OR r.punch_time IS NOT NULL) " +
            "UNION ALL " +
            "SELECT u.emp_no, CAST(NULL AS date), CAST(NULL AS time), CAST(NULL AS integer), " +
            "       CAST(NULL AS varchar), CAST(NULL AS time), u.punch_time, CAST(NULL AS bigint), " +
            "       CAST(NULL AS time), u.device_id " +
            "FROM emp_attend_raw_punch u " +
            "WHERE u.summary_id IS NULL " +
            "  AND u.punch_time >= CAST(:from AS timestamp) " +
            "  AND u.punch_time < CAST(:to AS timestamp) + INTERVAL '1 day' " +
            "  AND CAST(u.punch_time AS time) >= TIME '04:00' AND CAST(u.punch_time AS time) < TIME '12:00' ";

    @Query(value = ARRIVAL_CANDIDATES, nativeQuery = true)
    List<Object[]> findArrivalCandidates(@Param("from") LocalDate from, @Param("to") LocalDate to);

    @Query(value = "SELECT * FROM (" + ARRIVAL_CANDIDATES + ") c WHERE c.emp_no = :empNo", nativeQuery = true)
    List<Object[]> findArrivalCandidatesForEmployee(@Param("empNo") String empNo,
                                                    @Param("from") LocalDate from,
                                                    @Param("to") LocalDate to);

    /**
     * The details the Work Management page shows for each employee: name, department, division,
     * grade and its capacities and job details, branch, designation. Nothing here comes from
     * attendance; the shift and punch-in columns (7, 8, 9) are left NULL for the service to fill in
     * from the employee's actual arrival. The column order is the one the service has always read.
     */
    @Query(value = "SELECT e.emp_no as empNo, " +
            "CONCAT(e.first_name, ' ', e.last_name) as empName, " +
            "d_emp.lookup_value as department, " +
            "dv_emp.lookup_value as division, " +
            "wg.grade as grade, " +
            "wc.capacity_name as workCapacity, " +
            "jd.job_name as jobDescription, " +
            "CAST(NULL AS VARCHAR) as shiftName, " +
            "CAST(NULL AS INTEGER) as shiftId, " +
            "CAST(NULL AS VARCHAR) as punchInTime, " +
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
            "LEFT JOIN emp_grade_assignment wga ON wga.emp_no = e.emp_no AND wga.effective_date <= CAST(:date AS date) AND wga.status = 'ACTIVE' " +
            "LEFT JOIN master_work_grade wg ON wg.work_grade_id = wga.work_grade_id " +
            "LEFT JOIN master_work_grade_capacity wgc ON wgc.work_grade_id = wg.work_grade_id " +
            "LEFT JOIN master_work_capacity wc ON wc.capacity_id = wgc.capacity_id " +
            "LEFT JOIN master_work_grade_job_detail wgjd ON wgjd.work_grade_id = wg.work_grade_id " +
            "LEFT JOIN master_job_detail jd ON jd.job_detail_id = wgjd.job_detail_id " +
            "LEFT JOIN emp_job_detail jd_emp ON jd_emp.emp_no = e.emp_no " +
            "LEFT JOIN master_common_lookup d_emp ON d_emp.lookup_id = jd_emp.department_fk " +
            "LEFT JOIN master_common_lookup dv_emp ON dv_emp.lookup_id = jd_emp.division_fk " +
            "LEFT JOIN master_branch b_emp ON b_emp.branch_id = jd_emp.branch_id " +
            "LEFT JOIN master_common_lookup desg_emp ON desg_emp.lookup_id = jd_emp.designation_fk " +
            "WHERE e.emp_no IN (:empNos)", nativeQuery = true)
    List<Object[]> findAssignmentDetailsForEmployees(@Param("empNos") java.util.Collection<String> empNos,
                                                     @Param("date") LocalDate date);


    @EntityGraph(attributePaths = {"machineIds", "shift"})
    @Query("SELECT ema FROM EmpMachineAssignment ema WHERE ema.empNo = :empNo AND ema.effectiveFrom >= :startDate AND ema.effectiveFrom <= :endDate ORDER BY ema.effectiveFrom DESC")
    List<EmpMachineAssignment> findByEmpNoAndDateRange(
            @Param("empNo") String empNo,
            @Param("startDate") LocalDate startDate,
            @Param("endDate") LocalDate endDate);
}
