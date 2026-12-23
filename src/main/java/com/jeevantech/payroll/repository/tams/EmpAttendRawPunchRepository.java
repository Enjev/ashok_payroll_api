package com.jeevantech.payroll.repository.tams;

import com.jeevantech.payroll.entity.tams.EmpAttendRawPunch;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

@Repository
public interface EmpAttendRawPunchRepository extends JpaRepository<EmpAttendRawPunch, Long> {

    List<EmpAttendRawPunch> findByEmployeeEmpNoOrderByPunchTimeAsc(String empNo);

    Optional<EmpAttendRawPunch> findTopByEmployeeEmpNoOrderByPunchTimeDesc(String empNo);

    @Query("SELECT p FROM EmpAttendRawPunch p WHERE p.employee.empNo = :empNo AND " +
           "DATE(p.punchTime) = :date ORDER BY p.punchTime ASC")
    List<EmpAttendRawPunch> findByEmployeeAndDate(@Param("empNo") String empNo, @Param("date") LocalDate date);

    @Query("SELECT p FROM EmpAttendRawPunch p WHERE p.employee.empNo = :empNo AND " +
           "p.punchTime BETWEEN :startTime AND :endTime ORDER BY p.punchTime ASC")
    List<EmpAttendRawPunch> findByEmployeeAndTimeRange(
            @Param("empNo") String empNo,
            @Param("startTime") LocalDateTime startTime,
            @Param("endTime") LocalDateTime endTime);

    @Query("SELECT p FROM EmpAttendRawPunch p WHERE p.branch.branchId = :branchId AND " +
           "DATE(p.punchTime) = :date ORDER BY p.punchTime ASC")
    List<EmpAttendRawPunch> findByBranchAndDate(@Param("branchId") Integer branchId, @Param("date") LocalDate date);

    List<EmpAttendRawPunch> findByDailySummarySummaryId(Long summaryId);

    /** The taps linked to any of these days, for showing their work sessions in one query. */
    @Query("SELECT p FROM EmpAttendRawPunch p WHERE p.dailySummary.summaryId IN :summaryIds")
    List<EmpAttendRawPunch> findByDailySummaryIds(@Param("summaryIds") java.util.Collection<Long> summaryIds);

    /**
     * Duplicate protection (legacy): checks emp + punchTime only.
     * Retained for backward compatibility with manual punch recording.
     */
    boolean existsByEmployee_EmpNoAndPunchTime(String empNo, java.time.LocalDateTime punchTime);

    /**
     * Duplicate protection (eSSL sync): checks emp + device + punchTime.
     * Matches the unique punch identity defined in attendance-sync-procedure.md:
     *   "combine employee code + device serial number + punch time into one unique string."
     * Device serial is stored in the device_id column (prefixed with "eSSL-" by the sync service).
     */
    /** The same tap under any of the ids a machine is known by (serial, numeric machine id, ...). */
    boolean existsByEmployee_EmpNoAndPunchTimeAndDeviceIdIn(String empNo, java.time.LocalDateTime punchTime,
                                                           java.util.Collection<String> deviceIds);

    boolean existsByEmployee_EmpNoAndDeviceIdAndPunchTime(String empNo, String deviceId, java.time.LocalDateTime punchTime);

    /**
     * Bulk duplicate protection: fetches all punches for a list of employees within the batch's time window.
     */
    List<EmpAttendRawPunch> findByEmployeeEmpNoInAndPunchTimeBetween(List<String> empNos, LocalDateTime startTime, LocalDateTime endTime);
}

