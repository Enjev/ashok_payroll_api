package com.jeevantech.payroll.entity.master;

import com.jeevantech.payroll.entity.BaseAuditEntity;
import jakarta.persistence.*;
import lombok.Data;
import lombok.EqualsAndHashCode;

@Data
@EqualsAndHashCode(callSuper = true)
@Entity
@Table(name = "master_variable",
       indexes = {
           @Index(name = "idx_variable_name", columnList = "variable_name"),
           @Index(name = "idx_variable_type", columnList = "type"),
           @Index(name = "idx_variable_status", columnList = "status")
       })
public class MasterVariable extends BaseAuditEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;

    @Column(name = "variable_name", nullable = true)
    private String variableName;

    /**
     * 0 -> Salary
     * 1 -> Incentive
     * 2 -> Deduction
     */
    @Column(name = "type")
    private Integer type;

    @Column(name = "pf")
    private Boolean pf;

    @Column(name = "esi")
    private Boolean esi;

    @Column(name = "bonus")
    private Boolean bonus;

    @Column(name = "el")
    private Boolean el;

    @Column(name = "gratuity")
    private Boolean gratuity;

    @Column(name = "ot")
    private Boolean ot;

    @Column(name = "status")
    private Integer status;
}
