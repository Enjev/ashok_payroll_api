package com.jeevantech.payroll.dto.response.employee;

import lombok.Builder;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

@Data
@Builder
public class WorkerPromotionResponseDTO {
    private Long id;
    private String empNo;
    private String empName;
    private LocalDate dateOfJoining;
    private String tenureText;
    private String departmentName;
    private String divisionName;
    private String branchName;

    private LocalDate requestDate;

    // Current State
    private Integer currentGradeId;
    private String currentGradeName;
    private String currentSkill;
    private BigDecimal currentBaseSalary;
    private BigDecimal currentIncrement;
    private BigDecimal currentTotalSalary;
    private List<Integer> currentAdditionalGradeIds;
    private List<String> currentAdditionalGradeNames;

    // Proposed State
    private Integer proposedGradeId;
    private String proposedGradeName;
    private String proposedSkill;
    private BigDecimal proposedBaseSalary;
    private BigDecimal proposedIncrement;
    private BigDecimal proposedTotalSalary;
    private List<Integer> additionalProposedGradeIds;
    private List<String> additionalProposedGradeNames;

    // 90-Day Evidence Snapshot
    private BigDecimal attendance90dPct;
    private Integer totalLoggedShifts;
    private Integer expectedShifts;
    private BigDecimal avgEfficiency90d;
    private BigDecimal worthinessPct;
    private BigDecimal notRecommendedPct;
    private String recommendationStatus;

    // Workflow State
    private String status;
    private Integer currentLevel; // 1 = Supervisor, 2 = Manager, 3 = GM, 4 = MD

    // Rejection Details
    private String rejectionReason;
    private String rejectedBy;
    /** Name of whoever rejected it — the audit trail showed a bare employee number. */
    private String rejectedByName;
    private LocalDateTime rejectedAt;
    // Level that rejected (1 = Supervisor, 2 = HOD, 3 = GM, 4 = MD); null unless REJECTED.
    // The UI must not infer this from the ...ActionAt timestamps — a rejecting level never
    // stamps its own timestamp, so inference always points one level too low.
    private Integer rejectedAtLevel;

    // 4-Level Timeline
    private String supervisorEmpNo;
    private String supervisorName;
    private String supervisorNotes;
    private LocalDateTime supervisorActionAt;

    private String managerEmpNo;
    private String managerName;
    private String managerNotes;
    private LocalDateTime managerActionAt;

    private String gmEmpNo;
    private String gmName;
    private String gmNotes;
    private LocalDateTime gmActionAt;

    private String mdEmpNo;
    private String mdName;
    private String mdNotes;
    private LocalDateTime mdActionAt;

    // Set only when the MD changed the proposal at final approval: what was proposed before.
    private String originalGradeName;
    private BigDecimal originalIncrement;
    private BigDecimal originalTotalSalary;
}
