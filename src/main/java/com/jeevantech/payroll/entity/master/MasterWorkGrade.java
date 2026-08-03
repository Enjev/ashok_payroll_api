package com.jeevantech.payroll.entity.master;

import com.jeevantech.payroll.entity.BaseAuditEntity;
import jakarta.persistence.*;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.math.BigDecimal;
import java.util.List;
import com.jeevantech.payroll.util.LongListConverter;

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

    @Convert(converter = LongListConverter.class)
    @Column(name = "work_capacity_id")
    private List<Long> workCapacityId;

    @Convert(converter = LongListConverter.class)
    @Column(name = "job_detail_id")
    private List<Long> jobDetailId;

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
