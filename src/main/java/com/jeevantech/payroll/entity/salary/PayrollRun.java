package com.jeevantech.payroll.entity.salary;

import com.jeevantech.payroll.entity.BaseAuditEntity;
import com.jeevantech.payroll.entity.employee.EmpMaster;
import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;

@Entity
@Table(name = "payroll_run",
       indexes = {
               @Index(name = "idx_payroll_run_month", columnList = "pay_month"),
               @Index(name = "idx_payroll_run_status", columnList = "status")
       })
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class PayrollRun extends BaseAuditEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /**
     * JPA optimistic-lock version. Prevents concurrent approve/publish races:
     * the second concurrent write will receive an OptimisticLockException (409).
     */
    @Version
    @Column(name = "version", nullable = false)
    private Long version;

    @Column(name = "pay_month", nullable = false, length = 7)
    private String payMonth;

    /**
     * Attempt number for this {@code (payMonth, runType)}. A rerun is a NEW attempt — nothing is
     * ever deleted, so the numbers a previous attempt produced stay inspectable and an
     * attempt-to-attempt diff is possible.
     */
    @Column(name = "attempt_no", nullable = false)
    @Builder.Default
    private Integer attemptNo = 1;

    /**
     * A month may have several ACTIVE runs (payroll is run in batches). An employee may be in only
     * one of them — checked in {@code PayrollRunService.createRun}.
     *
     * <p>Reverting, discarding or superseding a run sets this to {@code false} and cascades the flag
     * to its entries and payslips. The replacement attempt becomes the single active record for the
     * month. This is what makes "never two active records for one month" a database guarantee.</p>
     */
    @Column(name = "is_active", nullable = false)
    @Builder.Default
    private Boolean isActive = true;

    @Column(name = "run_type", nullable = false, length = 20)
    @Builder.Default
    private String runType = "FULL_RUN";

    @Column(name = "status", nullable = false, length = 20)
    private String status;

    @Column(name = "remarks", columnDefinition = "TEXT")
    private String remarks;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "triggered_by", referencedColumnName = "emp_no")
    private EmpMaster triggeredBy;

    @Column(name = "triggered_by_support", length = 200)
    private String triggeredBySupport;

    @Column(name = "triggered_at", nullable = false)
    private LocalDateTime triggeredAt;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "approved_by", referencedColumnName = "emp_no")
    private EmpMaster approvedBy;

    @Column(name = "approved_by_support", length = 200)
    private String approvedBySupport;

    @Column(name = "approved_at")
    private LocalDateTime approvedAt;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "published_by", referencedColumnName = "emp_no")
    private EmpMaster publishedBy;

    @Column(name = "published_by_support", length = 200)
    private String publishedBySupport;

    @Column(name = "published_at")
    private LocalDateTime publishedAt;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "reverted_by", referencedColumnName = "emp_no")
    private EmpMaster revertedBy;

    @Column(name = "reverted_by_support", length = 200)
    private String revertedBySupport;

    @Column(name = "reverted_at")
    private LocalDateTime revertedAt;
}
