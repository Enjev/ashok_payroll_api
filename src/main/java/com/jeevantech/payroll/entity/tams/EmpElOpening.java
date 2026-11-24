package com.jeevantech.payroll.entity.tams;

import com.jeevantech.payroll.entity.BaseAuditEntity;
import com.jeevantech.payroll.entity.employee.EmpMaster;
import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;

/** EL position carried over from the old system, as of the end of {@code asOfMonth}. */
@Entity
@Table(name = "emp_el_opening",
        uniqueConstraints = @UniqueConstraint(name = "uk_el_opening_emp", columnNames = "emp_no"))
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class EmpElOpening extends BaseAuditEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "emp_no", referencedColumnName = "emp_no", nullable = false)
    private EmpMaster employee;

    /** 'YYYY-MM' — the last month taken from the old system. The first month calculated here is the next one. */
    @Column(name = "as_of_month", nullable = false, length = 7)
    private String asOfMonth;

    @Column(name = "opening_worked_days", precision = 8, scale = 2, nullable = false)
    @Builder.Default
    private BigDecimal openingWorkedDays = BigDecimal.ZERO;

    @Column(name = "opening_remaining_days", precision = 8, scale = 2, nullable = false)
    @Builder.Default
    private BigDecimal openingRemainingDays = BigDecimal.ZERO;

    @Column(name = "opening_el_balance", precision = 8, scale = 2, nullable = false)
    @Builder.Default
    private BigDecimal openingElBalance = BigDecimal.ZERO;

    @Column(name = "remarks", length = 500)
    private String remarks;
}
