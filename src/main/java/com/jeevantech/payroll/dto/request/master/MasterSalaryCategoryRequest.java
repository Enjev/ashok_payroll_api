package com.jeevantech.payroll.dto.request.master;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class MasterSalaryCategoryRequest {
    private Integer id;
    @jakarta.validation.constraints.NotBlank(message = "Category name is required")
    private String categoryName;
    private Integer salaryTypeId; // From MasterCommonLookup (Monthly/Bi-weekly etc.)
    private BigDecimal workingHours;
    private Integer status;
    /** Whether the category earns overtime on working days. Null on update keeps the current setting. */
    private Boolean otEligible;
    private List<SalaryStructureRequest> salaryStructures;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class SalaryStructureRequest {
        @jakarta.validation.constraints.NotNull(message = "Variable ID is required")
        private Integer variableId;
        private BigDecimal value;
    }
}
