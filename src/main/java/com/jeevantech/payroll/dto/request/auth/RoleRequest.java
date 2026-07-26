package com.jeevantech.payroll.dto.request.auth;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class RoleRequest {

    private Integer roleId;

    @NotBlank(message = "Role code is required")
    @Size(max = 50, message = "Role code must not exceed 50 characters")
    private String roleCode;

    @Size(max = 100, message = "Role display name must not exceed 100 characters")
    private String roleDisplayName;

    private String roleDescription;
    private Boolean isActive;
    private String roleType;
    private List<Integer> permissionIds;
}

