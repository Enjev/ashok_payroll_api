package com.jeevantech.payroll.entity.master;

import com.jeevantech.payroll.entity.BaseAuditEntity;
import jakarta.persistence.*;
import lombok.*;

@Entity
@Table(name = "master_work_capacity")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class MasterWorkCapacity extends BaseAuditEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "capacity_id")
    private Integer capacityId;

    @Column(name = "capacity_name", nullable = false, length = 100)
    private String capacityName;

    @Column(name = "description", length = 500)
    private String description;

    @Column(name = "is_active", columnDefinition = "integer default 1")
    private Integer isActive;

    @Column(name = "machine_count", columnDefinition = "integer default 0")
    private Integer machineCount;
}
