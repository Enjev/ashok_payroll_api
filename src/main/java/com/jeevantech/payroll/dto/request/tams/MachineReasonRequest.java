package com.jeevantech.payroll.dto.request.tams;

import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class MachineReasonRequest {
    @Size(max = 255, message = "Reason must not exceed 255 characters")
    private String reason;
}
