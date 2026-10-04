package com.jeevantech.payroll.entity.employee;

import com.jeevantech.payroll.entity.BaseAuditEntity;
import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

@Entity
@Table(name = "emp_exit_settlement")
@Getter
@Setter
@ToString(exclude = {"employee", "exitDetail"})
@EqualsAndHashCode(onlyExplicitlyIncluded = true, callSuper = false)
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class EmpExitSettlement extends BaseAuditEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @EqualsAndHashCode.Include
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "emp_no", referencedColumnName = "emp_no", nullable = false)
    private EmpMaster employee;

    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "exit_id", nullable = false)
    private EmpExitDetail exitDetail;

    @Column(name = "settlement_date", nullable = false)
    private LocalDate settlementDate;

    // Earning Components
    @Column(name = "final_month_salary", precision = 12, scale = 2)
    private BigDecimal finalMonthSalary;

    @Column(name = "leave_encashment_amount", precision = 12, scale = 2)
    private BigDecimal leaveEncashmentAmount;

    @Column(name = "gratuity_amount", precision = 12, scale = 2)
    private BigDecimal gratuityAmount;

    @Column(name = "notice_period_payout", precision = 12, scale = 2)
    private BigDecimal noticePeriodPayout;

    @Column(name = "other_earnings", precision = 12, scale = 2)
    private BigDecimal otherEarnings;

    // Deduction Components
    @Column(name = "notice_period_recovery", precision = 12, scale = 2)
    private BigDecimal noticePeriodRecovery;

    @Column(name = "asset_recovery", precision = 12, scale = 2)
    private BigDecimal assetRecovery;

    @Column(name = "other_deductions", precision = 12, scale = 2)
    private BigDecimal otherDeductions;

    // Totals
    @Column(name = "net_settlement_amount", nullable = false, precision = 12, scale = 2)
    private BigDecimal netSettlementAmount;

    // Audit & Approval
    @Column(name = "status", length = 20)
    private String status; // DRAFT, PENDING_APPROVAL, APPROVED, REJECTED, PAID

    @Column(name = "approved_by", length = 100)
    private String approvedBy;

    @Column(name = "approved_at")
    private LocalDateTime approvedAt;

    @Column(name = "notice_period_required_days")
    private Integer noticePeriodRequiredDays;

    @Column(name = "notice_period_served_days")
    private Integer noticePeriodServedDays;

    @Column(name = "remarks", columnDefinition = "TEXT")
    private String remarks;

    @Version
    private Long version;

    @PrePersist
    public void prePersist() {
        if (this.finalMonthSalary == null) this.finalMonthSalary = BigDecimal.ZERO;
        if (this.leaveEncashmentAmount == null) this.leaveEncashmentAmount = BigDecimal.ZERO;
        if (this.gratuityAmount == null) this.gratuityAmount = BigDecimal.ZERO;
        if (this.noticePeriodPayout == null) this.noticePeriodPayout = BigDecimal.ZERO;
        if (this.otherEarnings == null) this.otherEarnings = BigDecimal.ZERO;
        
        if (this.noticePeriodRecovery == null) this.noticePeriodRecovery = BigDecimal.ZERO;
        if (this.assetRecovery == null) this.assetRecovery = BigDecimal.ZERO;
        if (this.otherDeductions == null) this.otherDeductions = BigDecimal.ZERO;
        
        if (this.status == null) this.status = "DRAFT";
    }
}
