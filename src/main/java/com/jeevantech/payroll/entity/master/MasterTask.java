package com.jeevantech.payroll.entity.master;

import com.jeevantech.payroll.entity.BaseAuditEntity;
import jakarta.persistence.*;
import lombok.Data;
import lombok.EqualsAndHashCode;

@EqualsAndHashCode(callSuper = true)
@Entity
@Table(name = "master_task")
@Data
public class MasterTask extends BaseAuditEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "task_id")
    private Integer taskId;

    @Column(name = "task_name", nullable = false, length = 100)
    private String taskName;

    @Column(name = "min_persons", nullable = false)
    private Integer minPersons = 1;

    @Column(name = "max_persons", nullable = false)
    private Integer maxPersons = 1;

    @Column(name = "division_id")
    private Long divisionId;

    @Column(name = "department_id")
    private Long departmentId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "division_id", insertable = false, updatable = false)
    private MasterCommonLookup division;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "department_id", insertable = false, updatable = false)
    private MasterCommonLookup department;

    @Column(name = "is_active", nullable = false, columnDefinition = "integer default 1")
    private Integer isActive = 1;
}
