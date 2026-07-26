package com.jeevantech.payroll.entity.master;

import com.jeevantech.payroll.entity.BaseAuditEntity;
import com.jeevantech.payroll.entity.master.MasterCommonLookup;
import com.jeevantech.payroll.entity.master.MasterShift;
import jakarta.persistence.*;
import lombok.Data;
import lombok.EqualsAndHashCode;
import org.hibernate.envers.Audited;
import org.hibernate.envers.RelationTargetAuditMode;

@Data
@EqualsAndHashCode(callSuper = true)
@Entity
@Table(name = "master_required_man_power")
@Audited(targetAuditMode = RelationTargetAuditMode.NOT_AUDITED)
public class RequiredManPower extends BaseAuditEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "division_id", nullable = false)
    private MasterCommonLookup division;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "department_id", nullable = false)
    private MasterCommonLookup department;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "shift_id", nullable = false)
    private MasterShift shift;

    @Column(name = "man_power_needed")
    private Integer manPowerNeeded;

    @Column(name = "weekoff_man_power")
    private Integer weekoffManPower;

    @Column(name = "absentees")
    private Integer absentees;

    @Column(name = "is_active")
    private Boolean isActive = true;
}
