package com.jeevantech.payroll.dto.master;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class RateMultiplierDTO {
    private Integer id;
    private String salaryCategory;
    private String multiplier;
    private Integer status;
}
