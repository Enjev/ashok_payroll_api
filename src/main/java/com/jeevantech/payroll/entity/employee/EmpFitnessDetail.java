package com.jeevantech.payroll.entity.employee;

import com.jeevantech.payroll.entity.BaseAuditEntity;
import com.jeevantech.payroll.entity.master.MasterCommonLookup;
import jakarta.persistence.*;
import lombok.*;

@Entity
@Table(name = "emp_fitness_detail",
       indexes = {
           @Index(name = "idx_fitness_emp_no", columnList = "emp_no")
       })
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class EmpFitnessDetail extends BaseAuditEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;

    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "emp_no", nullable = false, unique = true)
    private EmpMaster employee;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "blood_group_fk", referencedColumnName = "lookup_id")
    private MasterCommonLookup bloodGroup;

    @Column(name = "height", length = 10)
    private String height;

    @Column(name = "weight", length = 10)
    private String weight;

    @Column(name = "id_mark_1")
    private String idMark1;

    @Column(name = "id_mark_2")
    private String idMark2;

    @Column(name = "physical_challenge")
    @Builder.Default
    private Boolean physicalChallenge = false;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "handicap_cat_fk", referencedColumnName = "lookup_id")
    private MasterCommonLookup handicapCategory;
}

