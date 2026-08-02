package com.jeevantech.payroll.entity.salary;

import com.jeevantech.payroll.entity.BaseAuditEntity;
import com.jeevantech.payroll.entity.master.MasterVariable;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.envers.Audited;
import org.hibernate.envers.RelationTargetAuditMode;

import java.math.BigDecimal;

@Entity
@Table(name = "emp_payslip_line")
@Audited(targetAuditMode = RelationTargetAuditMode.NOT_AUDITED)
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class EmpPayslipLine extends BaseAuditEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "payslip_id", nullable = false)
    private EmpPayslip payslip;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "variable_id")
    private MasterVariable variable;

    @Column(name = "variable_name", nullable = false)
    private String variableName;

    @Column(name = "line_type", nullable = false, length = 10)
    private String lineType;

    @Column(name = "amount", nullable = false, precision = 12, scale = 2)
    private BigDecimal amount;
}
