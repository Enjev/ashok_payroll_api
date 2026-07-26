package com.jeevantech.payroll.entity.auth;

import com.jeevantech.payroll.entity.BaseAuditEntity;
import jakarta.persistence.*;
import lombok.*;

@Entity
@Table(name = "auth_operation",
       indexes = {
           @Index(name = "idx_auth_operation_name", columnList = "auth_operation_name"),
           @Index(name = "idx_auth_operation_active", columnList = "is_active")
       })
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class AuthOperation extends BaseAuditEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "auth_operation_id")
    private Integer operationId;

    @Column(name = "auth_operation_name", nullable = false, length = 255)
    private String operationName;

    @Column(name = "is_active", nullable = false)
    @Builder.Default
    private Boolean isActive = true;
}

