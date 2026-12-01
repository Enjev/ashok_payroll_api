package com.jeevantech.payroll.controller.attendance;

import com.jeevantech.payroll.config.PaginationConfig;
import com.jeevantech.payroll.dto.request.leave.EarnedLeaveFilterRequest;
import com.jeevantech.payroll.dto.request.leave.ElGrantRequest;
import com.jeevantech.payroll.dto.request.leave.ElOpeningRequest;
import com.jeevantech.payroll.dto.response.ApiResponse;
import com.jeevantech.payroll.dto.response.PagedResponse;
import com.jeevantech.payroll.dto.response.leave.ElLedgerRowResponse;
import com.jeevantech.payroll.dto.response.leave.ElOpeningImportResult;
import com.jeevantech.payroll.dto.response.leave.ElSummaryResponse;
import com.jeevantech.payroll.service.attendance.EarnedLeaveService;
import com.jeevantech.payroll.service.attendance.ElLedgerService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/v1/leave/earned-leave")
@RequiredArgsConstructor
@SecurityRequirement(name = "Bearer Authentication")
@Tag(name = "Earned Leave Management",
     description = "Earned Leave (EL): opening values, the monthly ledger and grants that appear on payslips. "
                 + "The ledger itself is posted when attendance is finalized and removed when it is reverted.")
public class EarnedLeaveController {

    private final EarnedLeaveService earnedLeaveService;

    @GetMapping
    @Operation(summary = "Paged EL position per employee, with filters")
    @PreAuthorize("hasAnyAuthority('EARNED_LEAVE:VIEW_ALL', 'LEAVE:VIEW_ALL', 'LEAVE:VIEW_OWN')")
    public ResponseEntity<ApiResponse<PagedResponse<ElSummaryResponse>>> getEarnedLeaves(
            @RequestParam(required = false) String payMonth,
            @RequestParam(required = false) String searchTerm,
            @RequestParam(required = false) Integer branchId,
            @RequestParam(required = false) Integer divisionId,
            @RequestParam(required = false) Integer departmentId,
            @RequestParam(required = false) Integer designationId,
            @RequestParam(required = false) Integer categoryId,
            @RequestParam(required = false) Integer salaryCategoryId,
            @RequestParam(required = false) String gender,
            @RequestParam(required = false) Integer accommodationId,
            @RequestParam(required = false) String eligibilityStatus,
            @RequestParam(defaultValue = "0") Integer page,
            @RequestParam(defaultValue = "10") Integer size) {

        Integer effectiveCatId = categoryId != null ? categoryId : salaryCategoryId;
        EarnedLeaveFilterRequest request = EarnedLeaveFilterRequest.builder()
                .payMonth(payMonth)
                .searchTerm(searchTerm)
                .branchId(branchId)
                .divisionId(divisionId)
                .departmentId(departmentId)
                .designationId(designationId)
                .categoryId(effectiveCatId)
                .salaryCategoryId(effectiveCatId)
                .gender(gender)
                .accommodationId(accommodationId)
                .eligibilityStatus(eligibilityStatus)
                .page(page)
                .size(PaginationConfig.capSize(size))
                .build();
        return ResponseEntity.ok(ApiResponse.success("Earned Leave records fetched successfully",
                earnedLeaveService.getPagedEarnedLeaves(request)));
    }

    @GetMapping("/ledger")
    @Operation(summary = "Month-by-month EL record for one employee")
    @PreAuthorize("hasAnyAuthority('EARNED_LEAVE:VIEW_ALL', 'LEAVE:VIEW_ALL', 'LEAVE:VIEW_OWN')")
    public ResponseEntity<ApiResponse<ElLedgerRowResponse.History>> getLedger(
            @Parameter(description = "Employee number", required = true) @RequestParam String empNo,
            @RequestParam(required = false) Integer year) {
        return ResponseEntity.ok(ApiResponse.success("Employee Earned Leave ledger fetched successfully",
                earnedLeaveService.getLedger(empNo, year)));
    }

    @PutMapping("/opening/{empNo}")
    @Operation(summary = "Set an employee's opening EL values (carried over from the old system)")
    @PreAuthorize("hasAuthority('EARNED_LEAVE:UPDATE')")
    public ResponseEntity<ApiResponse<ElSummaryResponse>> saveOpening(
            @PathVariable String empNo, @Valid @RequestBody ElOpeningRequest request) {
        return ResponseEntity.ok(ApiResponse.success("Opening EL values saved",
                earnedLeaveService.saveOpening(empNo, request)));
    }

    @PostMapping(value = "/opening/import", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @Operation(summary = "Bulk-import opening EL values from Excel",
               description = "Columns: EmpNo, AsOfMonth (YYYY-MM), OpeningWorkedDays, RemainingDays, OpeningELBalance. "
                           + "Rejected rows are listed in the response; valid rows are still imported.")
    @PreAuthorize("hasAuthority('EARNED_LEAVE:UPDATE')")
    public ResponseEntity<ApiResponse<ElOpeningImportResult>> importOpening(
            @RequestParam("file") MultipartFile file) {
        ElOpeningImportResult result = earnedLeaveService.importOpening(file);
        return ResponseEntity.ok(ApiResponse.success(
                result.getImported() + " opening record(s) imported, " + result.getFailed() + " rejected", result));
    }

    @GetMapping("/opening/template")
    @Operation(summary = "Excel template for the opening-values import")
    @PreAuthorize("hasAuthority('EARNED_LEAVE:UPDATE')")
    public ResponseEntity<byte[]> openingTemplate() {
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"el-opening-template.xlsx\"")
                .contentType(MediaType.parseMediaType(
                        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .body(earnedLeaveService.openingTemplate());
    }

    @PostMapping("/backfill")
    @Operation(summary = "Calculate EL from attendance that was already finalized",
               description = "For months finalized before the EL ledger existed. Reads FINALIZED monthly summaries "
                           + "from 'fromMonth' to 'toMonth' (YYYY-MM) and posts their ledger rows. Safe to repeat; "
                           + "never changes attendance or payroll.")
    @PreAuthorize("hasAuthority('EARNED_LEAVE:UPDATE')")
    public ResponseEntity<ApiResponse<ElLedgerService.BackfillResult>> backfill(
            @RequestParam String fromMonth, @RequestParam String toMonth) {
        ElLedgerService.BackfillResult result = earnedLeaveService.backfill(fromMonth, toMonth);
        return ResponseEntity.ok(ApiResponse.success(
                "EL calculated for " + result.employees() + " employee(s) from " + result.summaries()
                        + " finalized attendance record(s)", result));
    }

    @PostMapping("/encashment")
    @Operation(summary = "Grant EL to employees for a pay month (appears on that month's payslip)",
               description = "Leave 'days' empty to grant each employee's full available balance. "
                           + "Employees that cannot be granted are listed in the response; the rest still succeed.")
    @PreAuthorize("hasAuthority('EARNED_LEAVE:UPDATE')")
    public ResponseEntity<ApiResponse<EarnedLeaveService.ElGrantResult>> grant(
            @Valid @RequestBody ElGrantRequest request, Authentication auth) {
        EarnedLeaveService.ElGrantResult result =
                earnedLeaveService.grant(request, auth != null ? auth.getName() : "SYSTEM");
        // Partial success stays a success; a request where nobody could be granted is a failure, not "granted for 0".
        if (result.granted() == 0 && !result.errors().isEmpty()) {
            throw new com.jeevantech.payroll.exception.ValidationException(
                    "EL was not granted. " + String.join("; ", result.errors().stream().limit(5).toList())
                            + (result.errors().size() > 5 ? " (and " + (result.errors().size() - 5) + " more)" : ""));
        }
        return ResponseEntity.ok(ApiResponse.success(
                "EL granted for " + result.granted() + " employee(s)"
                        + (result.errors().isEmpty() ? "" : ", " + result.errors().size() + " not granted"),
                result));
    }

    @DeleteMapping("/encashment/{id}")
    @Operation(summary = "Cancel a pending EL grant")
    @PreAuthorize("hasAuthority('EARNED_LEAVE:UPDATE')")
    public ResponseEntity<ApiResponse<Void>> cancelGrant(@PathVariable Long id) {
        earnedLeaveService.cancelGrant(id);
        return ResponseEntity.ok(ApiResponse.success("EL grant cancelled", null));
    }
}
