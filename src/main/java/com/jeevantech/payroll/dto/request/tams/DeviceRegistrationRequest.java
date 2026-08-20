package com.jeevantech.payroll.dto.request.tams;

import io.swagger.v3.oas.annotations.media.Schema;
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
@Schema(description = "Request to register a new attendance device")
public class DeviceRegistrationRequest {

    @NotBlank(message = "Device name is required")
    @Size(max = 100, message = "Device name must not exceed 100 characters")
    @Schema(description = "Friendly device name", example = "Front Gate Kiosk 01")
    private String deviceName;

    @Schema(description = "eSSL numeric machine ID (e.g. 6, 8, 9, 10)", example = "6")
    private Integer deviceNo;

    @Schema(description = "Device type: IN, OUT, or IN_AND_OUT", example = "IN", allowableValues = {"IN", "OUT", "IN_AND_OUT"})
    private String deviceType;

    @Size(max = 100, message = "eSSL serial must not exceed 100 characters")
    @Schema(description = "eSSL biometric device serial number", example = "PGG2242200842")
    private String esslSerial;

    @Size(max = 50, message = "Location ID must not exceed 50 characters")
    @Schema(description = "Location/site identifier", example = "HQ-MAIN")
    private String locationId;

    @NotBlank(message = "Device username is required")
    @Size(min = 3, max = 100, message = "Device username must be 3-100 characters")
    @Schema(description = "Unique login username for the device", example = "kiosk-front-01")
    private String deviceUsername;

    @NotBlank(message = "Password is required")
    @Size(min = 6, max = 100, message = "Password must be 6-100 characters")
    @Schema(description = "Initial password for device login")
    private String password;

    @NotBlank(message = "PIN is required")
    @Pattern(regexp = "^\\d{6}$", message = "PIN must be exactly 6 digits")
    @Schema(description = "6-digit PIN for kiosk exit", example = "123456")
    private String pin;

    @NotNull(message = "Branch ID is required")
    @Schema(description = "Branch ID to assign device to", example = "1")
    private Integer branchId;
}
