package com.jeevantech.payroll.dto.master;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class FoodDeductionDTO {
    private Integer id;
    private String ruleName;
    private String salaryCategory;
    private Integer accommodationProvided;
    private BigDecimal deductionAmountPerDay;
    private Integer deductOnLeave;
    private Integer deductOnAbsent;
    private Integer status;
}
