package com.jeevantech.payroll.dto.response.auth;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class RoleResponse {
    private Integer roleId;
    private String roleCode;
    private String roleDisplayName;
    private String roleDescription;
    private Boolean isActive;
    private String roleType;
    private List<PermissionResponse> permissions;
}

