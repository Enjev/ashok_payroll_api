package com.jeevantech.payroll.dto.request.auth;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AccessRoleRequest {

    private Integer accessRoleId;

    @NotBlank(message = "Access role name is required")
    @Size(max = 100, message = "Access role name must not exceed 100 characters")
    private String accessRoleName;

    @NotNull(message = "Role ID is required")
    private Integer roleId;

    private Boolean isActive;
}

