package com.jeevantech.payroll.entity.employee;

import com.jeevantech.payroll.entity.BaseAuditEntity;
import com.jeevantech.payroll.entity.master.MasterCommonLookup;
import com.jeevantech.payroll.entity.master.MasterSalaryCategory;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.envers.Audited;
import org.hibernate.envers.RelationTargetAuditMode;

import java.time.LocalDate;
import java.time.LocalDateTime;

@Entity
@Table(name = "emp_promotion")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@Audited
public class EmpPromotion extends BaseAuditEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "emp_no", referencedColumnName = "emp_no", nullable = false)
    @Audited(targetAuditMode = RelationTargetAuditMode.NOT_AUDITED)
    private EmpMaster employee;

    @Column(name = "effective_date", nullable = false)
    private LocalDate effectiveDate;

    @Column(name = "promotion_type", nullable = false)
    private String promotionType;

    @Column(name = "status", nullable = false)
    private String status;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "old_department_fk", referencedColumnName = "lookup_id")
    @Audited(targetAuditMode = RelationTargetAuditMode.NOT_AUDITED)
    private MasterCommonLookup oldDepartment;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "new_department_fk", referencedColumnName = "lookup_id")
    @Audited(targetAuditMode = RelationTargetAuditMode.NOT_AUDITED)
    private MasterCommonLookup newDepartment;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "old_designation_fk", referencedColumnName = "lookup_id")
    @Audited(targetAuditMode = RelationTargetAuditMode.NOT_AUDITED)
    private MasterCommonLookup oldDesignation;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "new_designation_fk", referencedColumnName = "lookup_id")
    @Audited(targetAuditMode = RelationTargetAuditMode.NOT_AUDITED)
    private MasterCommonLookup newDesignation;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "old_division_fk", referencedColumnName = "lookup_id")
    @Audited(targetAuditMode = RelationTargetAuditMode.NOT_AUDITED)
    private MasterCommonLookup oldDivision;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "new_division_fk", referencedColumnName = "lookup_id")
    @Audited(targetAuditMode = RelationTargetAuditMode.NOT_AUDITED)
    private MasterCommonLookup newDivision;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "old_salary_category_fk", referencedColumnName = "id")
    @Audited(targetAuditMode = RelationTargetAuditMode.NOT_AUDITED)
    private MasterSalaryCategory oldSalaryCategory;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "new_salary_category_fk", referencedColumnName = "id")
    @Audited(targetAuditMode = RelationTargetAuditMode.NOT_AUDITED)
    private MasterSalaryCategory newSalaryCategory;

    /** Comma-separated emp_no of the requested reporting managers, in priority order. */
    @Column(name = "new_reporting_managers", length = 500)
    private String newReportingManagers;

    /** Next approval stage while PENDING: HOD, GM or MD (null once approved, rejected or applied). */
    @Column(name = "current_stage", length = 10)
    private String currentStage;

    /** emp_no of the Supervisor who created the promotion (Level 1); that person can never approve it. */
    @Column(name = "submitted_by", length = 100)
    private String submittedBy;

    /** Who made the final decision (MD approval, or the rejecting stage), and when. */
    @Column(name = "decided_by", length = 100)
    private String decidedBy;

    @Column(name = "decided_at")
    private LocalDateTime decidedAt;

    @Column(name = "decision_remarks", length = 500)
    private String decisionRemarks;

    /** Who applied the promotion to the job detail (user for immediate, SYSTEM for the daily job), and when. */
    @Column(name = "applied_by", length = 100)
    private String appliedBy;

    @Column(name = "applied_at")
    private LocalDateTime appliedAt;
}
