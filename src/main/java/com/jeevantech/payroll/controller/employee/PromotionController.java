package com.jeevantech.payroll.controller.employee;

import com.jeevantech.payroll.dto.request.employee.PromotionRequestDTO;
import com.jeevantech.payroll.dto.response.ApiResponse;
import com.jeevantech.payroll.dto.response.employee.PromotionResponseDTO;
import com.jeevantech.payroll.service.employee.PromotionService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import jakarta.validation.Valid;

import java.util.List;

@RestController
@RequestMapping("/api/v1/promotions")
@RequiredArgsConstructor
@SecurityRequirement(name = "Bearer Authentication")
@Tag(name = "Promotion Management", description = "Employee promotion management APIs")
public class PromotionController {

    private final PromotionService promotionService;

    @PostMapping
    @PreAuthorize("hasAuthority('EMPLOYEE:UPDATE')")
    @Operation(summary = "Create promotion", description = "Create a new promotion record for an employee")
    public ResponseEntity<ApiResponse<String>> createPromotion(@Valid @RequestBody PromotionRequestDTO request) {
        promotionService.createPromotion(request);
        return ResponseEntity.ok(ApiResponse.success("Promotion saved successfully", null));
    }

    @GetMapping("/{empNo}")
    @PreAuthorize("hasAuthority('EMPLOYEE:VIEW_ALL') or hasAuthority('EMPLOYEE:VIEW_OWN')")
    @Operation(summary = "Get promotion history", description = "Retrieve promotion history for a specific employee")
    public ResponseEntity<ApiResponse<List<PromotionResponseDTO>>> getPromotionHistory(@PathVariable String empNo) {
        List<PromotionResponseDTO> history = promotionService.getPromotionHistory(empNo);
        return ResponseEntity.ok(ApiResponse.success("Promotion history fetched successfully", history));
    }
}
