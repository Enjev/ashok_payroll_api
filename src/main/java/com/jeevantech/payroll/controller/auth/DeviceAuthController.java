package com.jeevantech.payroll.controller.auth;

import com.jeevantech.payroll.dto.request.tams.DeviceLoginRequest;
import com.jeevantech.payroll.dto.request.tams.PinValidationRequest;
import com.jeevantech.payroll.dto.response.ApiResponse;
import com.jeevantech.payroll.dto.response.tams.DeviceLoginResponse;
import com.jeevantech.payroll.service.attendance.AttendanceDeviceService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/v1/device-auth")
@RequiredArgsConstructor
@Tag(name = "Device Authentication", description = "Authentication APIs for attendance kiosk devices")
public class DeviceAuthController {

    private final AttendanceDeviceService deviceService;

    @PostMapping("/login")
    @Operation(summary = "Device login", description = "Authenticate a kiosk device and get JWT token. Android device ID is auto-bound on first login.")
    public ResponseEntity<ApiResponse<DeviceLoginResponse>> deviceLogin(
            @Valid @RequestBody DeviceLoginRequest request) {
        DeviceLoginResponse response = deviceService.deviceLogin(request);
        return ResponseEntity.ok(ApiResponse.success("Device login successful", response));
    }

    @PostMapping("/validate-pin")
    @Operation(summary = "Validate PIN", description = "Validate 6-digit PIN for kiosk management mode access")
    public ResponseEntity<ApiResponse<Map<String, Boolean>>> validatePin(
            @Valid @RequestBody PinValidationRequest request) {
        boolean valid = deviceService.validatePin(request);
        return ResponseEntity.ok(ApiResponse.success(
                valid ? "PIN validated successfully" : "Invalid PIN",
                Map.of("valid", valid)));
    }
}
