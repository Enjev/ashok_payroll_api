package com.jeevantech.payroll.repository.tams;

import com.jeevantech.payroll.entity.tams.EmpAttendUnregisteredPunch;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

@Repository
public interface EmpAttendUnregisteredPunchRepository extends JpaRepository<EmpAttendUnregisteredPunch, Long> {

    List<EmpAttendUnregisteredPunch> findByEmployeeCodeAndStatusOrderByPunchTimeAsc(String employeeCode, String status);

    List<EmpAttendUnregisteredPunch> findByStatus(String status);

    boolean existsByEmployeeCodeAndDeviceSerialAndPunchTime(String employeeCode, String deviceSerial, LocalDateTime punchTime);

    Optional<EmpAttendUnregisteredPunch> findByEmployeeCodeAndDeviceSerialAndPunchTime(String employeeCode, String deviceSerial, LocalDateTime punchTime);

    Page<EmpAttendUnregisteredPunch> findAllByOrderByPunchTimeDesc(Pageable pageable);

    Page<EmpAttendUnregisteredPunch> findByStatusOrderByPunchTimeDesc(String status, Pageable pageable);

    Page<EmpAttendUnregisteredPunch> findByEmployeeCodeContainingIgnoreCaseOrderByPunchTimeDesc(String employeeCode, Pageable pageable);

    Page<EmpAttendUnregisteredPunch> findByStatusAndEmployeeCodeContainingIgnoreCaseOrderByPunchTimeDesc(
            String status, String employeeCode, Pageable pageable);

    long countByStatus(String status);

    @Query("SELECT DISTINCT p.employeeCode FROM EmpAttendUnregisteredPunch p WHERE p.status = 'PENDING'")
    List<String> findDistinctPendingEmployeeCodes();

    @Query("SELECT p.employeeCode AS employeeCode, COUNT(p.id) AS totalPunches, " +
           "MIN(p.punchTime) AS earliestPunch, MAX(p.punchTime) AS latestPunch " +
           "FROM EmpAttendUnregisteredPunch p " +
           "WHERE p.status = 'PENDING' " +
           "GROUP BY p.employeeCode " +
           "ORDER BY MAX(p.punchTime) DESC")
    List<Object[]> findPendingSummaryGrouped();

    List<EmpAttendUnregisteredPunch> findByEmployeeCodeInAndPunchTimeBetween(List<String> employeeCodes, LocalDateTime startTime, LocalDateTime endTime);
}
