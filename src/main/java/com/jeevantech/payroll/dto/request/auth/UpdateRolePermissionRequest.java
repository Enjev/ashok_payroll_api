package com.jeevantech.payroll.dto.request.auth;

import jakarta.validation.constraints.NotNull;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class UpdateRolePermissionRequest {
    /**
     * Frontend sends this as entityOperationId; it maps to permission ID.
     */
    @NotNull(message = "Permission ID is required")
    private Integer entityOperationId;

    @NotNull(message = "Role ID is required")
    private Integer roleId;

    /**
     * 1 to grant, 0 to revoke.
     */
    @NotNull(message = "Value is required")
    private Integer value;
}

