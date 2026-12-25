package com.jeevantech.payroll.dto.request.tams;

import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class MachineProcessingRequest {
    @NotNull(message = "Say whether processing should be on or off")
    private Boolean enabled;

    /** Required when switching on: punches before this date are never counted. */
    private java.time.LocalDate countFrom;
}
