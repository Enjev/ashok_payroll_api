package com.jeevantech.payroll.controller.attendance;

import com.jeevantech.payroll.dto.response.ApiResponse;
import com.jeevantech.payroll.dto.response.tams.ShiftRotationRunResponse;
import com.jeevantech.payroll.dto.response.tams.ShiftRotationStatusResponse;
import com.jeevantech.payroll.service.attendance.ShiftRotationService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;

@RestController
@RequestMapping("/api/v1/shifts/rotation")
@RequiredArgsConstructor
@SecurityRequirement(name = "Bearer Authentication")
@Tag(name = "Shift Rotation", description = "Rotate employees between shifts on a fixed weekday")
public class ShiftRotationController {

    private final ShiftRotationService shiftRotationService;

    @GetMapping("/status")
    @PreAuthorize("hasAuthority('SHIFT:VIEW_ALL')")
    @Operation(summary = "Rotation loop health",
               description = "Whether the pass-on chain closes over every rotational shift, and what "
                           + "is blocking it if not. Drives the banner on the shift list.")
    public ResponseEntity<ApiResponse<ShiftRotationStatusResponse>> status() {
        return ResponseEntity.ok(ApiResponse.success(shiftRotationService.getStatus()));
    }

    @GetMapping("/preview")
    @PreAuthorize("hasAuthority('SHIFT:VIEW_ALL')")
    @Operation(summary = "Preview a rotation",
               description = "Resolves the full move list for a date and writes nothing. Pass force=true "
                           + "to preview a date that is not the configured rotation weekday.")
    public ResponseEntity<ApiResponse<ShiftRotationRunResponse>> preview(
            @Parameter(description = "Date to resolve, defaults to today")
            @RequestParam(name = "asOf", required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate asOf,
            @Parameter(description = "Ignore the weekday check")
            @RequestParam(name = "force", defaultValue = "false") boolean force) {
        return ResponseEntity.ok(ApiResponse.success(
                shiftRotationService.runRotation(asOf, true, force, currentUser())));
    }

    @PostMapping("/run")
    @PreAuthorize("hasAuthority('SHIFT:CREATE')")
    @Operation(summary = "Run the rotation",
               description = "Closes each rotating employee's live roster row and opens a new one on the "
                           + "pass-on shift. Refuses to run at all unless the loop is valid, so a rotation "
                           + "is never half-applied. Safe to re-run: an employee already rotated for the "
                           + "date is skipped.")
    public ResponseEntity<ApiResponse<ShiftRotationRunResponse>> run(
            @Parameter(description = "First day on the new shift, defaults to today")
            @RequestParam(name = "asOf", required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate asOf,
            @Parameter(description = "Resolve and report without writing")
            @RequestParam(name = "dryRun", defaultValue = "false") boolean dryRun,
            @Parameter(description = "Ignore the weekday check")
            @RequestParam(name = "force", defaultValue = "false") boolean force) {
        ShiftRotationRunResponse result =
                shiftRotationService.runRotation(asOf, dryRun, force, currentUser());
        return ResponseEntity.ok(ApiResponse.success(result.getMessage(), result));
    }

    private String currentUser() {
        var auth = SecurityContextHolder.getContext().getAuthentication();
        return auth != null ? auth.getName() : "SYSTEM";
    }
}
