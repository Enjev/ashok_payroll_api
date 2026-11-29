package com.jeevantech.payroll.entity.tams;

import com.jeevantech.payroll.entity.BaseAuditEntity;
import com.jeevantech.payroll.entity.employee.EmpMaster;
import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;

/** EL days HR chose to pay out on a given pay month's payslip. PENDING until paid: the payroll run is published (PAYSLIP) or the payment is distributed (SEPARATE). */
@Entity
@Table(name = "emp_el_encashment",
        indexes = {
                @Index(name = "idx_el_encash_emp_month", columnList = "emp_no, pay_month"),
                @Index(name = "idx_el_encash_month_status", columnList = "pay_month, status")
        })
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class EmpElEncashment extends BaseAuditEntity {

    public static final String PENDING = "PENDING";
    public static final String PAID = "PAID";
    public static final String CANCELLED = "CANCELLED";

    /** Paid as an "EL Encashment" earning on the month's payslip. */
    public static final String MODE_PAYSLIP = "PAYSLIP";
    /** Paid on its own through Payment Distribution; never touches the payslip. */
    public static final String MODE_SEPARATE = "SEPARATE";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "emp_no", referencedColumnName = "emp_no", nullable = false)
    private EmpMaster employee;

    @Column(name = "pay_month", nullable = false, length = 7)
    private String payMonth;

    @Column(name = "days", precision = 8, scale = 2, nullable = false)
    private BigDecimal days;

    @Column(name = "rate_per_day", precision = 15, scale = 2, nullable = false)
    @Builder.Default private BigDecimal ratePerDay = BigDecimal.ZERO;

    @Column(name = "amount", precision = 15, scale = 2, nullable = false)
    @Builder.Default private BigDecimal amount = BigDecimal.ZERO;

    @Column(name = "status", nullable = false, length = 20)
    @Builder.Default private String status = PENDING;

    @Column(name = "payment_mode", nullable = false, length = 10)
    @Builder.Default private String paymentMode = MODE_PAYSLIP;

    @Column(name = "payment_distribution_id")
    private Long paymentDistributionId;

    @Column(name = "payroll_run_entry_id")
    private Long payrollRunEntryId;

    @Column(name = "remarks", length = 500)
    private String remarks;

    @Column(name = "granted_by", length = 100)
    private String grantedBy;
}
