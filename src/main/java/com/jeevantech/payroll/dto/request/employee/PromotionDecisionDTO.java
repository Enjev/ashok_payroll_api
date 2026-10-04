package com.jeevantech.payroll.dto.request.employee;

import jakarta.validation.constraints.Size;
import lombok.Data;

/** Optional remarks sent when approving or rejecting a pending promotion. */
@Data
public class PromotionDecisionDTO {
    @Size(max = 500, message = "Remarks must be at most 500 characters")
    private String remarks;

    /** Stage the screen is acting on (HOD, GM or MD). Optional; if given it must match the promotion's current stage. */
    @Size(max = 10)
    private String stage;
}
