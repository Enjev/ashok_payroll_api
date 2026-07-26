package com.jeevantech.payroll.dto.request.auth;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PermissionRequest {

    private Integer permId;

    @NotBlank(message = "Permission code is required")
    @Size(max = 50, message = "Permission code must not exceed 50 characters")
    private String permCode;

    private String permGroup;
    private String description;
}

