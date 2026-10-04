package com.jeevantech.payroll.dto.response.employee;

import lombok.Data;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

@Data
public class PromotionResponseDTO {
    private Integer id;
    private String empNo;
    private LocalDate effectiveDate;
    private String promotionType;
    private String status;
    private String oldDepartmentName;
    private String newDepartmentName;
    private String oldDesignationName;
    private String newDesignationName;
    private String oldDivisionName;
    private String newDivisionName;
    private String oldSalaryCategoryName;
    private String newSalaryCategoryName;
    private String createdAt;
    private String decidedBy;
    private String decidedAt;
    private String decisionRemarks;
    private String appliedBy;
    private String appliedAt;

    private String empName;
    /** HOD, GM or MD while the promotion waits in the chain; null otherwise. */
    private String currentStage;
    private String currentStageLabel;
    private String submittedBy;
    private String submittedByName;
    /** Trail: Level 1 submission and every stage decision, oldest first. */
    private List<Approval> approvals = new ArrayList<>();
    /** Whether the calling user may approve/reject it right now, and if not, why. */
    private boolean canAct;
    private String actionBlockedReason;

    @Data
    public static class Approval {
        private String stage;
        private String stageLabel;
        private String decision;
        private String decidedBy;
        private String decidedByName;
        private String decidedAt;
        private String remarks;
    }
}
