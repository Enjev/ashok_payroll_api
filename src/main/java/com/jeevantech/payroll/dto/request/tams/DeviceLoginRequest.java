package com.jeevantech.payroll.dto.request.tams;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "Device login request")
public class DeviceLoginRequest {

    @NotBlank(message = "Username is required")
    @Schema(description = "Device username", example = "kiosk-front-01")
    private String username;

    @NotBlank(message = "Password is required")
    @Schema(description = "Device password")
    private String password;

    @Schema(description = "Android hardware device ID (auto-bound on first login)")
    private String androidDeviceId;
}
