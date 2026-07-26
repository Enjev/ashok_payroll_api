package com.jeevantech.payroll.entity.auth;

import com.jeevantech.payroll.entity.BaseAuditEntity;
import jakarta.persistence.*;
import lombok.*;

import java.util.HashSet;
import java.util.Set;

@Entity
@Table(name = "auth_permission",
       indexes = {
           @Index(name = "idx_auth_permission_code", columnList = "perm_code"),
           @Index(name = "idx_auth_permission_group", columnList = "perm_group")
       })
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class AuthPermission extends BaseAuditEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "perm_id")
    private Integer permId;

    @Column(name = "perm_code", nullable = false, unique = true, length = 50)
    private String permCode;

    @Column(name = "perm_group", length = 50)
    private String permGroup;

    @Column(name = "description")
    private String description;

    @ManyToMany(mappedBy = "permissions", fetch = FetchType.LAZY)
    @Builder.Default
    private Set<AuthRole> roles = new HashSet<>();
}

