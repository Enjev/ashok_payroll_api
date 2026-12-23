package com.jeevantech.payroll.dto.request.tams;

import io.swagger.v3.oas.annotations.media.Schema;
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
@Schema(description = "Request to update an existing attendance device")
public class DeviceUpdateRequest {

    @Size(max = 100, message = "Device name must not exceed 100 characters")
    @Schema(description = "Updated device name", example = "Front Gate Kiosk 01 (Updated)")
    private String deviceName;

    @Schema(description = "eSSL numeric machine ID (e.g. 6, 8, 9, 10)", example = "6")
    private Integer deviceNo;

    @Schema(description = "Device type: IN, OUT, or IN_AND_OUT", example = "IN", allowableValues = {"IN", "OUT", "IN_AND_OUT"})
    private String deviceType;

    @Size(max = 100, message = "eSSL serial must not exceed 100 characters")
    @Schema(description = "eSSL biometric device serial number", example = "PGG2242200842")
    private String esslSerial;

    @Size(max = 50, message = "Location ID must not exceed 50 characters")
    @Schema(description = "Updated location identifier", example = "BRANCH-02")
    private String locationId;

    @Pattern(regexp = "^\\d{6}$", message = "PIN must be exactly 6 digits")
    @Schema(description = "New 6-digit PIN (optional)", example = "654321")
    private String pin;

    @Schema(description = "Branch ID to reassign device to", example = "2")
    private Integer branchId;

    @Size(max = 60, message = "Time zone must not exceed 60 characters")
    @Schema(description = "Time zone the machine's own clock is set to", example = "Asia/Kolkata")
    private String deviceTimezone;

    @Schema(description = "Whether the device is active")
    private Boolean isActive;
}
