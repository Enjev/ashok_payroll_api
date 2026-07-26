package com.jeevantech.payroll.dto.response.master;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class BankResponse {
    
    private Integer bankId;
    private String bankName;
    private String bankCode;
    private Boolean isActive;
    private Long branchCount;
}
