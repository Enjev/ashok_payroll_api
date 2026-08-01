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

    @Column(name = "run_type", nullable = false, length = 20)
    @Builder.Default
    private String runType = "FULL_RUN";

    @Column(name = "status", nullable = false, length = 20)
    private String status;

    @Column(name = "remarks", columnDefinition = "TEXT")
    private String remarks;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "triggered_by", referencedColumnName = "emp_no", nullable = false)
    private EmpMaster triggeredBy;

    @Column(name = "triggered_at", nullable = false)
    private LocalDateTime triggeredAt;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "approved_by", referencedColumnName = "emp_no")
    private EmpMaster approvedBy;

    @Column(name = "approved_at")
    private LocalDateTime approvedAt;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "published_by", referencedColumnName = "emp_no")
    private EmpMaster publishedBy;

    @Column(name = "published_at")
    private LocalDateTime publishedAt;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "reverted_by", referencedColumnName = "emp_no")
    private EmpMaster revertedBy;

    @Column(name = "reverted_at")
    private LocalDateTime revertedAt;
}
