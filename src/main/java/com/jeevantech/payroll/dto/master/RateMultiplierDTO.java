package com.jeevantech.payroll.dto.master;

import jakarta.validation.constraints.NotBlank;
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

    private Integer salaryCategoryId;
    private String salaryCategoryName;

    // NOTE: this field is conceptually a "multiplier type" (e.g. Holiday, Overtime),
    // not a link to MasterSalaryCategory. TODO: rename to multiplierType in a future refactor (M1).
    @NotBlank(message = "Salary category / multiplier type is required")
    private String salaryCategory;

    @NotBlank(message = "Multiplier value is required")
    private String multiplier;

    private Integer status;
}
