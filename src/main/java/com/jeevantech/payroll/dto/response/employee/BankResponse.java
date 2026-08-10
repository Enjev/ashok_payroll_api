package com.jeevantech.payroll.dto.response.employee;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class BankResponse {
    private Integer branchId;
    private String bankName;
    private String branchName;
    private String ifscCode;
    private String nameInBank;
    private String acNo;
    private String status;
    private String accountType;
    private Boolean isPrimary;
    private String passbookImage;
}
