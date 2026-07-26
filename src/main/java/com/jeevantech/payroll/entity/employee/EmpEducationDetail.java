package com.jeevantech.payroll.entity.employee;

import com.jeevantech.payroll.entity.BaseAuditEntity;
import com.jeevantech.payroll.entity.master.MasterCommonLookup;
import com.jeevantech.payroll.entity.master.MasterEduTree;
import jakarta.persistence.*;
import lombok.*;

@Entity
@Table(name = "emp_education_detail", indexes = {
        @Index(name = "idx_education_emp_no", columnList = "emp_no")
})
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class EmpEducationDetail extends BaseAuditEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "emp_no", nullable = false)
    private EmpMaster employee;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "qualification_fk", referencedColumnName = "lookup_id", nullable = true)
    private MasterCommonLookup qualification;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "clg_department", referencedColumnName = "lookup_id")
    private MasterCommonLookup collegeDepartment;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "university_board_fk", referencedColumnName = "edu_node_id")
    private MasterEduTree universityBoard;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "institute_node_fk", referencedColumnName = "edu_node_id")
    private MasterEduTree institute;

    @Column(name = "score", length = 10)
    private String score;

    @Column(name = "year_pass")
    private Integer yearPass;
}
