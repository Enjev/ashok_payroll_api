package com.jeevantech.payroll.controller.attendance;

import com.jeevantech.payroll.dto.request.tams.EsslSyncRequest;
import com.jeevantech.payroll.dto.response.ApiResponse;
import com.jeevantech.payroll.dto.response.tams.EsslSyncResult;
import com.jeevantech.payroll.dto.response.tams.EsslSyncStatusResponse;
import com.jeevantech.payroll.service.attendance.AttendanceSyncService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

/**
 * REST endpoint consumed by the eSSL Windows Sync Agent.
 *
 * Authentication: X-Sync-Agent-Key header (pre-shared secret, handled by SyncAgentAuthFilter).
 * This endpoint does NOT require a user JWT — it is exclusively for server-to-server sync.
 *
 * Endpoint: POST /api/v1/attendance/sync
 */
@Slf4j
@RestController
@RequestMapping("/api/v1/attendance/sync")
@RequiredArgsConstructor
@Tag(name = "Attendance Sync", description = "eSSL Biometric Sync Agent integration — receives raw punch events from the Windows sync agent")
public class AttendanceSyncController {

    private final AttendanceSyncService attendanceSyncService;

    /**
     * Receive a batch of raw punch events from the eSSL sync agent.
     *
     * The sync agent running on the eTimeTrackLite Windows server calls this endpoint
     * every 2-5 minutes to push new punches.
     *
     * Auth: X-Sync-Agent-Key header (configured via sync.agent.api-key in application.yml)
     */
    @PostMapping
    @PreAuthorize("hasAuthority('SYNC_AGENT')")
    @Operation(
            summary = "Sync eSSL punch batch",
            description = "Receives a batch of raw biometric punch events from the Windows eSSL sync agent. " +
                    "Each punch is deduplicated, mapped to an employee+branch, and processed through the attendance engine. " +
                    "Authentication: X-Sync-Agent-Key header."
    )
    public ResponseEntity<ApiResponse<EsslSyncResult>> syncPunches(
            @Valid @RequestBody EsslSyncRequest request,
            @Parameter(hidden = true) @RequestHeader(value = "X-Sync-Agent-Key", required = false) String apiKey
    ) {
        log.info("SYNC: Received batch of {} punches", request.getPunches().size());

        EsslSyncResult result = attendanceSyncService.processSyncBatch(request);

        // If everything failed, return 400 so the sync agent knows to retry
        if (result.getAccepted() == 0 && result.getDuplicatesSkipped() == 0 && result.getErrors() > 0) {
            return ResponseEntity.badRequest()
                    .body(ApiResponse.error("All punches failed to process", result));
        }

        return ResponseEntity.ok(ApiResponse.success("Sync completed", result));
    }

    /**
     * Health check for the sync agent — verifies the key and that the server is reachable.
     */
    @GetMapping("/health")
    @PreAuthorize("hasAuthority('SYNC_AGENT')")
    @Operation(
            summary = "Sync agent health check",
            description = "Returns OK if the sync agent key is valid and the server is reachable."
    )
    public ResponseEntity<ApiResponse<String>> health() {
        return ResponseEntity.ok(ApiResponse.success("Sync endpoint is healthy", "OK"));
    }

    /**
     * Monitoring status endpoint — Section 5 of attendance-sync-procedure.md.
     *
     * Returns:
     * - Last successful/failed run time and outcome
     * - Record counts (received / accepted / duplicates / errors)
     * - Last 20 sync runs for history
     * - Overall watermark (latest punch time seen across all runs)
     *
     * Auth: same X-Sync-Agent-Key as the sync endpoint (SYNC_AGENT authority).
     * Also accessible by ATTENDANCE_REGISTER:VIEW_ALL users so HR can check health from the dashboard.
     */
    @GetMapping("/status")
    @PreAuthorize("hasAnyAuthority('SYNC_AGENT', 'ATTENDANCE_REGISTER:VIEW_ALL')")
    @Operation(
            summary = "Sync status / monitoring page",
            description = "Returns the last sync run result and a history of the 20 most recent batches. " +
                    "Covers the monitoring requirements from §5 of attendance-sync-procedure.md."
    )
    public ResponseEntity<ApiResponse<EsslSyncStatusResponse>> status() {
        EsslSyncStatusResponse statusResponse = attendanceSyncService.getSyncStatus();
        return ResponseEntity.ok(ApiResponse.success("Sync status retrieved", statusResponse));
    }
}
