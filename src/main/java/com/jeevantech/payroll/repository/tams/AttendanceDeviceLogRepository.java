package com.jeevantech.payroll.repository.tams;

import com.jeevantech.payroll.entity.tams.AttendanceDeviceLog;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.List;

@Repository
public interface AttendanceDeviceLogRepository extends JpaRepository<AttendanceDeviceLog, Long> {

    Page<AttendanceDeviceLog> findByDeviceDeviceIdOrderByCreatedDateTimeDesc(Long deviceId, Pageable pageable);

    List<AttendanceDeviceLog> findByDeviceDeviceIdAndEventTypeOrderByCreatedDateTimeDesc(
            Long deviceId, String eventType);

    List<AttendanceDeviceLog> findByDeviceDeviceIdAndCreatedDateTimeBetweenOrderByCreatedDateTimeDesc(
            Long deviceId, LocalDateTime start, LocalDateTime end);

    List<AttendanceDeviceLog> findByDeviceDeviceIdAndEventTypeInOrderByCreatedDateTimeAscLogIdAsc(
            Long deviceId, java.util.Collection<String> eventTypes);

    long countByDeviceDeviceIdAndEventType(Long deviceId, String eventType);
}
