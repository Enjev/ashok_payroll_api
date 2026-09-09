package com.jeevantech.payroll.dto.master.bonus;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class BonusMasterResponse {

    private Long id;
    private Integer branchId;
    private String branchName;
    private String branchCode;
    private Integer salaryCategoryId;
    private String salaryCategoryName;
    private String fromMonth;
    private String toMonth;
    private BigDecimal bonusPercentage;
    private BigDecimal exGratia;
    private LocalDateTime createdDateTime;
    private LocalDateTime updatedDateTime;
}