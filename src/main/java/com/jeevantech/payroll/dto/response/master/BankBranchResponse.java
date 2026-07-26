package com.jeevantech.payroll.dto.response.master;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * DTO for bank branch responses from master_bank_branch table.
 * Includes the parent bank information from master_bank table.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class BankBranchResponse {
    private Integer branchId;
    private String branchName;
    private String ifscCode;
    private Boolean isActive;
    
    // Bank information from master_bank table
    private Integer bankId;
    private String bankName;
}