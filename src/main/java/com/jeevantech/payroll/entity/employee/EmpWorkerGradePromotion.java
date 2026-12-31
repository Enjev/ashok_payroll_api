package com.jeevantech.payroll.entity.employee;

import com.jeevantech.payroll.entity.BaseAuditEntity;
import com.jeevantech.payroll.entity.master.MasterWorkGrade;
import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.Set;

@Entity
@Table(name = "emp_worker_grade_promotion", indexes = {
        @Index(name = "idx_worker_prom_emp", columnList = "emp_no"),
        @Index(name = "idx_worker_prom_status", columnList = "status"),
        @Index(name = "idx_worker_prom_level", columnList = "current_level")
})
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class EmpWorkerGradePromotion extends BaseAuditEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "emp_no", referencedColumnName = "emp_no", nullable = false)
    private EmpMaster employee;

    @Column(name = "request_date", nullable = false)
    private LocalDate requestDate;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "current_grade_id", referencedColumnName = "work_grade_id", nullable = false)
    private MasterWorkGrade currentGrade;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "proposed_grade_id", referencedColumnName = "work_grade_id", nullable = false)
    private MasterWorkGrade proposedGrade;

    @Column(name = "current_skill", length = 50)
    private String currentSkill;

    @Column(name = "proposed_skill", nullable = false, length = 50)
    private String proposedSkill;

    @Column(name = "current_base_salary", precision = 15, scale = 2)
    private BigDecimal currentBaseSalary;

    @Column(name = "proposed_base_salary", precision = 15, scale = 2)
    private BigDecimal proposedBaseSalary;

    @Column(name = "current_increment", precision = 15, scale = 2)
    private BigDecimal currentIncrement;

    @Column(name = "proposed_increment", precision = 15, scale = 2)
    private BigDecimal proposedIncrement;

    @Column(name = "current_total_salary", precision = 15, scale = 2)
    private BigDecimal currentTotalSalary;

    @Column(name = "proposed_total_salary", precision = 15, scale = 2)
    private BigDecimal proposedTotalSalary;

    @ManyToMany(fetch = FetchType.LAZY)
    @JoinTable(
        name = "emp_worker_promotion_additional_grades",
        joinColumns = @JoinColumn(name = "promotion_id"),
        inverseJoinColumns = @JoinColumn(name = "work_grade_id")
    )
    @org.hibernate.annotations.BatchSize(size = 50)
    @Builder.Default
    private Set<MasterWorkGrade> additionalProposedWorkGrades = new HashSet<>();

    // Snapshot of the worker's additional (multiskill) grades at request time
    @ManyToMany(fetch = FetchType.LAZY)
    @JoinTable(
        name = "emp_worker_promotion_current_grades",
        joinColumns = @JoinColumn(name = "promotion_id"),
        inverseJoinColumns = @JoinColumn(name = "work_grade_id")
    )
    @org.hibernate.annotations.BatchSize(size = 50)
    @Builder.Default
    private Set<MasterWorkGrade> additionalCurrentWorkGrades = new HashSet<>();

    // 90-Day Evidence Metrics
    @Column(name = "attendance_90d_pct", precision = 5, scale = 2)
    private BigDecimal attendance90dPct;

    @Column(name = "total_logged_shifts")
    private Integer totalLoggedShifts;

    @Column(name = "expected_shifts")
    private Integer expectedShifts;

    @Column(name = "avg_efficiency_90d", precision = 5, scale = 2)
    private BigDecimal avgEfficiency90d;

    @Column(name = "worthiness_pct", precision = 5, scale = 2)
    private BigDecimal worthinessPct;

    @Column(name = "not_recommended_pct", precision = 5, scale = 2)
    private BigDecimal notRecommendedPct;

    @Column(name = "recommendation_status", length = 50)
    private String recommendationStatus;

    // Workflow State
    @Column(name = "status", nullable = false, length = 50)
    @Builder.Default
    private String status = "PENDING_SUPERVISOR";

    @Column(name = "current_level", nullable = false)
    @Builder.Default
    private Integer currentLevel = 1;

    // Rejection Details
    @Column(name = "rejection_reason", columnDefinition = "TEXT")
    private String rejectionReason;

    @Column(name = "rejected_by", length = 50)
    private String rejectedBy;

    @Column(name = "rejected_at")
    private LocalDateTime rejectedAt;

    /**
     * The level (1 = Supervisor, 2 = HOD, 3 = GM, 4 = MD) that rejected this request.
     *
     * Stored rather than derived: rejecting does not advance {@link #currentLevel}, and a
     * rejecting level never stamps its own {@code ...ActionAt}, so the timestamps say which
     * levels APPROVED, never which one rejected. Reading them instead always named the level
     * below the real one (an MD rejection at L4 looked like an L3 rejection).
     */
    @Column(name = "rejected_at_level")
    private Integer rejectedAtLevel;

    // Level 1: Supervisor Sign-off
    @Column(name = "supervisor_emp_no", length = 50)
    private String supervisorEmpNo;

    @Column(name = "supervisor_notes", columnDefinition = "TEXT")
    private String supervisorNotes;

    @Column(name = "supervisor_action_at")
    private LocalDateTime supervisorActionAt;

    // Level 2: Manager Sign-off
    @Column(name = "manager_emp_no", length = 50)
    private String managerEmpNo;

    @Column(name = "manager_notes", columnDefinition = "TEXT")
    private String managerNotes;

    @Column(name = "manager_action_at")
    private LocalDateTime managerActionAt;

    // Level 3: GM Sign-off
    @Column(name = "gm_emp_no", length = 50)
    private String gmEmpNo;

    @Column(name = "gm_notes", columnDefinition = "TEXT")
    private String gmNotes;

    @Column(name = "gm_action_at")
    private LocalDateTime gmActionAt;

    // Level 4: MD Final Approval
    @Column(name = "md_emp_no", length = 50)
    private String mdEmpNo;

    @Column(name = "md_notes", columnDefinition = "TEXT")
    private String mdNotes;

    @Column(name = "md_action_at")
    private LocalDateTime mdActionAt;

    // What was proposed before the MD changed it at final approval. The proposed* fields hold the
    // MD's figures from then on. All null when the MD changed nothing.
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "original_grade_id", referencedColumnName = "work_grade_id")
    private MasterWorkGrade originalGrade;

    @Column(name = "original_increment", precision = 15, scale = 2)
    private BigDecimal originalIncrement;

    @Column(name = "original_total_salary", precision = 15, scale = 2)
    private BigDecimal originalTotalSalary;
}
