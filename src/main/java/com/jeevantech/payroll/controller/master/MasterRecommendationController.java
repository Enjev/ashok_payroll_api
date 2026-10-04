package com.jeevantech.payroll.controller.master;

import com.jeevantech.payroll.config.PaginationConfig;
import com.jeevantech.payroll.dto.request.master.RecommendationRequest;
import com.jeevantech.payroll.dto.response.ApiResponse;
import com.jeevantech.payroll.dto.response.PagedResponse;
import com.jeevantech.payroll.dto.response.master.RecommendationResponse;
import com.jeevantech.payroll.service.master.MasterRecommendationService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/master/recommendation")
@RequiredArgsConstructor
@SecurityRequirement(name = "Bearer Authentication")
@Tag(name = "Master Recommendation", description = "Master Recommendation management APIs")
public class MasterRecommendationController {

    private final MasterRecommendationService service;

    @PostMapping
    @PreAuthorize("hasAuthority('PAYROLL_SETTINGS:CREATE')")
    @Operation(summary = "Create Recommendation")
    public ResponseEntity<ApiResponse<RecommendationResponse>> createRecommendation(@Valid @RequestBody RecommendationRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success("Recommendation created successfully", service.createRecommendation(request)));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAuthority('PAYROLL_SETTINGS:UPDATE')")
    @Operation(summary = "Update Recommendation")
    public ResponseEntity<ApiResponse<RecommendationResponse>> updateRecommendation(@PathVariable Integer id, @Valid @RequestBody RecommendationRequest request) {
        return ResponseEntity.ok(ApiResponse.success("Recommendation updated successfully", service.updateRecommendation(id, request)));
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('PAYROLL_SETTINGS:VIEW_ALL')")
    @Operation(summary = "Get Recommendation by ID")
    public ResponseEntity<ApiResponse<RecommendationResponse>> getRecommendationById(@PathVariable Integer id) {
        return ResponseEntity.ok(ApiResponse.success(service.getRecommendationById(id)));
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAuthority('PAYROLL_SETTINGS:DELETE')")
    @Operation(summary = "Delete Recommendation")
    public ResponseEntity<ApiResponse<Void>> deleteRecommendation(@PathVariable Integer id) {
        service.deleteRecommendation(id);
        return ResponseEntity.ok(ApiResponse.success("Recommendation deleted successfully", null));
    }

    @GetMapping("/search")
    @PreAuthorize("hasAuthority('PAYROLL_SETTINGS:VIEW_ALL')")
    @Operation(summary = "Search Recommendations")
    public ResponseEntity<ApiResponse<PagedResponse<RecommendationResponse>>> searchRecommendations(
            @RequestParam(required = false) String search,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size,
            @RequestParam(defaultValue = "name") String sortBy,
            @RequestParam(defaultValue = "asc") String sortDir) {
        int cappedSize = PaginationConfig.capSize(size);
        Sort sort = sortDir.equalsIgnoreCase("desc") ? Sort.by(sortBy).descending() : Sort.by(sortBy).ascending();
        Pageable pageable = PageRequest.of(page, cappedSize, sort);
        Page<RecommendationResponse> results = service.searchRecommendations(search, pageable);
        return ResponseEntity.ok(ApiResponse.success(PagedResponse.from(results)));
    }

    @GetMapping("/active")
    @Operation(summary = "Get all active Recommendations")
    public ResponseEntity<ApiResponse<List<RecommendationResponse>>> getActiveRecommendations() {
        return ResponseEntity.ok()
                .header("Cache-Control", "no-cache, no-store, must-revalidate")
                .header("Pragma", "no-cache")
                .header("Expires", "0")
                .body(ApiResponse.success(service.getActiveRecommendations()));
    }
}
