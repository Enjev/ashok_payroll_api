package com.jeevantech.payroll.entity.tams;

import com.jeevantech.payroll.entity.BaseAuditEntity;
import com.jeevantech.payroll.entity.employee.EmpMaster;
import com.jeevantech.payroll.entity.master.MasterLeaveType;
import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;

@Entity
@Table(name = "emp_leave_balance",
       indexes = {
           @Index(name = "idx_leave_bal_emp", columnList = "emp_no"),
           @Index(name = "idx_leave_bal_type", columnList = "leave_type_id"),
           @Index(name = "idx_leave_bal_year", columnList = "financial_year")
       },
       uniqueConstraints = {
           @UniqueConstraint(name = "uk_leave_bal_emp_type_year", 
                            columnNames = {"emp_no", "leave_type_id", "financial_year"})
       })
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class EmpLeaveBalance extends BaseAuditEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "balance_id")
    private Long balanceId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "emp_no", nullable = false)
    private EmpMaster employee;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "leave_type_id", nullable = false)
    private MasterLeaveType leaveType;

    @Column(name = "financial_year", nullable = false, length = 10)
    private String financialYear; // e.g., "2024-25"

    @Column(name = "opening_balance", precision = 5, scale = 2, nullable = false)
    @Builder.Default
    private BigDecimal openingBalance = BigDecimal.ZERO;

    @Column(name = "accrued_count", precision = 5, scale = 2, nullable = false)
    @Builder.Default
    private BigDecimal accruedCount = BigDecimal.ZERO;

    @Column(name = "utilized_count", precision = 5, scale = 2, nullable = false)
    @Builder.Default
    private BigDecimal utilizedCount = BigDecimal.ZERO;

    @Column(name = "pending_count", precision = 5, scale = 2, nullable = false)
    @Builder.Default
    private BigDecimal pendingCount = BigDecimal.ZERO;

    @Column(name = "lapsed_count", precision = 5, scale = 2, nullable = false)
    @Builder.Default
    private BigDecimal lapsedCount = BigDecimal.ZERO;

    @Column(name = "encashed_count", precision = 5, scale = 2, nullable = false)
    @Builder.Default
    private BigDecimal encashedCount = BigDecimal.ZERO;

    @Column(name = "closing_balance", precision = 5, scale = 2, nullable = false)
    @Builder.Default
    private BigDecimal closingBalance = BigDecimal.ZERO;

    // Calculate available balance (Strict balance = Opening + Accrued - Utilized - Pending)
    public BigDecimal getAvailableBalance() {
        return openingBalance
                .add(accruedCount)
                .subtract(utilizedCount)
                .subtract(pendingCount)
                .subtract(lapsedCount)
                .subtract(encashedCount);
    }
}

