package com.jeevantech.payroll.dto.response.auth;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AccessRoleResponse {
    private Integer accessId;
    private Integer accessRoleId; // Alias for accessId for frontend compatibility
    private String accessRoleName;
    private Integer roleId;
    private String roleName;
    private String roleCode;
    private Boolean isActive;
    private Integer status; // 0 or 1 for frontend compatibility
}

