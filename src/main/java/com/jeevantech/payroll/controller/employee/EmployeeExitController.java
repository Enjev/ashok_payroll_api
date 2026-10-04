package com.jeevantech.payroll.controller.employee;

import com.jeevantech.payroll.dto.request.employee.ExitProcessRequest;
import com.jeevantech.payroll.dto.request.employee.ResignationApprovalRequest;
import com.jeevantech.payroll.dto.request.employee.ResignationWithdrawRequest;
import com.jeevantech.payroll.dto.response.ApiResponse;
import com.jeevantech.payroll.dto.response.employee.ResignationResponse;
import com.jeevantech.payroll.service.employee.EmployeeExitService;
import com.jeevantech.payroll.service.report.RelievingOrderReportService;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.Resource;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import java.time.LocalDate;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.stream.Collectors;
import org.springframework.security.core.Authentication;
import com.jeevantech.payroll.service.employee.EmployeeScopeResolver;

@Slf4j
@RestController
@RequestMapping("/api/v1/employees")
@RequiredArgsConstructor
@SecurityRequirement(name = "Bearer Authentication")
@Tag(name = "Employee Exit", description = "Employee exit process APIs")
public class EmployeeExitController {

    private final EmployeeExitService employeeExitService;
    private final RelievingOrderReportService relievingOrderReportService;
    private final EmployeeScopeResolver employeeScopeResolver;

    @PostMapping("/{empNo}/resignations")
    @PreAuthorize("hasAnyAuthority('EMPLOYEE:UPDATE', 'EXIT_PROCESS:UPDATE') or (hasAnyAuthority('EXIT_PROCESS:APPLY', 'EMPLOYEE:UPDATE_OWN') and @ownershipGuard.isSelf(authentication, #empNo))")
    @Operation(summary = "Initiate exit process", description = "Record the exit details for an employee")
    public ResponseEntity<ApiResponse<ResignationResponse>> initiateExitProcess(
            @Parameter(description = "Employee number", example = "EMP001") @PathVariable String empNo,
            @Validated @RequestBody ExitProcessRequest request) {
        
        ResignationResponse response = employeeExitService.initiateExitProcess(empNo, request);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success("Exit process initiated successfully", response));
    }

    @PutMapping("/resignations/{exitId}/approve")
    @PreAuthorize("hasAnyAuthority('EXIT_PROCESS:APPROVE', 'EMPLOYEE:APPROVE')")
    @Operation(summary = "Approve resignation", description = "Approve a pending resignation request")
    public ResponseEntity<ApiResponse<ResignationResponse>> approveResignation(
            @Parameter(description = "Exit Detail ID") @PathVariable Integer exitId,
            @Validated @RequestBody ResignationApprovalRequest request) {
        
        ResignationResponse response = employeeExitService.approveResignation(exitId, request);
        return ResponseEntity.ok(ApiResponse.success("Resignation approved successfully", response));
    }

    @PutMapping("/resignations/{exitId}/reject")
    @PreAuthorize("hasAnyAuthority('EXIT_PROCESS:APPROVE', 'EMPLOYEE:APPROVE')")
    @Operation(summary = "Reject resignation", description = "Reject a pending resignation request")
    public ResponseEntity<ApiResponse<ResignationResponse>> rejectResignation(
            @Parameter(description = "Exit Detail ID") @PathVariable Integer exitId,
            @Validated @RequestBody ResignationApprovalRequest request) {
        
        ResignationResponse response = employeeExitService.rejectResignation(exitId, request);
        return ResponseEntity.ok(ApiResponse.success("Resignation rejected", response));
    }

    @PutMapping("/resignations/{exitId}/withdraw")
    @PreAuthorize("hasAnyAuthority('EMPLOYEE:UPDATE', 'EXIT_PROCESS:UPDATE') or (hasAnyAuthority('EXIT_PROCESS:APPLY', 'EMPLOYEE:UPDATE_OWN') and @ownershipGuard.isSelf(authentication, @employeeExitService.empNoOfExit(#exitId)))")
    @Operation(summary = "Withdraw resignation", description = "Withdraw a pending resignation request")
    public ResponseEntity<ApiResponse<ResignationResponse>> withdrawResignation(
            @Parameter(description = "Exit Detail ID") @PathVariable Integer exitId,
            @Validated @RequestBody ResignationWithdrawRequest request) {
        
        ResignationResponse response = employeeExitService.withdrawResignation(exitId, request);
        return ResponseEntity.ok(ApiResponse.success("Resignation withdrawn successfully", response));
    }

    @GetMapping("/resignations/pending-approvals/{approverEmpNo}")
    @PreAuthorize("hasAnyAuthority('EXIT_PROCESS:APPROVE', 'EMPLOYEE:APPROVE')")
    @Operation(summary = "Get pending resignations", description = "Get all pending resignation approvals for a manager")
    public ResponseEntity<ApiResponse<List<ResignationResponse>>> getPendingResignations(
            @Parameter(description = "Approver Employee Number") @PathVariable String approverEmpNo) {
        
        List<ResignationResponse> resignations = employeeExitService.getPendingResignationsForApprover(approverEmpNo);
        return ResponseEntity.ok(ApiResponse.success(resignations));
    }

    @GetMapping("/{empNo}/resignations")
    @PreAuthorize("hasAnyAuthority('EMPLOYEE:VIEW_ALL', 'EXIT_PROCESS:VIEW_ALL') or (hasAnyAuthority('EMPLOYEE:VIEW_BRANCHWISE', 'EMPLOYEE:VIEW_DIVISIONWISE', 'EMPLOYEE:VIEW_DEPARTMENTWISE') and @employeeScopeResolver.canView(#empNo)) or (hasAnyAuthority('EMPLOYEE:VIEW_OWN', 'EXIT_PROCESS:VIEW_OWN') and @ownershipGuard.isSelf(authentication, #empNo))")
    @Operation(summary = "Get resignation history", description = "Get all resignations for an employee")
    public ResponseEntity<ApiResponse<List<ResignationResponse>>> getResignationHistory(
            @Parameter(description = "Employee Number") @PathVariable String empNo) {
        
        List<ResignationResponse> resignations = employeeExitService.getResignationsByEmployee(empNo);
        return ResponseEntity.ok(ApiResponse.success(resignations));
    }

    @GetMapping("/resignations/{exitId}")
    @PreAuthorize("hasAnyAuthority('EMPLOYEE:VIEW_ALL', 'EXIT_PROCESS:VIEW_ALL') or (hasAnyAuthority('EMPLOYEE:VIEW_BRANCHWISE', 'EMPLOYEE:VIEW_DIVISIONWISE', 'EMPLOYEE:VIEW_DEPARTMENTWISE') and @employeeScopeResolver.canView(@employeeExitService.empNoOfExit(#exitId))) or (hasAnyAuthority('EMPLOYEE:VIEW_OWN', 'EXIT_PROCESS:VIEW_OWN') and @ownershipGuard.isSelf(authentication, @employeeExitService.empNoOfExit(#exitId))) or hasAnyAuthority('EXIT_PROCESS:APPROVE', 'EMPLOYEE:APPROVE')")
    @Operation(summary = "Get resignation details", description = "Get details of a specific resignation")
    public ResponseEntity<ApiResponse<ResignationResponse>> getResignationDetails(
            @Parameter(description = "Exit Detail ID") @PathVariable Integer exitId) {
        
        ResignationResponse resignation = employeeExitService.getResignationDetails(exitId);
        return ResponseEntity.ok(ApiResponse.success(resignation));
    }

    @GetMapping("/{empNo}/relieving-order/download")
    @PreAuthorize("hasAnyAuthority('EMPLOYEE:VIEW_ALL', 'EXIT_PROCESS:VIEW_ALL') or (hasAnyAuthority('EMPLOYEE:VIEW_BRANCHWISE', 'EMPLOYEE:VIEW_DIVISIONWISE', 'EMPLOYEE:VIEW_DEPARTMENTWISE') and @employeeScopeResolver.canView(#empNo)) or (hasAnyAuthority('EMPLOYEE:VIEW_OWN', 'EXIT_PROCESS:VIEW_OWN') and @ownershipGuard.isSelf(authentication, #empNo))")
    @Operation(summary = "Download Relieving Order", description = "Download Relieving Order PDF for a resigned/inactive employee")
    public ResponseEntity<Resource> downloadRelievingOrder(
            @Parameter(description = "Employee Number") @PathVariable String empNo,
            @Parameter(description = "Certificate Apply Date (optional)")
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate applyDate,
            @Parameter(description = "Working Date / Relieving Date (optional)")
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate workingDate) {
        
        byte[] pdf = relievingOrderReportService.renderRelievingOrderPdf(empNo, applyDate, workingDate);
        String filename = relievingOrderReportService.filenameFor(empNo);

        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_PDF)
                .contentLength(pdf.length)
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename(filename).build().toString())
                .body(new ByteArrayResource(pdf));
    }

    @GetMapping("/resignations/status/{status}")
    @PreAuthorize("hasAnyAuthority('EMPLOYEE:VIEW_ALL', 'EXIT_PROCESS:VIEW_ALL') or (hasAnyAuthority('EMPLOYEE:VIEW_BRANCHWISE', 'EMPLOYEE:VIEW_DIVISIONWISE', 'EMPLOYEE:VIEW_DEPARTMENTWISE') and hasAnyAuthority('EXIT_PROCESS:APPROVE', 'EMPLOYEE:APPROVE'))")
    @Operation(summary = "Get resignations by status", description = "Get all resignations with a specific status. Scoped viewers only receive employees inside their scope.")
    public ResponseEntity<ApiResponse<List<ResignationResponse>>> getResignationsByStatus(
            @Parameter(description = "Status (PENDING_APPROVAL, APPROVED, REJECTED)") @PathVariable String status,
            Authentication authentication) {

        List<ResignationResponse> resignations = employeeExitService.getAllResignationsByStatus(status);
        boolean seesAll = authentication.getAuthorities().stream()
                .anyMatch(a -> "EMPLOYEE:VIEW_ALL".equals(a.getAuthority()) || "EXIT_PROCESS:VIEW_ALL".equals(a.getAuthority()));
        if (!seesAll) {
            resignations = resignations.stream()
                    .filter(r -> employeeScopeResolver.canView(r.getEmpNo()))
                    .collect(Collectors.toList());
        }
        return ResponseEntity.ok(ApiResponse.success(resignations));
    }
}
