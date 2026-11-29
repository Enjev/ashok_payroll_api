package com.jeevantech.payroll.entity.tams;

import com.jeevantech.payroll.entity.BaseAuditEntity;
import com.jeevantech.payroll.entity.employee.EmpMaster;
import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;

/** One employee, one finalized month: how EL moved. Deleted when that month's attendance is reverted. */
@Entity
@Table(name = "emp_el_ledger",
        uniqueConstraints = @UniqueConstraint(name = "uk_el_ledger_emp_ym",
                columnNames = {"emp_no", "ledger_year", "ledger_month"}),
        indexes = @Index(name = "idx_el_ledger_ym", columnList = "ledger_year, ledger_month"))
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class EmpElLedger extends BaseAuditEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "emp_no", referencedColumnName = "emp_no", nullable = false)
    private EmpMaster employee;

    @Column(name = "ledger_year", nullable = false)
    private Integer ledgerYear;

    @Column(name = "ledger_month", nullable = false)
    private Integer ledgerMonth;

    @Column(name = "monthly_summary_id")
    private Long monthlySummaryId;

    @Column(name = "opening_cum_worked_days", precision = 8, scale = 2, nullable = false)
    @Builder.Default private BigDecimal openingCumWorkedDays = BigDecimal.ZERO;
    @Column(name = "month_worked_days", precision = 8, scale = 2, nullable = false)
    @Builder.Default private BigDecimal monthWorkedDays = BigDecimal.ZERO;
    @Column(name = "closing_cum_worked_days", precision = 8, scale = 2, nullable = false)
    @Builder.Default private BigDecimal closingCumWorkedDays = BigDecimal.ZERO;
    @Column(name = "opening_remaining_days", precision = 8, scale = 2, nullable = false)
    @Builder.Default private BigDecimal openingRemainingDays = BigDecimal.ZERO;
    @Column(name = "earned_el_days", precision = 8, scale = 2, nullable = false)
    @Builder.Default private BigDecimal earnedElDays = BigDecimal.ZERO;
    @Column(name = "closing_remaining_days", precision = 8, scale = 2, nullable = false)
    @Builder.Default private BigDecimal closingRemainingDays = BigDecimal.ZERO;
    @Column(name = "opening_balance", precision = 8, scale = 2, nullable = false)
    @Builder.Default private BigDecimal openingBalance = BigDecimal.ZERO;
    @Column(name = "encashed_days", precision = 8, scale = 2, nullable = false)
    @Builder.Default private BigDecimal encashedDays = BigDecimal.ZERO;
    @Column(name = "closing_balance", precision = 8, scale = 2, nullable = false)
    @Builder.Default private BigDecimal closingBalance = BigDecimal.ZERO;

    @Column(name = "is_eligible", nullable = false)
    @Builder.Default private Boolean isEligible = false;
    @Column(name = "became_eligible", nullable = false)
    @Builder.Default private Boolean becameEligible = false;

    /** year*12+month, for ordering and "is this the month right after that one" checks. */
    @Transient
    public int monthIndex() { return ledgerYear * 12 + ledgerMonth; }
}
