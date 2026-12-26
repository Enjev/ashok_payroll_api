package com.jeevantech.payroll.repository.tams;

import com.jeevantech.payroll.entity.tams.EmpAttendRawPunch;
import com.jeevantech.payroll.repository.tams.projection.AutomaticReportRowProjection;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.util.List;

@Repository
public interface AutomaticReportRepository extends JpaRepository<EmpAttendRawPunch, Long> {

    @Query(value = "SELECT " +
            "  p.punch_id AS punchId, " +
            "  p.emp_no AS empNo, " +
            "  e.emp_name AS empName, " +
            "  COALESCE(msc.category_name, '-') AS salaryCategory, " +
            "  COALESCE(div_lookup.lookup_value, '-') AS division, " +
            "  COALESCE(dept_lookup.lookup_value, '-') AS department, " +
            "  COALESCE(desig_lookup.lookup_value, '-') AS designation, " +
            "  b.branch_id AS branchId, " +
            "  COALESCE(b.branch_name, '-') AS branchName, " +
            "  ms.id AS shiftId, " +
            "  COALESCE(ms.shift_name, '-') AS shiftName, " +
            "  p.punch_time AS punchTime, " +
            "  p.punch_direction AS punchDirection, " +
            "  p.device_id AS deviceId, " +
            "  COALESCE(NULLIF(dev.device_name, ''), NULLIF(p.punch_location, ''), NULLIF(p.device_id, ''), 'Biometric Device') AS deviceName, " +
            "  p.punch_location AS punchLocation, " +
            "  p.punch_source AS punchSource " +
            "FROM emp_attend_raw_punch p " +
            "JOIN emp_master e ON p.emp_no = e.emp_no " +
            "LEFT JOIN emp_job_detail jd ON e.emp_no = jd.emp_no " +
            "LEFT JOIN master_salary_category msc ON jd.salary_category_fk = msc.id " +
            "LEFT JOIN master_common_lookup div_lookup ON jd.division_fk = div_lookup.lookup_id " +
            "LEFT JOIN master_common_lookup dept_lookup ON jd.department_fk = dept_lookup.lookup_id " +
            "LEFT JOIN master_common_lookup desig_lookup ON jd.designation_fk = desig_lookup.lookup_id " +
            "LEFT JOIN master_branch b ON COALESCE(p.branch_id, jd.branch_id) = b.branch_id " +
            "LEFT JOIN emp_attend_daily_summary ds ON (p.summary_id = ds.summary_id OR (p.summary_id IS NULL AND p.emp_no = ds.emp_no AND CAST(p.punch_time AS DATE) = ds.attend_date)) " +
            "LEFT JOIN master_shift ms ON ds.shift_id = ms.id " +
            // A punch names its machine by serial, by machine number ("eSSL-21") or by row id. A serial
            // match wins; a live machine wins over an archived one that once had the same number.
            "LEFT JOIN LATERAL (SELECT ad.device_name FROM attendance_devices ad " +
            "    WHERE ad.essl_serial = p.device_id OR ('eSSL-' || ad.essl_serial) = p.device_id " +
            "       OR ('eSSL-' || ad.device_no) = p.device_id OR CAST(ad.device_id AS VARCHAR) = p.device_id " +
            "    ORDER BY CASE WHEN ad.essl_serial = p.device_id OR ('eSSL-' || ad.essl_serial) = p.device_id THEN 0 ELSE 1 END, " +
            "             CASE WHEN ad.status = 'ARCHIVED' THEN 1 ELSE 0 END, ad.device_id " +
            "    LIMIT 1) dev ON true " +
            "WHERE CAST(p.punch_time AS DATE) BETWEEN :startDate AND :endDate " +
            "  AND (:branchId IS NULL OR COALESCE(p.branch_id, jd.branch_id) = :branchId) " +
            "  AND (:divisionId IS NULL OR jd.division_fk = :divisionId) " +
            "  AND (:departmentId IS NULL OR jd.department_fk = :departmentId) " +
            "  AND (:designationId IS NULL OR jd.designation_fk = :designationId) " +
            "  AND (:salaryCategoryId IS NULL OR jd.salary_category_fk = :salaryCategoryId) " +
            "  AND (:shiftId IS NULL OR ds.shift_id = :shiftId) " +
            "  AND (:punchDirection IS NULL OR :punchDirection = '' OR p.punch_direction = :punchDirection) " +
            "  AND (:searchTerm IS NULL OR :searchTerm = '' OR LOWER(e.emp_name) LIKE LOWER(CONCAT('%', :searchTerm, '%')) OR LOWER(p.emp_no) LIKE LOWER(CONCAT('%', :searchTerm, '%'))) " +
            "  AND (:deviceFilter = FALSE OR p.device_id IN (:deviceKeys)) " +
            "ORDER BY p.punch_time DESC",
            nativeQuery = true)
    List<AutomaticReportRowProjection> findRawPunchesForReport(
            @Param("startDate") LocalDate startDate,
            @Param("endDate") LocalDate endDate,
            @Param("branchId") Integer branchId,
            @Param("divisionId") Integer divisionId,
            @Param("departmentId") Integer departmentId,
            @Param("designationId") Integer designationId,
            @Param("salaryCategoryId") Integer salaryCategoryId,
            @Param("shiftId") Integer shiftId,
            @Param("punchDirection") String punchDirection,
            @Param("searchTerm") String searchTerm,
            @Param("deviceFilter") boolean deviceFilter,
            @Param("deviceKeys") List<String> deviceKeys);
}
