package com.jeevantech.payroll.entity.tams;

import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;

/**
 * Persists one record per sync batch received from the eSSL Windows Sync Agent.
 *
 * Used by GET /api/v1/attendance/sync/status to provide the monitoring
 * "status page" described in Section 5 of attendance-sync-procedure.md.
 *
 * Table: essl_sync_run_log
 */
@Entity
@Table(name = "essl_sync_run_log",
       indexes = {
           @Index(name = "idx_essl_sync_run_log_received_at", columnList = "received_at DESC")
       })
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class EsslSyncRunLog {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "run_id")
    private Long runId;

    /** Identifies which sync agent instance sent this batch (optional, for multi-site). */
    @Column(name = "agent_id", length = 100)
    private String agentId;

    /** When the batch arrived at the server. */
    @Column(name = "received_at", nullable = false)
    @Builder.Default
    private LocalDateTime receivedAt = LocalDateTime.now();

    @Column(name = "total_received", nullable = false)
    @Builder.Default
    private int totalReceived = 0;

    @Column(name = "accepted", nullable = false)
    @Builder.Default
    private int accepted = 0;

    @Column(name = "duplicates_skipped", nullable = false)
    @Builder.Default
    private int duplicatesSkipped = 0;

    @Column(name = "errors", nullable = false)
    @Builder.Default
    private int errors = 0;

    /** Latest punch timestamp in this batch (used as the next watermark by the sync agent). */
    @Column(name = "last_punch_time")
    private LocalDateTime lastPunchTime;

    /**
     * COMPLETED  — all or most punches accepted
     * PARTIAL    — some punches accepted, some errored
     * FAILED     — all punches errored
     */
    @Column(name = "status", nullable = false, length = 20)
    @Builder.Default
    private String status = "COMPLETED";

    /** Populated when status = FAILED — summary error reason. */
    @Column(name = "error_detail", columnDefinition = "TEXT")
    private String errorDetail;
}
