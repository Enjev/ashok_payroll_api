package com.jeevantech.payroll.dto.request.employee;

import lombok.Data;

@Data
public class WorkerPromotionActionDTO {
    private String action; // "APPROVE" or "REJECT"
    private String notes;
    private String rejectionReason;
}
