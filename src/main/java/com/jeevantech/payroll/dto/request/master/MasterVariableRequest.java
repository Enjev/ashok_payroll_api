package com.jeevantech.payroll.dto.request.master;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class MasterVariableRequest {

    private Integer id;

    @NotBlank(message = "Variable name is required")
    private String variableName;

    @NotNull(message = "Type is required (0: Salary, 1: Incentive, 2: Deduction)")
    @Min(value = 0, message = "Type must be 0, 1, or 2")
    @Max(value = 2, message = "Type must be 0, 1, or 2")
    private Integer type;

    private Boolean pf;
    private Boolean esi;
    private Boolean bonus;
    private Boolean el;
    private Boolean gratuity;
    private Boolean ot;
    
    private Integer status;
}
