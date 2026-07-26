package com.jeevantech.payroll.entity.employee;

import com.jeevantech.payroll.entity.BaseAuditEntity;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.envers.Audited;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
@Entity
@Audited
@Table(name = "emp_reporting_manager", uniqueConstraints = {
    @UniqueConstraint(columnNames = {"emp_no", "manager_emp_no"})
})
public class EmpReportingManager extends BaseAuditEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "emp_no", referencedColumnName = "emp_no", insertable = false, updatable = false)
    private EmpMaster employee;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "emp_no", referencedColumnName = "emp_no", insertable = false, updatable = false)
    private EmpJobDetail jobDetail;

    @Column(name = "emp_no")
    private String empNo;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "manager_emp_no", referencedColumnName = "emp_no")
    private EmpMaster manager;

    @Column(name = "priority")
    private Integer priority;
}
