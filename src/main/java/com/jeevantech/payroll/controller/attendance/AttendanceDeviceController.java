package com.jeevantech.payroll.controller.attendance;

import com.jeevantech.payroll.dto.request.tams.DeviceRegistrationRequest;
import com.jeevantech.payroll.dto.request.tams.DeviceUpdateRequest;
import com.jeevantech.payroll.dto.response.ApiResponse;
import com.jeevantech.payroll.dto.response.tams.DeviceResponse;
import com.jeevantech.payroll.service.attendance.AttendanceDeviceService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/attendance-devices")
@RequiredArgsConstructor
@SecurityRequirement(name = "Bearer Authentication")
@Tag(name = "Attendance Device Management", description = "CRUD APIs for managing attendance kiosk devices")
public class AttendanceDeviceController {

    private final AttendanceDeviceService deviceService;

    @PostMapping
    @PreAuthorize("hasAuthority('ATTENDANCE_DEVICE:CREATE')")
    @Operation(summary = "Register device", description = "Register a new attendance kiosk device")
    public ResponseEntity<ApiResponse<DeviceResponse>> registerDevice(
            @Valid @RequestBody DeviceRegistrationRequest request) {
        DeviceResponse response = deviceService.registerDevice(request);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success("Device registered successfully", response));
    }

    @GetMapping
    @PreAuthorize("hasAuthority('ATTENDANCE_DEVICE:VIEW')")
    @Operation(summary = "List devices", description = "List all registered attendance devices")
    public ResponseEntity<ApiResponse<Page<DeviceResponse>>> listDevices(
            @RequestParam(required = false) String search, Pageable pageable) {
        Page<DeviceResponse> devices = deviceService.listDevices(search, pageable);
        return ResponseEntity.ok(ApiResponse.success("Devices retrieved successfully", devices));
    }

    @GetMapping("/{deviceId}")
    @PreAuthorize("hasAuthority('ATTENDANCE_DEVICE:VIEW')")
    @Operation(summary = "Get device", description = "Get details of a specific attendance device")
    public ResponseEntity<ApiResponse<DeviceResponse>> getDevice(
            @PathVariable Long deviceId) {
        DeviceResponse response = deviceService.getDevice(deviceId);
        return ResponseEntity.ok(ApiResponse.success("Device retrieved successfully", response));
    }

    @PutMapping("/{deviceId}")
    @PreAuthorize("hasAuthority('ATTENDANCE_DEVICE:UPDATE')")
    @Operation(summary = "Update device", description = "Update an existing attendance device")
    public ResponseEntity<ApiResponse<DeviceResponse>> updateDevice(
            @PathVariable Long deviceId,
            @Valid @RequestBody DeviceUpdateRequest request) {
        DeviceResponse response = deviceService.updateDevice(deviceId, request);
        return ResponseEntity.ok(ApiResponse.success("Device updated successfully", response));
    }

    @DeleteMapping("/{deviceId}")
    @PreAuthorize("hasAuthority('ATTENDANCE_DEVICE:DELETE')")
    @Operation(summary = "Deactivate device", description = "Deactivate an attendance device")
    public ResponseEntity<ApiResponse<Void>> deactivateDevice(
            @PathVariable Long deviceId) {
        deviceService.deactivateDevice(deviceId);
        return ResponseEntity.ok(ApiResponse.success("Device deactivated successfully", null));
    }

    @PostMapping("/{deviceId}/reset-password")
    @PreAuthorize("hasAuthority('ATTENDANCE_DEVICE:UPDATE')")
    @Operation(summary = "Reset device password", description = "Reset an attendance device password")
    public ResponseEntity<ApiResponse<Void>> resetDevicePassword(
            @PathVariable Long deviceId,
            @Valid @RequestBody com.jeevantech.payroll.dto.request.tams.DevicePasswordResetRequest request) {
        deviceService.resetDevicePassword(deviceId, request.getPassword());
        return ResponseEntity.ok(ApiResponse.success("Device password reset successfully", null));
    }
}

