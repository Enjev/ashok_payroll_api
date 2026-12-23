package com.jeevantech.payroll.dto.request.tams;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "Approve a machine that has called our server, and say what it is")
public class MachineApproveRequest {

    @NotBlank(message = "Machine name is required")
    @Size(max = 100, message = "Machine name must not exceed 100 characters")
    private String deviceName;

    @NotNull(message = "Branch is required")
    private Integer branchId;

    @NotBlank(message = "Direction is required")
    @Pattern(regexp = "^(IN|OUT|IN_AND_OUT)$", message = "Direction must be IN, OUT or IN_AND_OUT")
    private String deviceType;

    @Size(max = 60, message = "Time zone must not exceed 60 characters")
    @Schema(description = "Time zone the machine's clock is set to", example = "Asia/Kolkata")
    private String deviceTimezone;

    @Size(max = 50, message = "Location must not exceed 50 characters")
    private String locationId;

    @Schema(description = "eSSL numeric machine number, if the old sync agent knows it by one")
    private Integer deviceNo;

    @AssertTrue(message = "Confirm that the serial number matches the label on the machine")
    @Schema(description = "The approver has checked the serial against the physical machine")
    private boolean serialVerified;
}
