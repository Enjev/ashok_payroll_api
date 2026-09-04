package com.jeevantech.payroll.controller.employee;

import com.jeevantech.payroll.dto.request.salary.SettlementSaveRequest;
import com.jeevantech.payroll.dto.response.ApiResponse;
import com.jeevantech.payroll.dto.response.salary.SettlementPreviewResponse;
import com.jeevantech.payroll.service.salary.SettlementEngineService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

@Slf4j
@RestController
@RequestMapping("/api/v1/employees/{empNo}/exit-process/{exitId}/settlement")
@RequiredArgsConstructor
@SecurityRequirement(name = "Bearer Authentication")
@Tag(name = "Employee Exit Settlement", description = "Full and Final Settlement APIs")
public class EmployeeSettlementController {

    private final SettlementEngineService settlementEngineService;

    @GetMapping("/preview")
    @PreAuthorize("hasAuthority('EMPLOYEE:VIEW_ALL')")
    @Operation(summary = "Preview final settlement", description = "Generates a real-time preview of the Full & Final settlement")
    public ResponseEntity<ApiResponse<SettlementPreviewResponse>> previewSettlement(
            @PathVariable String empNo,
            @PathVariable Integer exitId) {
        
        SettlementPreviewResponse response = settlementEngineService.previewSettlement(empNo, exitId);
        return ResponseEntity.ok(ApiResponse.success(response));
    }

    @PostMapping
    @PreAuthorize("hasAuthority('EMPLOYEE:UPDATE')")
    @Operation(summary = "Save settlement", description = "Saves the Full & Final settlement for approval")
    public ResponseEntity<ApiResponse<Void>> saveSettlement(
            @PathVariable String empNo,
            @PathVariable Integer exitId,
            @Valid @RequestBody SettlementSaveRequest request) {
        
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated() || auth.getName() == null || auth.getName().isBlank()) {
            throw new org.springframework.security.access.AccessDeniedException("No authenticated principal found");
        }
        String currentUser = auth.getName();
        
        settlementEngineService.saveSettlement(empNo, exitId, request, currentUser);
        return ResponseEntity.ok(ApiResponse.success("Settlement saved successfully and pending approval", null));
    }

    @PutMapping("/approve")
    @PreAuthorize("hasAuthority('EMPLOYEE:APPROVE')")
    @Operation(summary = "Approve settlement", description = "Approves a pending Full & Final settlement")
    public ResponseEntity<ApiResponse<Void>> approveSettlement(
            @PathVariable String empNo,
            @PathVariable Integer exitId) {
        
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated() || auth.getName() == null || auth.getName().isBlank()) {
            throw new org.springframework.security.access.AccessDeniedException("No authenticated principal found");
        }
        String approver = auth.getName();
        
        settlementEngineService.approveSettlement(empNo, exitId, approver);
        return ResponseEntity.ok(ApiResponse.success("Settlement approved successfully", null));
    }
}
