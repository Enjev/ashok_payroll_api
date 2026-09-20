package com.jeevantech.payroll.entity.master;

import com.jeevantech.payroll.entity.BaseAuditEntity;
import jakarta.persistence.*;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.ToString;

import java.math.BigDecimal;
import java.util.HashSet;
import java.util.Set;

@EqualsAndHashCode(callSuper = true)

@Entity
@Table(name = "master_work_grade")
@Data
public class MasterWorkGrade extends BaseAuditEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "work_grade_id")
    private Integer workGradeId;

    @Column(name = "grade", nullable = false, length = 100)
    private String grade;

    @Column(name = "division_id")
    private Long divisionId;

    @Column(name = "department_id")
    private Long departmentId;

    // Kept out of equals/hashCode/toString on purpose.
    //
    // Lombok's @Data generates equals/hashCode over every field, so touching either of these
    // lazy collections in a HashSet — which is exactly what happens when a promotion's
    // Set<MasterWorkGrade> is populated — dereferenced the proxy and fired a SELECT per grade.
    // One page of ten promotions was issuing 22 extra queries for collections nothing on the
    // screen reads. Identity for this entity is its work_grade_id; its join tables are not part
    // of what makes two grades the same grade.
    @EqualsAndHashCode.Exclude
    @ToString.Exclude
    @ManyToMany(fetch = FetchType.LAZY, cascade = {CascadeType.PERSIST, CascadeType.MERGE})
    @JoinTable(
        name = "master_work_grade_capacity",
        joinColumns = @JoinColumn(name = "work_grade_id"),
        inverseJoinColumns = @JoinColumn(name = "capacity_id")
    )
    private Set<MasterWorkCapacity> workCapacities = new HashSet<>();

    @EqualsAndHashCode.Exclude
    @ToString.Exclude
    @ManyToMany(fetch = FetchType.LAZY, cascade = {CascadeType.PERSIST, CascadeType.MERGE})
    @JoinTable(
        name = "master_work_grade_job_detail",
        joinColumns = @JoinColumn(name = "work_grade_id"),
        inverseJoinColumns = @JoinColumn(name = "job_detail_id")
    )
    private Set<MasterJobDetail> jobDetails = new HashSet<>();

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "division_id", insertable = false, updatable = false)
    private MasterCommonLookup division;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "department_id", insertable = false, updatable = false)
    private MasterCommonLookup department;

    @Column(name = "efficiency", precision = 10, scale = 2)
    private BigDecimal efficiency;

    @Column(name = "salary", precision = 15, scale = 2)
    private BigDecimal salary;

    @Column(name = "is_active", nullable = false, columnDefinition = "integer default 1")
    private Integer isActive = 1;

}
