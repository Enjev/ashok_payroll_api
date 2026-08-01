package com.jeevantech.payroll.entity.salary;

import com.jeevantech.payroll.entity.BaseAuditEntity;
import com.jeevantech.payroll.entity.employee.EmpMaster;
import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "payroll_run_entry",
       indexes = {
               @Index(name = "idx_pre_run_id", columnList = "run_id"),
               @Index(name = "idx_pre_emp_no", columnList = "emp_no")
       },
       uniqueConstraints = @UniqueConstraint(name = "uq_pre_run_emp", columnNames = {"run_id", "emp_no"}))
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class PayrollRunEntry extends BaseAuditEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "run_id", nullable = false)
    private PayrollRun payrollRun;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "emp_no", referencedColumnName = "emp_no", nullable = false)
    private EmpMaster employee;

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

    @Column(name = "status", nullable = false, length = 20)
    @Builder.Default
    private String status = "COMPUTED";

    @OneToMany(mappedBy = "payrollRunEntry", cascade = CascadeType.ALL, orphanRemoval = true)
    @Builder.Default
    private List<PayrollRunEntryLine> lines = new ArrayList<>();
}
