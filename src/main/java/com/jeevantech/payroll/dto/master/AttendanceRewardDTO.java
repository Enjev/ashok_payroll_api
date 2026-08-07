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
public class AttendanceRewardDTO {
    private Integer id;
    private String description;
    private BigDecimal minLeaves;
    private BigDecimal maxLeaves;
    private BigDecimal rewardAmount;
    private Integer status;
}
