package com.jeevantech.payroll.entity.salary;

import com.jeevantech.payroll.entity.BaseAuditEntity;
import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;

@Entity
@Table(name = "emp_loan_repayment")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class EmpLoanRepayment extends BaseAuditEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "loan_id", nullable = false)
    private EmpLoan loan;

    @Column(name = "pay_month", nullable = false, length = 7)
    private String payMonth;

    @Column(name = "emi_amount", nullable = false, precision = 12, scale = 2)
    private BigDecimal emiAmount;

    @Column(name = "principal_paid", precision = 12, scale = 2)
    private BigDecimal principalPaid;

    @Column(name = "interest_paid", precision = 12, scale = 2)
    private BigDecimal interestPaid;

    @Column(name = "outstanding_after", precision = 15, scale = 2)
    private BigDecimal outstandingAfter;

    @Column(name = "status", length = 20)
    private String status;

    @Column(name = "payment_date")
    private java.time.LocalDate paymentDate;

    /** The payroll run that deducted this instalment, set when the run is published. */
    @Column(name = "payroll_run_id")
    private Long payrollRunId;
}
