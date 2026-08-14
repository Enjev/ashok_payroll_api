package com.jeevantech.payroll.dto.request.tams;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.List;

/**
 * Batch sync request from the eSSL Attendance Sync Agent.
 * Sent via POST /api/v1/attendance/sync with X-Sync-Agent-Key header.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "Batch sync request from the eSSL attendance sync agent")
public class EsslSyncRequest {

    @Schema(description = "Optional identifier for the sync agent instance (useful for multi-site deployments)", example = "AGENT-HO-01")
    private String agentId;

    @NotEmpty(message = "Punches list must not be empty")
    @Valid
    @Schema(description = "List of raw punches from eSSL biometric device")
    private List<EsslPunch> punches;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @Schema(description = "A single raw punch event from an eSSL biometric device")
    public static class EsslPunch {

        @NotNull(message = "Device serial is required")
        @Schema(description = "eSSL biometric device serial number", example = "ABC123456")
        private String deviceSerial;

        @NotNull(message = "Employee code is required")
        @Schema(description = "Employee number as registered in the payroll system", example = "JTDI009")
        private String employeeCode;

        @NotNull(message = "Punch time is required")
        @Schema(description = "Date and time of the punch event", example = "2026-08-13T09:02:31")
        private LocalDateTime punchTime;

        @NotNull(message = "Punch type is required")
        @Schema(description = "Punch direction: IN or OUT", example = "IN", allowableValues = {"IN", "OUT"})
        private String punchType;
    }
}
