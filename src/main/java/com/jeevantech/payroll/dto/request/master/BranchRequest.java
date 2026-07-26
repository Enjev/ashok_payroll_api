package com.jeevantech.payroll.dto.request.master;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Email;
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
@Schema(description = "Request object for creating/updating a branch")
public class BranchRequest {

    @Schema(description = "Branch ID (for updates)", example = "1")
    private Integer branchId;

    @NotNull(message = "Company ID is required")
    @Schema(description = "Company ID this branch belongs to", example = "1", requiredMode = Schema.RequiredMode.REQUIRED)
    private Integer companyId;

    @NotBlank(message = "Branch code is required")
    @Size(max = 20, message = "Branch code must not exceed 20 characters")
    @Schema(description = "Unique branch code", example = "JTECH-CHN-001", requiredMode = Schema.RequiredMode.REQUIRED)
    private String branchCode;

    @NotBlank(message = "Branch name is required")
    @Size(max = 255, message = "Branch name must not exceed 255 characters")
    @Schema(description = "Branch name", example = "Chennai Head Office", requiredMode = Schema.RequiredMode.REQUIRED)
    private String branchName;

    @Schema(description = "Branch address")
    private String address;

    @Schema(description = "Geographic location ID (from master_geo_tree)", example = "10")
    private Integer geoId;

    @Size(max = 20, message = "Phone number must not exceed 20 characters")
    @Schema(description = "Contact phone", example = "+91-44-12345678")
    private String phone;

    @Email(message = "Invalid email format")
    @Size(max = 255, message = "Email must not exceed 255 characters")
    @Schema(description = "Contact email", example = "chennai@jeevantech.com")
    private String email;

    @Schema(description = "Is this the head office?", example = "true")
    @Builder.Default
    private Boolean isHeadOffice = false;

    @Schema(description = "Active status", example = "true")
    @Builder.Default
    private Boolean isActive = true;
}

