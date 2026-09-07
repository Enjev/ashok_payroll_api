package com.jeevantech.payroll.dto.request.leave;

import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class EarnedLeavePayoutRequest {
    @NotNull(message = "Calculation year is required")
    private Integer calculationYear;

    private List<String> empNos;
    private Boolean selectAll;
}
