package com.jeevantech.payroll.controller.auth;

import com.jeevantech.payroll.util.ClientIp;
import com.jeevantech.payroll.dto.request.tams.DeviceLoginRequest;
import com.jeevantech.payroll.dto.request.tams.PinValidationRequest;
import com.jeevantech.payroll.dto.response.ApiResponse;
import com.jeevantech.payroll.dto.response.tams.DeviceLoginResponse;
import com.jeevantech.payroll.service.attendance.AttendanceDeviceService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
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
            @Valid @RequestBody DeviceLoginRequest request,
            HttpServletRequest httpRequest) {
        DeviceLoginResponse response = deviceService.deviceLogin(request, clientIp(httpRequest));
        return ResponseEntity.ok(ApiResponse.success("Device login successful", response));
    }

    @PostMapping("/validate-pin")
    @Operation(summary = "Validate PIN", description = "Validate 6-digit PIN for kiosk management mode access. Returns 401 on a wrong PIN; 5 failed attempts per device and client IP lock that pair for 15 minutes (429 with Retry-After).")
    public ResponseEntity<ApiResponse<Map<String, Boolean>>> validatePin(
            @Valid @RequestBody PinValidationRequest request,
            HttpServletRequest httpRequest) {
        // 401 on a wrong PIN; 429 + Retry-After once the (device, IP) pair is locked.
        deviceService.validatePin(request, clientIp(httpRequest));
        return ResponseEntity.ok(ApiResponse.success("PIN validated successfully", Map.of("valid", true)));
    }

    /** Same approach as AuthController: server.forward-headers-strategy=native makes this the real client IP. */
    private static String clientIp(HttpServletRequest request) {
        return ClientIp.of(request);
    }
}
