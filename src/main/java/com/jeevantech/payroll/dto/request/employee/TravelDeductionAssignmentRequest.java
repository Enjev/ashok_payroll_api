package com.jeevantech.payroll.dto.request.employee;

import jakarta.validation.constraints.NotEmpty;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDate;
import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class TravelDeductionAssignmentRequest {

    @NotEmpty(message = "At least one employee must be selected")
    private List<String> empNos;

    private LocalDate effectiveFrom;

    private LocalDate effectiveTo;

    @Builder.Default
    private String status = "ACTIVE";
}
