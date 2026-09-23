package com.jeevantech.payroll.dto.salary.distribution;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDate;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PaymentDistributionItemDTO {
    private Long id;
    private String empNo;
    private String empName;
    private String salaryCategory;
    private Integer salaryCategoryId;
    private String earningsType;
    private String earningPeriod;
    private LocalDate paidDate;
    private BigDecimal paidAmount;
    private String bankAcNo;
    private String ifscCode;
    private String bankName;
    private String branchName;
    private Integer branchId;
    private String divisionName;
    private Integer divisionId;
    private String departmentName;
    private Integer departmentId;
    private Long companyId;
    private String companyName;
    private Long companyBankAccountId;
    private String companyBankName;
    private String companyBankAcNo;
    private String companyBankIfsc;
    private String status;
    private String remarks;
}
