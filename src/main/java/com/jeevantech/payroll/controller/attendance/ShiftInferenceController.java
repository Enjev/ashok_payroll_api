package com.jeevantech.payroll.controller.attendance;

import com.jeevantech.payroll.dto.response.ApiResponse;
import com.jeevantech.payroll.dto.response.tams.ShiftInferenceComparisonResponse;
import com.jeevantech.payroll.service.attendance.ShiftInferenceComparisonService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;

/**
 * Shadow reporting for the shift-inference change.
 *
 * <p>The engine still takes each day's shift from the roster. This endpoint replays a date range
 * through the punch matcher and reports what would be different, so the cutover can be argued from
 * the mill's own history rather than from an opinion about how often people swap shifts.
 *
 * <p>Read-only by construction: the comparison writes nothing and holds a read-only transaction.
 */
@RestController
@RequestMapping("/api/v1/attendance/shift-inference")
@RequiredArgsConstructor
@SecurityRequirement(name = "Bearer Authentication")
@Tag(name = "Shift Inference (shadow)",
     description = "What would change if a day's shift were derived from its punches instead of the roster")
public class ShiftInferenceController {

    private final ShiftInferenceComparisonService comparisonService;

    @GetMapping("/compare")
    @PreAuthorize("hasAuthority('ATTENDANCE_REGISTER:VIEW_ALL')")
    @Operation(summary = "Compare roster-measured days against punch-inferred shifts",
               description = "Replays every punched day in the range through the matcher and returns "
                       + "the divergence, the movement in expected minutes, the late/early flags that "
                       + "would appear or disappear, and a sample of affected days. Writes nothing.")
    public ResponseEntity<ApiResponse<ShiftInferenceComparisonResponse>> compare(
            @Parameter(description = "Start date (inclusive)") @RequestParam
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fromDate,
            @Parameter(description = "End date (inclusive)") @RequestParam
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate toDate) {

        if (toDate.isBefore(fromDate)) {
            throw new com.jeevantech.payroll.exception.ValidationException("toDate must not be before fromDate");
        }
        ShiftInferenceComparisonResponse result = comparisonService.compare(fromDate, toDate);
        return ResponseEntity.ok(ApiResponse.success("Shift inference comparison generated", result));
    }
}
