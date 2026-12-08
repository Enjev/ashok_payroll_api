package com.jeevantech.payroll.controller.employee;

import com.jeevantech.payroll.dto.request.employee.PromotionDecisionDTO;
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
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import com.jeevantech.payroll.security.SecurityUtils;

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
        return ResponseEntity.ok(ApiResponse.success("Promotion submitted for HOD approval", null));
    }

    @GetMapping("/{empNo}")
    @PreAuthorize("hasAuthority('EMPLOYEE:VIEW_ALL') or hasAuthority('EMPLOYEE:VIEW_OWN')")
    @Operation(summary = "Get promotion history", description = "Retrieve promotion history for a specific employee")
    public ResponseEntity<ApiResponse<List<PromotionResponseDTO>>> getPromotionHistory(@PathVariable String empNo) {
        List<PromotionResponseDTO> history = promotionService.getPromotionHistory(empNo);
        return ResponseEntity.ok(ApiResponse.success("Promotion history fetched successfully", history));
    }

    private static final String ANY_STAGE = "hasAnyAuthority('PROMOTION_APPROVAL:APPROVE_HOD','PROMOTION_APPROVAL:APPROVE_GM','PROMOTION_APPROVAL:APPROVE_MD')";

    private static Set<String> authorities(Authentication auth) {
        return auth.getAuthorities().stream().map(GrantedAuthority::getAuthority).collect(Collectors.toSet());
    }

    @GetMapping("/pending")
    @PreAuthorize(ANY_STAGE)
    @Operation(summary = "Promotions waiting at my stage", description = "Promotions waiting for the caller's approval stage (HOD, GM or MD)")
    public ResponseEntity<ApiResponse<List<PromotionResponseDTO>>> getPendingPromotions(Authentication auth) {
        return ResponseEntity.ok(ApiResponse.success("Pending promotions fetched successfully",
                promotionService.getAwaitingMyStage(SecurityUtils.currentActorId().orElse(null), authorities(auth))));
    }

    @GetMapping("/in-progress")
    @PreAuthorize("hasAuthority('EMPLOYEE:VIEW_ALL')")
    @Operation(summary = "All promotions in the approval chain", description = "HR overview of every promotion still waiting for HOD, GM or MD")
    public ResponseEntity<ApiResponse<List<PromotionResponseDTO>>> getInProgress(Authentication auth) {
        return ResponseEntity.ok(ApiResponse.success("Promotions in progress fetched successfully",
                promotionService.getAllInProgress(SecurityUtils.currentActorId().orElse(null), authorities(auth))));
    }

    @PutMapping("/{id}/approve")
    @PreAuthorize(ANY_STAGE)
    @Operation(summary = "Approve promotion", description = "Sign the stage the promotion is waiting at (HOD, then GM, then MD)")
    public ResponseEntity<ApiResponse<PromotionResponseDTO>> approvePromotion(
            @PathVariable Integer id, @Valid @RequestBody(required = false) PromotionDecisionDTO decision, Authentication auth) {
        PromotionResponseDTO result = promotionService.approvePromotion(id,
                decision != null ? decision.getStage() : null, decision != null ? decision.getRemarks() : null,
                SecurityUtils.currentActorId().orElse(null), authorities(auth));
        String message = result.getCurrentStage() != null
                ? "Approved. Now waiting for " + result.getCurrentStageLabel()
                : "Approved. The promotion will apply on its effective date";
        return ResponseEntity.ok(ApiResponse.success(message, result));
    }

    @PutMapping("/{id}/reject")
    @PreAuthorize(ANY_STAGE)
    @Operation(summary = "Reject promotion", description = "Reject at the current stage with remarks; the promotion ends as REJECTED")
    public ResponseEntity<ApiResponse<PromotionResponseDTO>> rejectPromotion(
            @PathVariable Integer id, @Valid @RequestBody(required = false) PromotionDecisionDTO decision, Authentication auth) {
        PromotionResponseDTO result = promotionService.rejectPromotion(id,
                decision != null ? decision.getStage() : null, decision != null ? decision.getRemarks() : null,
                SecurityUtils.currentActorId().orElse(null), authorities(auth));
        return ResponseEntity.ok(ApiResponse.success("Promotion rejected", result));
    }
}
