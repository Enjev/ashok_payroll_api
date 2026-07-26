package com.jeevantech.payroll.entity.auth;

import com.jeevantech.payroll.entity.BaseAuditEntity;
import jakarta.persistence.*;
import lombok.*;

@Entity
@Table(name = "auth_entity_operation",
       indexes = {
           @Index(name = "idx_auth_entity_operation_entity", columnList = "entity_id"),
           @Index(name = "idx_auth_entity_operation_operation", columnList = "auth_operation_id"),
           @Index(name = "idx_auth_entity_operation_active", columnList = "is_active")
       })
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class AuthEntityOperation extends BaseAuditEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "entity_operation_id")
    private Integer entityOperationId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "entity_id", nullable = false)
    private AuthEntity entity;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "auth_operation_id", nullable = false)
    private AuthOperation operation;

    @Column(name = "is_active", nullable = false)
    @Builder.Default
    private Boolean isActive = true;
}

