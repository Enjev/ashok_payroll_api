package com.jeevantech.payroll.entity.salary;

import com.jeevantech.payroll.entity.BaseAuditEntity;
import com.jeevantech.payroll.entity.employee.EmpMaster;
import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDate;

@Entity
@Table(name = "payment_distribution",
       indexes = {
           @Index(name = "idx_payment_dist_emp_no", columnList = "emp_no"),
           @Index(name = "idx_payment_dist_type_period", columnList = "earnings_type, earning_period"),
           @Index(name = "idx_payment_dist_paid_date", columnList = "paid_date"),
           @Index(name = "idx_payment_dist_company_id", columnList = "company_id"),
           @Index(name = "idx_payment_dist_company_bank_acc", columnList = "company_bank_account_id")
       },
       uniqueConstraints = {
           @UniqueConstraint(name = "uk_payment_dist_emp_type_period", columnNames = {"emp_no", "earnings_type", "earning_period"})
       })
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class PaymentDistribution extends BaseAuditEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "emp_no", referencedColumnName = "emp_no", nullable = false)
    private EmpMaster employee;

    @Column(name = "emp_name", nullable = false, length = 100)
    private String empName;

    @Column(name = "salary_category", length = 100)
    private String salaryCategory;

    @Column(name = "earnings_type", nullable = false, length = 50)
    private String earningsType;

    @Column(name = "earning_period", nullable = false, length = 50)
    private String earningPeriod;

    @Column(name = "paid_date", nullable = false)
    private LocalDate paidDate;

    @Column(name = "paid_amount", nullable = false, precision = 15, scale = 2)
    @Builder.Default
    private BigDecimal paidAmount = BigDecimal.ZERO;

    @Column(name = "bank_ac_no", length = 50)
    private String bankAcNo;

    @Column(name = "ifsc_code", length = 20)
    private String ifscCode;

    @Column(name = "bank_name", length = 255)
    private String bankName;

    @Column(name = "branch_name", length = 100)
    private String branchName;

    @Column(name = "division_name", length = 100)
    private String divisionName;

    @Column(name = "department_name", length = 100)
    private String departmentName;

    @Column(name = "company_id")
    private Long companyId;

    @Column(name = "company_name", length = 255)
    private String companyName;

    @Column(name = "company_bank_account_id")
    private Long companyBankAccountId;

    @Column(name = "company_bank_name", length = 255)
    private String companyBankName;

    @Column(name = "company_bank_ac_no", length = 50)
    private String companyBankAcNo;

    @Column(name = "company_bank_ifsc", length = 20)
    private String companyBankIfsc;

    /** NEFT, TRANSFER or CASH; empty for payments saved from the Payment Distribution screen. */
    @Column(name = "payment_mode", length = 20)
    private String paymentMode;

    @Column(name = "status", nullable = false, length = 30)
    @Builder.Default
    private String status = "PAID";

    @Column(name = "remarks", length = 500)
    private String remarks;
}
