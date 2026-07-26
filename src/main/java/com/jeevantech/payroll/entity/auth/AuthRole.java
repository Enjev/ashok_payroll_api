package com.jeevantech.payroll.entity.auth;

import com.jeevantech.payroll.entity.BaseAuditEntity;
import jakarta.persistence.*;
import lombok.*;

import java.util.HashSet;
import java.util.Set;

@Entity
@Table(name = "auth_role", indexes = {
        @Index(name = "idx_auth_role_code", columnList = "role_code"),
        @Index(name = "idx_auth_role_active", columnList = "is_active")
})
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class AuthRole extends BaseAuditEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "role_id")
    private Integer roleId;

    @Column(name = "role_code", nullable = false, unique = true, length = 50)
    private String roleCode;

    @Column(name = "role_display_name", length = 100)
    private String roleDisplayName;

    @Column(name = "role_description")
    private String roleDescription;

    @Column(name = "is_active", nullable = false)
    @Builder.Default
    private Boolean isActive = true;

    @Column(name = "role_type", length = 50)
    private String roleType;

    @ManyToMany(fetch = FetchType.LAZY)
    @JoinTable(name = "auth_role_permission", joinColumns = @JoinColumn(name = "role_id"), inverseJoinColumns = @JoinColumn(name = "perm_id"))
    @Builder.Default
    private Set<AuthPermission> permissions = new HashSet<>();

    // New RBAC structure: Role -> EntityOperation mapping
    @OneToMany(mappedBy = "role", fetch = FetchType.LAZY)
    @Builder.Default
    private Set<AuthRoleEntityOperation> roleEntityOperations = new HashSet<>();

    @ManyToMany(mappedBy = "roles", fetch = FetchType.LAZY)
    @Builder.Default
    private Set<AuthUser> users = new HashSet<>();
}
