package com.jeevantech.payroll.dto.response.master;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.util.List;

/**
 * Response DTO for Salary Category with its child variables.
 * Used by endpoint: GET /api/v1/master/salary-category/{id}/variables
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CategoryVariablesResponse {
    
    private Integer categoryId;
    private String categoryName;
    private Integer salaryTypeId;
    private String salaryTypeLabel;
    private BigDecimal workingHours;
    private Integer status;
    
    private List<VariableDetail> variables;
    
    /**
     * Individual variable details with value in the context of this category
     */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class VariableDetail {
        private Integer variableId;
        private String variableName;
        
        /**
         * Variable Type:
         * 0 = Salary (Basic, DA, HRA, etc.)
         * 1 = Incentive (Bonus, Commission, etc.)
         * 2 = Deduction (TDS, Loan Recovery, etc.)
         */
        private Integer variableType;
        private String variableTypeLabel; // "Salary", "Incentive", "Deduction"
        
        /**
         * Value/Amount for this variable in this category
         * Could be fixed amount or percentage
         */
        private BigDecimal value;
        
        /**
         * Value Type: "FIXED", "PERCENTAGE"
         */
        private String valueType;
        
        // Flags for deductions/contributions
        private Boolean pf;      // Provident Fund
        private Boolean esi;     // Employee State Insurance
        private Boolean bonus;   // Bonus eligible
        private Boolean el;      // Earned Leave
        private Boolean gratuity; // Gratuity eligible
        private Boolean ot;      // Overtime eligible
    }
}
