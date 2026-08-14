package com.jeevantech.payroll.dto.response.tams;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.List;

/**
 * Response for GET /api/v1/attendance/sync/status
 *
 * Provides the monitoring data described in Section 5 of attendance-sync-procedure.md:
 * - Last run time + success/failure
 * - Records found / new / sent counts
 * - Last 20 sync runs
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "Current health and recent history of the eSSL attendance sync")
public class EsslSyncStatusResponse {

    @Schema(description = "When the most recent sync batch was received")
    private LocalDateTime lastRunAt;

    @Schema(description = "Status of the most recent run: COMPLETED, PARTIAL, or FAILED")
    private String lastRunStatus;

    @Schema(description = "Punches accepted in the most recent batch")
    private int lastRunAccepted;

    @Schema(description = "Duplicates silently skipped in the most recent batch")
    private int lastRunDuplicates;

    @Schema(description = "Errors in the most recent batch")
    private int lastRunErrors;

    @Schema(description = "Latest punch timestamp processed across all time (the agent's effective watermark)")
    private LocalDateTime overallWatermark;

    @Schema(description = "Last 20 sync batches, newest first")
    private List<SyncRunSummary> recentRuns;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @Schema(description = "Summary of a single sync batch")
    public static class SyncRunSummary {
        private Long runId;
        private String agentId;
        private LocalDateTime receivedAt;
        private int totalReceived;
        private int accepted;
        private int duplicatesSkipped;
        private int errors;
        private LocalDateTime lastPunchTime;
        private String status;
        private String errorDetail;
    }
}
