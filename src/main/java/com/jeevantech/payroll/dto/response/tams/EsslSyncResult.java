package com.jeevantech.payroll.dto.response.tams;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.List;

/**
 * Response returned to the eSSL Sync Agent after processing a batch of punches.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class EsslSyncResult {

    private int totalReceived;
    private int accepted;
    private int stagedCount;
    private int duplicatesSkipped;
    private int errors;
    private LocalDateTime processedAt;

    /** The explicit list of UID strings (emp|device|time) that successfully saved. */
    private List<String> successfulPunchIds;

    /** Details for any punch that failed to process. */
    private List<SyncError> syncErrors;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class SyncError {
        private String employeeCode;
        private String deviceSerial;
        private LocalDateTime punchTime;
        private String reason;
    }
}
