package com.jeevantech.payroll.repository.tams;

import com.jeevantech.payroll.entity.tams.DevicePunchInbox;
import jakarta.persistence.LockModeType;
import jakarta.persistence.QueryHint;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.QueryHints;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

@Repository
public interface DevicePunchInboxRepository extends JpaRepository<DevicePunchInbox, Long> {

    /**
     * Ids of the next punches to turn into attendance: pending rows of machines that are approved,
     * push-capable and switched on. Suspended machines are skipped, so their punches wait.
     *
     * <p>Starts from the machines that are switched on and reads only their pending rows (through
     * {@code idx_device_punch_inbox_pending_device}). A machine with counting off can hold tens of
     * thousands of uploaded history rows; this pass, which runs every few seconds, never reads them.
     */
    @Query(value = "SELECT x.inbox_id FROM attendance_devices d "
            + "CROSS JOIN LATERAL (SELECT i.inbox_id FROM device_punch_inbox i "
            + "    WHERE i.device_id = d.device_id AND i.processing_status = 'PENDING' "
            + "    AND i.punch_time >= d.push_count_from "
            + "    AND (i.next_attempt_at IS NULL OR i.next_attempt_at <= now()) "
            + "    ORDER BY i.inbox_id LIMIT :limit) x "
            + "WHERE d.status = 'APPROVED' AND d.device_kind = 'ESSL' "
            + "AND d.push_processing_enabled = TRUE AND d.push_count_from IS NOT NULL "
            + "ORDER BY x.inbox_id LIMIT :limit", nativeQuery = true)
    List<Long> nextProcessable(@Param("limit") int limit);

    /** Takes the row for processing; a row another worker holds is skipped rather than waited for. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @QueryHints(@QueryHint(name = "jakarta.persistence.lock.timeout", value = "-2"))
    @Query("SELECT i FROM DevicePunchInbox i JOIN FETCH i.device "
            + "WHERE i.inboxId = :id AND i.processingStatus = 'PENDING'")
    Optional<DevicePunchInbox> claim(@Param("id") Long id);

    @Query("SELECT i FROM DevicePunchInbox i WHERE i.device.deviceId = :deviceId "
            + "AND (:status = '' OR i.processingStatus = :status) "
            + "ORDER BY i.punchTime DESC, i.inboxId DESC")
    Page<DevicePunchInbox> findForDevice(@Param("deviceId") Long deviceId, @Param("status") String status,
                                         Pageable pageable);

    @Query("SELECT i FROM DevicePunchInbox i JOIN FETCH i.device "
            + "WHERE i.processingStatus IN ('REVIEW', 'ERROR') ORDER BY i.inboxId DESC")
    List<DevicePunchInbox> findNeedingReview(Pageable pageable);

    long countByProcessingStatus(String processingStatus);

    long countByDeviceDeviceIdAndProcessingStatus(Long deviceId, String processingStatus);

    @Query("SELECT COUNT(i) FROM DevicePunchInbox i WHERE i.device.deviceId = :deviceId AND i.punchTime >= :from")
    long countSince(@Param("deviceId") Long deviceId, @Param("from") LocalDateTime from);

    /** Frees punches held because they came from {@code ip}, once someone has accepted that address. */
    @Modifying
    @Query("UPDATE DevicePunchInbox i SET i.processingStatus = 'PENDING', i.message = NULL, i.attempts = 0 "
            + "WHERE i.device.deviceId = :deviceId AND i.processingStatus = 'REVIEW' AND i.sourceIp = :ip "
            + "AND i.message LIKE 'Sent from an unrecognised address%'")
    int releaseHeldFromAddress(@Param("deviceId") Long deviceId, @Param("ip") String ip);

    /** Sets aside waiting punches older than the date a machine starts counting from. */
    @Modifying
    @Query("UPDATE DevicePunchInbox i SET i.processingStatus = 'SKIPPED', i.message = 'Before the count-from date' "
            + "WHERE i.device.deviceId = :deviceId AND i.processingStatus = 'PENDING' AND i.punchTime < :before")
    int skipPendingBefore(@Param("deviceId") Long deviceId, @Param("before") LocalDateTime before);

    /** Brings back punches set aside by a count-from date that has since been moved earlier. */
    @Modifying
    @Query("UPDATE DevicePunchInbox i SET i.processingStatus = 'PENDING', i.message = NULL, i.attempts = 0, "
            + "i.nextAttemptAt = NULL "
            + "WHERE i.device.deviceId = :deviceId AND i.processingStatus = 'SKIPPED' AND i.punchTime >= :from")
    int restoreSkippedFrom(@Param("deviceId") Long deviceId, @Param("from") LocalDateTime from);

    @Query("SELECT DISTINCT i.device.deviceId FROM DevicePunchInbox i WHERE i.processingStatus = 'ERROR'")
    List<Long> devicesWithFailedPunches();

    /** Every punch that failed for a system reason. Held (REVIEW) punches are not touched. */
    @Modifying
    @Query("UPDATE DevicePunchInbox i SET i.processingStatus = 'PENDING', i.attempts = 0, i.message = NULL, "
            + "i.nextAttemptAt = NULL WHERE i.processingStatus = 'ERROR'")
    int resetAllFailed();

    @Modifying
    @Query("UPDATE DevicePunchInbox i SET i.processingStatus = 'PENDING', i.attempts = 0, i.message = NULL, "
            + "i.nextAttemptAt = NULL WHERE i.inboxId = :id AND i.processingStatus IN ('REVIEW', 'ERROR')")
    int resetForRetry(@Param("id") Long id);
}
