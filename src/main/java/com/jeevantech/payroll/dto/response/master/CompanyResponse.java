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
@Schema(description = "Response object for company details")
public class CompanyResponse {

    @Schema(description = "Company ID", example = "1")
    private Integer companyId;

    @Schema(description = "Unique company code", example = "JTECH001")
    private String companyCode;

    @Schema(description = "Company name", example = "JeevanTech Solutions Pvt Ltd")
    private String companyName;

    @Schema(description = "Company registration number", example = "U72200TN2020PTC123456")
    private String companyRegNo;

    @Schema(description = "GST number", example = "33AABCU9603R1ZM")
    private String gstNo;

    @Schema(description = "Company PAN number", example = "AABCU9603R")
    private String panNo;

    @Schema(description = "Corporate Identity Number", example = "U72200TN2020PTC123456")
    private String cinNo;

    @Schema(description = "PF Registration Number")
    private String pfRegNo;

    @Schema(description = "ESI Registration Number")
    private String esiRegNo;

    @Schema(description = "EB Service Number")
    private String ebServiceNo;

    @Schema(description = "Company logo URL")
    private String logo;

    @Schema(description = "Company website", example = "https://www.jeevantech.com")
    private String website;

    @Schema(description = "Contact email", example = "info@jeevantech.com")
    private String email;

    @Schema(description = "Contact phone", example = "+91-44-12345678")
    private String phone;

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

