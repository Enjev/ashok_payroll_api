package com.jeevantech.payroll.entity.auth;

import com.jeevantech.payroll.entity.BaseAuditEntity;
import jakarta.persistence.*;
import lombok.*;

@Entity
@Table(name = "auth_access_role",
       indexes = {
           @Index(name = "idx_auth_access_role_name", columnList = "access_role_name"),
           @Index(name = "idx_auth_access_role_role_id", columnList = "role_id"),
           @Index(name = "idx_auth_access_role_entity_op", columnList = "entity_operation_id"),
           @Index(name = "idx_auth_access_role_active", columnList = "is_active")
       })
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class AuthAccessRole extends BaseAuditEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "access_id")
    private Integer accessId;

    @Column(name = "access_role_name", nullable = false, length = 100)
    private String accessRoleName;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "role_id", nullable = false)
    private AuthRole role;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "entity_operation_id")
    private AuthEntityOperation entityOperation;

    @Column(name = "is_active", nullable = false)
    @Builder.Default
    private Boolean isActive = true;
}

