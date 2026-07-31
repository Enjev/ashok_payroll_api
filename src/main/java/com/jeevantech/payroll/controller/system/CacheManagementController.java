package com.jeevantech.payroll.controller.system;

import com.jeevantech.payroll.dto.response.ApiResponse;
import com.jeevantech.payroll.service.system.CacheManagementService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.Collection;
import java.util.Map;

/**
 * Controller for cache management operations.
 * Provides endpoints for manual cache invalidation and monitoring.
 */
@RestController
@RequestMapping("/api/admin/cache")
@RequiredArgsConstructor
@Tag(name = "Cache Management", description = "Admin endpoints for cache management")
public class CacheManagementController {

    private final CacheManagementService cacheManagementService;

    @GetMapping("/names")
    @PreAuthorize("hasAuthority('PAYROLL_SETTINGS:VIEW_ALL')")
    @Operation(summary = "Get all cache names", description = "Returns list of all configured cache names")
    public ResponseEntity<ApiResponse<Collection<String>>> getCacheNames() {
        Collection<String> cacheNames = cacheManagementService.getCacheNames();
        return ResponseEntity.ok(ApiResponse.success("Cache names retrieved", cacheNames));
    }

    @GetMapping("/stats")
    @PreAuthorize("hasAuthority('PAYROLL_SETTINGS:VIEW_ALL')")
    @Operation(summary = "Get cache statistics", description = "Returns statistics for all caches including hit rate, size, etc.")
    public ResponseEntity<ApiResponse<Map<String, Object>>> getCacheStats() {
        Map<String, Object> stats = cacheManagementService.getCacheStats();
        return ResponseEntity.ok(ApiResponse.success("Cache statistics retrieved", stats));
    }

    @PostMapping("/invalidate/all")
    @PreAuthorize("hasAuthority('PAYROLL_SETTINGS:VIEW_ALL')")
    @Operation(summary = "Invalidate all caches", description = "Clears all application caches. Use with caution.")
    public ResponseEntity<ApiResponse<Void>> invalidateAllCaches() {
        cacheManagementService.invalidateAllCaches();
        return ResponseEntity.ok(ApiResponse.success("All caches invalidated", null));
    }

    @PostMapping("/invalidate/{cacheName}")
    @PreAuthorize("hasAuthority('PAYROLL_SETTINGS:VIEW_ALL')")
    @Operation(summary = "Invalidate specific cache", description = "Clears a specific cache by name")
    public ResponseEntity<ApiResponse<Void>> invalidateCache(@PathVariable String cacheName) {
        boolean success = cacheManagementService.invalidateCache(cacheName);
        if (success) {
            return ResponseEntity.ok(ApiResponse.success("Cache '" + cacheName + "' invalidated", null));
        } else {
            return ResponseEntity.badRequest()
                    .body(ApiResponse.error("Cache '" + cacheName + "' not found"));
        }
    }

    @PostMapping("/refresh/lookups")
    @PreAuthorize("hasAuthority('PAYROLL_SETTINGS:VIEW_ALL')")
    @Operation(summary = "Refresh lookup caches", description = "Invalidates and refreshes all lookup-related caches")
    public ResponseEntity<ApiResponse<Void>> refreshLookupCaches() {
        cacheManagementService.evictLookupCaches();
        return ResponseEntity.ok(ApiResponse.success("Lookup caches refreshed", null));
    }

    @PostMapping("/refresh/master-data")
    @PreAuthorize("hasAuthority('PAYROLL_SETTINGS:VIEW_ALL')")
    @Operation(summary = "Refresh all master data caches", 
               description = "Invalidates all master data caches (companies, branches, shifts, etc.)")
    public ResponseEntity<ApiResponse<Void>> refreshMasterDataCaches() {
        cacheManagementService.evictCompanyCaches();
        cacheManagementService.evictBranchCaches();
        cacheManagementService.evictShiftCaches();
        cacheManagementService.evictLeaveTypeCaches();
        cacheManagementService.evictHolidayCaches();
        cacheManagementService.evictGeoTreeCaches();
        cacheManagementService.evictEduTreeCaches();
        cacheManagementService.evictBankBranchCaches();
        return ResponseEntity.ok(ApiResponse.success("All master data caches refreshed", null));
    }
}

