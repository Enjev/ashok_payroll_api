package com.jeevantech.payroll.controller.master;

import com.jeevantech.payroll.config.PaginationConfig;
import com.jeevantech.payroll.dto.request.master.MasterPermissionSettingRequest;
import com.jeevantech.payroll.dto.response.ApiResponse;
import com.jeevantech.payroll.dto.response.master.MasterPermissionSettingResponse;
import com.jeevantech.payroll.service.master.MasterPermissionSettingService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.HashMap;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/master/permission-settings")
@RequiredArgsConstructor
public class MasterPermissionSettingController {

    private final MasterPermissionSettingService permissionSettingService;

    @GetMapping
    @PreAuthorize("hasAuthority('PAYROLL_SETTINGS:VIEW_ALL')")
    public ResponseEntity<ApiResponse<Map<String, Object>>> searchSettings(
            @RequestParam(required = false) String search,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size,
            @RequestParam(defaultValue = "id") String sortBy,
            @RequestParam(defaultValue = "desc") String sortDir) {
        int cappedSize = PaginationConfig.capSize(size);
        Pageable pageable = PageRequest.of(page, cappedSize);
        Page<MasterPermissionSettingResponse> result = permissionSettingService.searchPermissionSettings(search, pageable);
        
        Map<String, Object> response = new HashMap<>();
        response.put("content", result.getContent());
        response.put("totalElements", result.getTotalElements());
        response.put("totalPages", result.getTotalPages());
        response.put("currentPage", result.getNumber());
        response.put("pageSize", result.getSize());
                
        return ResponseEntity.ok(ApiResponse.success(response));
    }

    @PostMapping
    @PreAuthorize("hasAuthority('PAYROLL_SETTINGS:CREATE')")
    public ResponseEntity<ApiResponse<MasterPermissionSettingResponse>> createSetting(
            @Valid @RequestBody MasterPermissionSettingRequest request) {
        MasterPermissionSettingResponse response = permissionSettingService.createSetting(request);
        return ResponseEntity.ok(ApiResponse.success("Permission setting created successfully", response));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAuthority('PAYROLL_SETTINGS:UPDATE')")
    public ResponseEntity<ApiResponse<MasterPermissionSettingResponse>> updateSetting(
            @PathVariable Integer id,
            @Valid @RequestBody MasterPermissionSettingRequest request) {
        MasterPermissionSettingResponse response = permissionSettingService.updateSetting(id, request);
        return ResponseEntity.ok(ApiResponse.success("Permission setting updated successfully", response));
    }
}
