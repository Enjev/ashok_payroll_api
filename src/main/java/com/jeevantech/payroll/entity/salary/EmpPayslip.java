package com.jeevantech.payroll.entity.salary;

import com.jeevantech.payroll.entity.BaseAuditEntity;
import com.jeevantech.payroll.entity.employee.EmpMaster;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.envers.Audited;
import org.hibernate.envers.RelationTargetAuditMode;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "emp_payslip",
       uniqueConstraints = @UniqueConstraint(name = "uq_payslip_emp_month", columnNames = {"emp_no", "pay_month"}))
@Audited(targetAuditMode = RelationTargetAuditMode.NOT_AUDITED)
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class EmpPayslip extends BaseAuditEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "emp_no", referencedColumnName = "emp_no")
    private EmpMaster employee;

    /**
     * The PayrollRun that generated this payslip.
     * Required for scoped revert: only payslips from the reverted run are deleted.
     */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "payroll_run_id")
    private PayrollRun payrollRun;

    @Column(name = "pay_month", nullable = false, length = 7)
    private String payMonth;

    @Column(name = "working_days")
    private Integer workingDays;

    @Column(name = "lop_days", precision = 5, scale = 2)
    private BigDecimal lopDays;

    @Column(name = "paid_days", precision = 5, scale = 2)
    private BigDecimal paidDays;

    @Column(name = "gross_earnings", precision = 15, scale = 2)
    private BigDecimal grossEarnings;

    @Column(name = "total_deductions", precision = 15, scale = 2)
    private BigDecimal totalDeductions;

    @Column(name = "net_pay", precision = 15, scale = 2)
    private BigDecimal netPay;

    @Column(name = "tds_deducted", precision = 12, scale = 2)
    private BigDecimal tdsDeducted;

    @Column(name = "pf_employee", precision = 12, scale = 2)
    private BigDecimal pfEmployee;

    @Column(name = "pf_employer", precision = 12, scale = 2)
    private BigDecimal pfEmployer;

    @Column(name = "esi_employee", precision = 12, scale = 2)
    private BigDecimal esiEmployee;

    @Column(name = "esi_employer", precision = 12, scale = 2)
    private BigDecimal esiEmployer;

    @Column(name = "pdf_url", columnDefinition = "TEXT")
    private String pdfUrl;

    @Column(name = "status", length = 20)
    private String status;

    @Column(name = "generated_at")
    private LocalDateTime generatedAt;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "published_by", referencedColumnName = "emp_no")
    private EmpMaster publishedBy;

    @Column(name = "published_at")
    private LocalDateTime publishedAt;

    @OneToMany(mappedBy = "payslip", cascade = CascadeType.ALL, orphanRemoval = true)
    @Builder.Default
    private List<EmpPayslipLine> lines = new ArrayList<>();
}
