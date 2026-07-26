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
}

