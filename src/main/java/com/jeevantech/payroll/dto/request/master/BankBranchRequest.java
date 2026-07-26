package com.jeevantech.payroll.dto.request.master;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * DTO for creating/updating bank branches in master_bank_branch table.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class BankBranchRequest {
    
    private Integer branchId;
    
    @NotNull(message = "Bank ID is required")
    private Integer bankId;
   
    @NotBlank(message = "Branch name is required")
    private String branchName;
    
    @NotBlank(message = "IFSC code is required")
    @Size(min = 11, max = 11, message = "IFSC code must be exactly 11 characters")
    @Pattern(regexp = "^[A-Z]{4}0[A-Z0-9]{6}$", message = "Invalid IFSC code format")
    private String ifscCode;
    
    private Boolean isActive;
}