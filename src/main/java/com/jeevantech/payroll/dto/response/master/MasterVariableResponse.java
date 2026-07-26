package com.jeevantech.payroll.dto.response.master;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class MasterVariableResponse {

    private Integer id;
    private String variableName;
    private Integer type; // 0: Salary, 1: Incentive, 2: Deduction
    private String typeDescription; // Computed field for UI display if needed
    private Boolean pf;
    private Boolean esi;
    private Boolean bonus;
    private Boolean el;
    private Boolean gratuity;
    private Boolean ot;
    private Integer status;
    private String createdBy;
    private LocalDateTime createdDateTime;
    private String updatedBy;
    private LocalDateTime updatedDateTime;
}
