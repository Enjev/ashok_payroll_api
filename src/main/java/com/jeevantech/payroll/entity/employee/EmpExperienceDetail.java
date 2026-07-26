package com.jeevantech.payroll.entity.employee;

import com.jeevantech.payroll.entity.BaseAuditEntity;
import com.jeevantech.payroll.entity.master.MasterCommonLookup;
import jakarta.persistence.*;
import lombok.*;

@Entity
@Table(name = "emp_experience_detail",
       indexes = {
           @Index(name = "idx_experience_emp_no", columnList = "emp_no")
       })
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class EmpExperienceDetail extends BaseAuditEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "emp_no", nullable = false)
    private EmpMaster employee;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "exp_designation_fk", referencedColumnName = "lookup_id")
    private MasterCommonLookup designation;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "company_fk", referencedColumnName = "lookup_id")
    private MasterCommonLookup company;

    @Column(name = "responsibility", columnDefinition = "TEXT")
    private String responsibility;

    @Column(name = "period", length = 50)
    private String period;

    @Column(name = "salary", length = 20)
    private String salary;

    @Column(name = "speciality_skill", columnDefinition = "TEXT")
    private String specialitySkill;
}

