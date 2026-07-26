package com.jeevantech.payroll.entity.salary;

import com.jeevantech.payroll.entity.BaseAuditEntity;
import com.jeevantech.payroll.entity.employee.EmpMaster;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Map;

@Entity
@Table(name = "emp_it_declaration")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class EmpItDeclaration extends BaseAuditEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "emp_no", referencedColumnName = "emp_no")
    private EmpMaster employee;

    @Column(name = "financial_year", nullable = false, length = 9)
    private String financialYear;

    @Column(name = "section_80c", precision = 12, scale = 2)
    private BigDecimal section80c;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "section_80c_detail", columnDefinition = "jsonb")
    private Map<String, Object> section80cDetail;

    @Column(name = "section_80d", precision = 12, scale = 2)
    private BigDecimal section80d;

    @Column(name = "hra_rent_monthly", precision = 12, scale = 2)
    private BigDecimal hraRentMonthly;

    @Column(name = "landlord_pan", length = 10)
    private String landlordPan;

    @Column(name = "home_loan_interest", precision = 12, scale = 2)
    private BigDecimal homeLoanInterest;

    @Column(name = "nps_80ccd", precision = 12, scale = 2)
    private BigDecimal nps80ccd;

    @Column(name = "other_deductions", precision = 12, scale = 2)
    private BigDecimal otherDeductions;

    @Column(name = "total_declared", precision = 12, scale = 2)
    private BigDecimal totalDeclared;

    @Column(name = "status", length = 20)
    private String status;

    @Column(name = "submitted_at")
    private LocalDateTime submittedAt;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "approved_by", referencedColumnName = "emp_no")
    private EmpMaster approvedBy;

    @Column(name = "approved_at")
    private LocalDateTime approvedAt;

    @Column(name = "rejection_remarks", columnDefinition = "TEXT")
    private String rejectionRemarks;
}
