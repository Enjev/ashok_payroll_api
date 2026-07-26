package com.jeevantech.payroll.dto.response.master;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "Response object for branch details")
public class BranchResponse {

    @Schema(description = "Branch ID", example = "1")
    private Integer branchId;

    @Schema(description = "Company ID", example = "1")
    private Integer companyId;

    @Schema(description = "Company code", example = "JTECH001")
    private String companyCode;

    @Schema(description = "Company name", example = "JeevanTech Solutions Pvt Ltd")
    private String companyName;

    @Schema(description = "Unique branch code", example = "JTECH-CHN-001")
    private String branchCode;

    @Schema(description = "Branch name", example = "Chennai Head Office")
    private String branchName;

    @Schema(description = "Branch address")
    private String address;

    @Schema(description = "Geographic location ID", example = "10")
    private Integer geoId;

    @Schema(description = "Geographic location name", example = "Tamil Nadu")
    private String geoLocationName;

    @Schema(description = "Contact phone", example = "+91-44-12345678")
    private String phone;

    @Schema(description = "Contact email", example = "chennai@jeevantech.com")
    private String email;

    @Schema(description = "Is this the head office?", example = "true")
    private Boolean isHeadOffice;

    @Schema(description = "Active status", example = "true")
    private Boolean isActive;

    @Schema(description = "Created by user")
    private String createdBy;

    @Schema(description = "Creation timestamp")
    private LocalDateTime createdDateTime;

    @Schema(description = "Updated by user")
    private String updatedBy;

    @Schema(description = "Update timestamp")
    private LocalDateTime updatedDateTime;
}

