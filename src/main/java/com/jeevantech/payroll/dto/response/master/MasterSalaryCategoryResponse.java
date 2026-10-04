package com.jeevantech.payroll.dto.response.master;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class MasterSalaryCategoryResponse {
    private Integer id;
    private String categoryName;
    private Integer salaryTypeId;
    private String salaryTypeLabel;
    private BigDecimal workingHours;
    private Integer status;
    private Boolean otEligible;
    private List<SalaryStructureResponse> salaryStructures;

    private String createdBy;
    private LocalDateTime createdDateTime;
    private String updatedBy;
    private LocalDateTime updatedDateTime;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class SalaryStructureResponse {
        private Integer id;
        private Integer variableId;
        private String variableName;
        private Integer variableType; // 0: Salary, 1: Incentive, 2: Deduction
        private BigDecimal value;
        private String valueType; // PERCENTAGE or FIXED; null on legacy rows
    }
}
