package com.jeevantech.payroll.dto.request.master;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "Request object for creating/updating a company")
public class CompanyRequest {

    @Schema(description = "Company ID (for updates)", example = "1")
    private Integer companyId;

    @NotBlank(message = "Company code is required")
    @Size(max = 20, message = "Company code must not exceed 20 characters")
    @Pattern(regexp = "^[a-zA-Z0-9]+$", message = "Company code must be alphanumeric")
    @Schema(description = "Unique company code", example = "JTECH001", requiredMode = Schema.RequiredMode.REQUIRED)
    private String companyCode;

    @NotBlank(message = "Company name is required")
    @Size(max = 255, message = "Company name must not exceed 255 characters")
    @Schema(description = "Company name", example = "JeevanTech Solutions Pvt Ltd", requiredMode = Schema.RequiredMode.REQUIRED)
    private String companyName;

    @Size(max = 50, message = "Registration number must not exceed 50 characters")
    @Schema(description = "Company registration number", example = "U72200TN2020PTC123456")
    private String companyRegNo;

    @Size(max = 20, message = "GST number must not exceed 20 characters")
    @Pattern(regexp = "^$|^[0-9]{2}[A-Z]{5}[0-9]{4}[A-Z]{1}[1-9A-Z]{1}Z[0-9A-Z]{1}$", 
             message = "Invalid GST number format")
    @Schema(description = "GST number", example = "33AABCU9603R1ZM")
    private String gstNo;

    @Size(max = 10, message = "PAN number must not exceed 10 characters")
    @Pattern(regexp = "^$|^[A-Z]{5}[0-9]{4}[A-Z]{1}$", message = "Invalid PAN number format")
    @Schema(description = "Company PAN number", example = "AABCU9603R")
    private String panNo;

    @Size(max = 25, message = "CIN number must not exceed 25 characters")
    @Schema(description = "Corporate Identity Number", example = "U72200TN2020PTC123456")
    private String cinNo;

    @Size(max = 50, message = "PF Registration number must not exceed 50 characters")
    @Schema(description = "PF Registration Number")
    private String pfRegNo;

    @Size(max = 50, message = "ESI Registration number must not exceed 50 characters")
    @Schema(description = "ESI Registration Number")
    private String esiRegNo;

    @Size(max = 50, message = "EB Service number must not exceed 50 characters")
    @Schema(description = "EB Service Number")
    private String ebServiceNo;

    @Schema(description = "Company logo URL")
    private String logo;

    @Size(max = 255, message = "Website URL must not exceed 255 characters")
    @Schema(description = "Company website", example = "https://www.jeevantech.com")
    private String website;

    @Email(message = "Invalid email format")
    @Size(max = 255, message = "Email must not exceed 255 characters")
    @Schema(description = "Contact email", example = "info@jeevantech.com")
    private String email;

    @Pattern(regexp = "^$|^[0-9]{10}$", message = "Phone number must be exactly 10 digits")
    @Schema(description = "Contact phone (10 digits, optional)", example = "4412345678")
    private String phone;

    @Schema(description = "Active status", example = "true")
    @Builder.Default
    private Boolean isActive = true;
}

