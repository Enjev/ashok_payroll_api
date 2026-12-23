package com.jeevantech.payroll.dto.request.tams;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "Ask a machine to do something the next time it calls")
public class MachineCommandRequest {

    @NotBlank(message = "Command is required")
    @Pattern(regexp = "^(SYNC_LOGS|REBOOT|INFO|CHECK)$", message = "Command must be SYNC_LOGS, REBOOT, INFO or CHECK")
    private String commandType;

    @Schema(description = "SYNC_LOGS only: start of the period to resend (default: 3 days ago)")
    private LocalDateTime fromTime;

    @Schema(description = "SYNC_LOGS only: end of the period to resend (default: now)")
    private LocalDateTime toTime;
}
