package com.jeevantech.payroll.dto.response.report;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * Progress of a bulk personal-file export. Returned both when a run is started (counters
 * all zero, status RUNNING) and on each subsequent poll.
 *
 * <p>{@code downloadUrl} stays null until the run finishes and its archive is stored —
 * it's a short-lived presigned link minted at poll time rather than when the run started,
 * since a long run would outlive a link issued up front.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PersonalFileBulkJobResponse {
    private Long jobId;
    /** RUNNING, COMPLETED or FAILED. */
    private String status;
    private int total;
    private int ok;
    private int failed;
    private int skipped;
    private LocalDateTime startedAt;
    private LocalDateTime finishedAt;
    /** Per-employee failure detail, truncated; null when nothing failed. */
    private String remarks;
    private String downloadUrl;
}
