package com.jeevantech.payroll.dto.request.tams;

import jakarta.validation.constraints.NotBlank;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ManualMapPunchRequest {

    private String sourceCode;

    @NotBlank(message = "Target employee number is required")
    private String targetEmpNo;

    private String notes;
}
