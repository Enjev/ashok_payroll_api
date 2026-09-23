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
@Schema(description = "Response object for company bank account details")
public class CompanyBankAccountResponse {

    @Schema(description = "Bank Account ID", example = "1")
    private Integer bankAccountId;

    @Schema(description = "Company ID", example = "1")
    private Integer companyId;

    @Schema(description = "Company code", example = "ATM-1")
    private String companyCode;

    @Schema(description = "Company name", example = "Ashok Textile Mills Pvt Ltd")
    private String companyName;

    @Schema(description = "Name of the bank", example = "State Bank of India")
    private String bankName;

    @Schema(description = "Bank IFSC code", example = "SBIN0001234")
    private String ifscCode;

    @Schema(description = "Bank account number", example = "123456789012")
    private String accountNumber;

    @Schema(description = "Type of account", example = "Current Account")
    private String accountType;

    @Schema(description = "Purpose of the account", example = "Salary Disbursement")
    private String accountPurpose;

    @Schema(description = "City where bank branch is located", example = "Coimbatore")
    private String city;

    @Schema(description = "Account status string", example = "Active")
    private String status;

    @Schema(description = "Active status boolean", example = "true")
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