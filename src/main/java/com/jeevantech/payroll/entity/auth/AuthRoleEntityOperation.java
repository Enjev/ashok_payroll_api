package com.jeevantech.payroll.entity.auth;

import com.jeevantech.payroll.entity.BaseAuditEntity;
import jakarta.persistence.*;
import lombok.*;

@Entity
@Table(name = "auth_role_entity_operation", uniqueConstraints = {
        @UniqueConstraint(name = "unique_role_entity_operation", columnNames = { "role_id", "entity_operation_id" })
}, indexes = {
        @Index(name = "idx_role_entity_operation_role", columnList = "role_id"),
        @Index(name = "idx_role_entity_operation_entity_op", columnList = "entity_operation_id")
})
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class AuthRoleEntityOperation extends BaseAuditEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "reo_id")
    private Integer reoId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "role_id", nullable = false)
    private AuthRole role;

    @ManyToOne(fetch = FetchType.EAGER)
    @JoinColumn(name = "entity_operation_id", nullable = false)
    private AuthEntityOperation entityOperation;
}
