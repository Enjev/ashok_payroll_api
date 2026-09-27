package com.jeevantech.payroll.controller.attendance;

import com.jeevantech.payroll.dto.request.tams.ManualAttendanceRequest;
import com.jeevantech.payroll.dto.request.tams.ManualPunchActionDTO;
import com.jeevantech.payroll.dto.response.ApiResponse;
import com.jeevantech.payroll.dto.response.PagedResponse;
import com.jeevantech.payroll.dto.response.tams.ManualPunchRequestResponse;
import com.jeevantech.payroll.dto.response.tams.ManualPunchSummaryResponse;
import com.jeevantech.payroll.security.SecurityUtils;
import com.jeevantech.payroll.service.attendance.ManualPunchApprovalService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;
import java.util.Set;

@RestController
@RequestMapping("/api/v1/attendance/manual-punch-requests")
@RequiredArgsConstructor
@SecurityRequirement(name = "Bearer Authentication")
@Tag(name = "Manual Punch Approval API", description = "Manual punch-in entries wait for approval before they become attendance")
public class ManualPunchApprovalController {

    private static final Set<String> SORTABLE = Set.of("createdDateTime", "attendDate", "requestedAt", "status");

    private final ManualPunchApprovalService approvalService;

    /**
     * The acting user, from the security context and never from the request body, so nobody can
     * approve in another person's name.
     */
    static String currentActor(Authentication authentication) {
        return SecurityUtils.currentEmpNo()
                .orElseGet(() -> authentication != null ? authentication.getName() : "SYSTEM");
    }

    @PostMapping
    @PreAuthorize("hasAnyAuthority('MANUAL_PUNCH:CREATE', 'ATTENDANCE:ADMIN')")
    @Operation(summary = "Raise a manual punch-in request", description = "Stored as PENDING; it becomes attendance only once approved")
    public ResponseEntity<ApiResponse<ManualPunchRequestResponse>> create(
            @Valid @RequestBody ManualAttendanceRequest request, Authentication authentication) {
        ManualPunchRequestResponse created = approvalService.createRequest(request, currentActor(authentication));
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success("Manual punch submitted for approval", created));
    }

    @PostMapping("/{id}/action")
    @PreAuthorize("hasAuthority('MANUAL_PUNCH:APPROVE')")
    @Operation(summary = "Approve or reject a manual punch-in request", description = "Approving applies the entry as attendance")
    public ResponseEntity<ApiResponse<ManualPunchRequestResponse>> action(
            @PathVariable Long id, @Valid @RequestBody ManualPunchActionDTO action, Authentication authentication) {
        ManualPunchRequestResponse updated = approvalService.processAction(id, action, currentActor(authentication));
        String message = "APPROVED".equals(updated.getStatus())
                ? "Manual punch approved and recorded as attendance"
                : "Manual punch request " + updated.getStatus().toLowerCase();
        return ResponseEntity.ok(ApiResponse.success(message, updated));
    }

    @PostMapping("/{id}/cancel")
    @PreAuthorize("hasAnyAuthority('MANUAL_PUNCH:CREATE', 'ATTENDANCE:ADMIN')")
    @Operation(summary = "Withdraw a pending manual punch-in request")
    public ResponseEntity<ApiResponse<ManualPunchRequestResponse>> cancel(
            @PathVariable Long id, Authentication authentication) {
        ManualPunchRequestResponse updated = approvalService.cancelRequest(id, currentActor(authentication));
        return ResponseEntity.ok(ApiResponse.success("Manual punch request cancelled", updated));
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAnyAuthority('MANUAL_PUNCH:VIEW', 'MANUAL_PUNCH:APPROVE', 'ATTENDANCE:ADMIN')")
    @Operation(summary = "Get a manual punch-in request", description = "Before/after values and who requested, approved or rejected it")
    public ResponseEntity<ApiResponse<ManualPunchRequestResponse>> getById(@PathVariable Long id) {
        return ResponseEntity.ok(ApiResponse.success(approvalService.getById(id)));
    }

    @GetMapping("/employee/{empNo}")
    @PreAuthorize("hasAnyAuthority('MANUAL_PUNCH:VIEW', 'MANUAL_PUNCH:APPROVE', 'ATTENDANCE:ADMIN')")
    @Operation(summary = "Requests raised for one employee on one day")
    public ResponseEntity<ApiResponse<List<ManualPunchRequestResponse>>> getForEmployeeAndDate(
            @PathVariable String empNo,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return ResponseEntity.ok(ApiResponse.success(approvalService.getForEmployeeAndDate(empNo, date)));
    }

    @GetMapping("/search")
    @PreAuthorize("hasAnyAuthority('MANUAL_PUNCH:VIEW', 'MANUAL_PUNCH:APPROVE', 'ATTENDANCE:ADMIN')")
    @Operation(summary = "Search manual punch-in requests", description = "status: PENDING, APPROVED, REJECTED, CANCELLED, or DECIDED (approved + rejected)")
    public ResponseEntity<ApiResponse<PagedResponse<ManualPunchRequestResponse>>> search(
            @RequestParam(required = false) String search,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String empNo,
            @RequestParam(required = false) Integer branchId,
            @RequestParam(required = false) Integer departmentId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fromDate,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate toDate,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size,
            @RequestParam(defaultValue = "createdDateTime") String sortBy,
            @RequestParam(defaultValue = "desc") String sortDir) {
        String sortField = SORTABLE.contains(sortBy) ? sortBy : "createdDateTime";
        Sort sort = "asc".equalsIgnoreCase(sortDir) ? Sort.by(sortField).ascending() : Sort.by(sortField).descending();
        Page<ManualPunchRequestResponse> results = approvalService.search(
                search, status, empNo, branchId, departmentId, fromDate, toDate,
                PageRequest.of(page, Math.min(Math.max(size, 1), 100), sort));
        return ResponseEntity.ok(ApiResponse.success(PagedResponse.from(results)));
    }

    @GetMapping("/summary")
    @PreAuthorize("hasAnyAuthority('MANUAL_PUNCH:VIEW', 'MANUAL_PUNCH:APPROVE', 'ATTENDANCE:ADMIN')")
    @Operation(summary = "Counts for the approval KPI cards")
    public ResponseEntity<ApiResponse<ManualPunchSummaryResponse>> summary() {
        return ResponseEntity.ok(ApiResponse.success(approvalService.getSummary()));
    }
}
