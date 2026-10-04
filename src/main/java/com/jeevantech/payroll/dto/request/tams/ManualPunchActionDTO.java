package com.jeevantech.payroll.dto.request.tams;

import jakarta.validation.constraints.NotBlank;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ManualPunchActionDTO {

    @NotBlank(message = "Action is required")
    private String action; // "APPROVE" or "REJECT"

    private String notes;
    private String rejectionReason;

    /**
     * The level the caller believes they are acting at. There is one level today; the service
     * rejects a mismatch so that a stale screen cannot act on a request that has moved on once
     * more levels exist. Optional — when null, no cross-check is performed.
     */
    private Integer level;
}
