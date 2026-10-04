package com.jeevantech.payroll.dto.request.master;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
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
@Schema(description = "Request object for creating or updating a company bank account")
public class CompanyBankAccountRequest {

    @Schema(description = "Bank Account ID (for updates)", example = "1")
    private Integer bankAccountId;

    @NotNull(message = "Company ID is required")
    @Schema(description = "Company ID this bank account belongs to", example = "1", requiredMode = Schema.RequiredMode.REQUIRED)
    private Integer companyId;

    @NotBlank(message = "Bank name is required")
    @Size(max = 255, message = "Bank name must not exceed 255 characters")
    @Schema(description = "Name of the bank", example = "State Bank of India", requiredMode = Schema.RequiredMode.REQUIRED)
    private String bankName;

    @NotBlank(message = "IFSC code is required")
    @Pattern(regexp = "^[A-Z]{4}0[A-Z0-9]{6}$", message = "Enter valid 11-character IFSC code (e.g. SBIN0001234)")
    @Schema(description = "Bank IFSC code", example = "SBIN0001234", requiredMode = Schema.RequiredMode.REQUIRED)
    private String ifscCode;

    @NotBlank(message = "Account number is required")
    @Size(max = 50, message = "Account number must not exceed 50 characters")
    @Pattern(regexp = "^[0-9A-Za-z]+$", message = "Account number should contain only letters and digits")
    @Schema(description = "Bank account number", example = "123456789012", requiredMode = Schema.RequiredMode.REQUIRED)
    private String accountNumber;

    @NotBlank(message = "Account type is required")
    @Size(max = 50, message = "Account type must not exceed 50 characters")
    @Schema(description = "Type of account (Saving, OCC Account, OD Account, Current Account, Loan, BG, MMD, FD)", example = "Current Account", requiredMode = Schema.RequiredMode.REQUIRED)
    private String accountType;

    @NotBlank(message = "Account purpose is required")
    @Size(max = 255, message = "Account purpose must not exceed 255 characters")
    @Schema(description = "Purpose of the bank account", example = "Salary Disbursement", requiredMode = Schema.RequiredMode.REQUIRED)
    private String accountPurpose;

    @NotBlank(message = "City is required")
    @Size(max = 100, message = "City must not exceed 100 characters")
    @Schema(description = "City where bank branch is located", example = "Coimbatore", requiredMode = Schema.RequiredMode.REQUIRED)
    private String city;

    @Schema(description = "Account status (Active/Inactive)", example = "Active")
    @Builder.Default
    private String status = "Active";

    @Schema(description = "Active status boolean", example = "true")
    @Builder.Default
    private Boolean isActive = true;
}