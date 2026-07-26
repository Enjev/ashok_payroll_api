package com.jeevantech.payroll.entity.auth;

import com.jeevantech.payroll.entity.BaseAuditEntity;
import jakarta.persistence.*;
import lombok.*;

@Entity
@Table(name = "auth_entity",
       indexes = {
           @Index(name = "idx_auth_entity_code", columnList = "entity_code"),
           @Index(name = "idx_auth_entity_active", columnList = "is_active")
       })
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class AuthEntity extends BaseAuditEntity {
   
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "entity_id")
    private Integer entityId;

    @Column(name = "entity_code", nullable = false, unique = true, length = 100)
    private String entityCode;

    @Column(name = "entity_name", nullable = false, length = 255)
    private String entityName;

    @Column(name = "is_active", nullable = false)
    @Builder.Default
    private Boolean isActive = true;
}

