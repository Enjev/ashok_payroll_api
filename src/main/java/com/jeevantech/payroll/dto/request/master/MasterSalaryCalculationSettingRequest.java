package com.jeevantech.payroll.dto.request.master;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/** Request body for creating or updating a salary calculation setting (never the JPA entity). */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class MasterSalaryCalculationSettingRequest {

    @NotNull(message = "Salary category is required")
    private Integer salaryCategoryId;

    /** MONTHLY, DAILY or WEEKLY (validated against the SalaryType enum). */
    @NotBlank(message = "Salary type is required")
    private String salaryType;

    /** Required for MONTHLY and WEEKLY; must be empty for DAILY (validated against the CalculationType enum). */
    private String calculationType;

    private Boolean isActive;
}
