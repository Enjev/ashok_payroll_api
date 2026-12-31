package com.jeevantech.payroll.dto.request.employee;

import lombok.Data;

import java.math.BigDecimal;

@Data
public class WorkerPromotionActionDTO {
    private String action; // "APPROVE" or "REJECT"
    private String notes;
    private String rejectionReason;

    /**
     * The workflow level the caller believes they are acting at (1 = Supervisor, 2 = HOD,
     * 3 = GM, 4 = MD).
     *
     * The record's own current_level remains the source of truth; this is the client's
     * assertion about it, and the service rejects the action when the two disagree. Without
     * it a stale screen silently wrote its notes into whatever level the record happened to
     * be on — a reviewer signing as HOD on a request still awaiting the supervisor had their
     * remarks stored as the supervisor's.
     *
     * Optional for backwards compatibility: when null, no cross-check is performed.
     */
    private Integer level;

    /** MD final approval only: grade to approve instead of the proposed one. Null keeps it. */
    private Integer revisedGradeId;

    /** MD final approval of a Multiskill worker only: increment per day to approve. Null keeps it. */
    private BigDecimal revisedIncrement;
}
