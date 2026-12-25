package com.jeevantech.payroll.dto.response.tams;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/** The numbers behind the badges and the dashboard card. */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class MachineSummaryResponse {
    private long pendingApproval;
    private long online;
    private long offline;
    private long neverConnected;
    private long suspended;
    private long ipChanged;
    /** Inbox punches a rule refused or that failed repeatedly, waiting for a person. */
    private long punchesNeedingReview;
    /** Lines a machine sent that could not be read, not yet looked at. */
    private long unreadableLines;
}
