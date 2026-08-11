package com.jeevantech.payroll.entity.master;

import com.jeevantech.payroll.entity.BaseAuditEntity;
import jakarta.persistence.*;
import lombok.Data;
import lombok.EqualsAndHashCode;
import java.math.BigDecimal;


@EqualsAndHashCode(callSuper = true)
@Entity
@Table(name = "master_recommendation")
@Data
public class MasterRecommendation extends BaseAuditEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "recommendation_id")
    private Integer recommendationId;

    @Column(name = "name", nullable = false, length = 200)
    private String name;

    @Column(name = "phone_number", nullable = false, length = 50)
    private String phoneNumber;

    @Column(name = "is_active", nullable = false, columnDefinition = "integer default 1")
    private Integer isActive = 1;

    @Column(name = "amt_per_day", precision = 12, scale = 2)
    private BigDecimal amtPerDay;
}
