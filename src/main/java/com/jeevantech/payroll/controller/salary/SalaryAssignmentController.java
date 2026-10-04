package com.jeevantech.payroll.controller.salary;

import com.jeevantech.payroll.config.PaginationConfig;
import com.jeevantech.payroll.dto.request.salary.SalaryAssignmentCreateRequest;
import com.jeevantech.payroll.dto.request.salary.SalaryAssignmentUpdateRequest;
import com.jeevantech.payroll.dto.request.salary.SalaryAssignmentRejectRequest;
import com.jeevantech.payroll.dto.response.ApiResponse;
import com.jeevantech.payroll.dto.response.salary.SalaryAssignmentResponse;
import com.jeevantech.payroll.service.report.SalaryCertificateReportService;
import com.jeevantech.payroll.service.salary.SalaryAssignmentService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.Resource;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/salary/assignment")
@RequiredArgsConstructor
@SecurityRequirement(name = "Bearer Authentication")
@Tag(name = "Salary Assignment", description = "Canonical salary records")
public class SalaryAssignmentController {

    private final SalaryAssignmentService assignmentService;
    private final SalaryCertificateReportService salaryCertificateReportService;

    @GetMapping
    @PreAuthorize("hasAuthority('SALARY_ASSIGNMENT:VIEW_ALL') or (hasAuthority('SALARY_ASSIGNMENT:VIEW_OWN') and @ownershipGuard.isSelf(authentication, #empNo))")
    @Operation(summary = "List assignments")
    public ResponseEntity<ApiResponse<Map<String, Object>>> list(
            @RequestParam(required = false) String empNo,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) Long branchId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        Page<SalaryAssignmentResponse> p = assignmentService.list(empNo, status, branchId,
                PageRequest.of(page, PaginationConfig.capSize(size), Sort.by(Sort.Direction.DESC, "effectiveDate")));
        Map<String, Object> body = new HashMap<>();
        body.put("content", p.getContent());
        body.put("totalElements", p.getTotalElements());
        body.put("totalPages", p.getTotalPages());
        body.put("currentPage", p.getNumber());
        return ResponseEntity.ok(ApiResponse.success(body));
    }

    @GetMapping("/{empNo}/current")
    @PreAuthorize("hasAuthority('SALARY_ASSIGNMENT:VIEW_ALL') or (hasAuthority('SALARY_ASSIGNMENT:VIEW_OWN') and @ownershipGuard.isSelf(authentication, #empNo))")
    @Operation(summary = "Current active assignment â€” returns null data if no assignment exists")
    public ResponseEntity<ApiResponse<SalaryAssignmentResponse>> current(@PathVariable String empNo) {
        SalaryAssignmentResponse response = assignmentService.getCurrent(empNo).orElse(null);
        return ResponseEntity.ok(ApiResponse.success(response));
    }

    @GetMapping("/{empNo}/history")
    @PreAuthorize("hasAuthority('SALARY_ASSIGNMENT:VIEW_ALL') or (hasAuthority('SALARY_ASSIGNMENT:VIEW_OWN') and @ownershipGuard.isSelf(authentication, #empNo))")
    @Operation(summary = "Assignment history")
    public ResponseEntity<ApiResponse<List<SalaryAssignmentResponse>>> history(@PathVariable String empNo) {
        return ResponseEntity.ok(ApiResponse.success(assignmentService.history(empNo)));
    }

    @GetMapping("/{empNo}/audit")
    @PreAuthorize("hasAnyAuthority('SALARY_ASSIGNMENT:VIEW_ALL', 'SALARY_AUDIT:VIEW_ALL') or (hasAuthority('SALARY_ASSIGNMENT:VIEW_OWN') and @ownershipGuard.isSelf(authentication, #empNo))")
    @Operation(summary = "Audit logs for assignment")
    public ResponseEntity<ApiResponse<List<Map<String, Object>>>> getAuditHistory(@PathVariable String empNo) {
        return ResponseEntity.ok(ApiResponse.success(assignmentService.getAuditHistory(empNo)));
    }

    @GetMapping("/{empNo}/salary-certificate/download")
    @PreAuthorize("hasAuthority('SALARY_ASSIGNMENT:VIEW_ALL') or (hasAuthority('SALARY_ASSIGNMENT:VIEW_OWN') and @ownershipGuard.isSelf(authentication, #empNo))")
    @Operation(summary = "Download employee salary certificate as PDF")
    public ResponseEntity<Resource> downloadSalaryCertificate(@PathVariable String empNo) {
        byte[] pdfBytes = salaryCertificateReportService.generateSalaryCertificatePdf(empNo);
        ByteArrayResource resource = new ByteArrayResource(pdfBytes);
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_PDF)
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"Salary_Certificate_" + empNo + ".pdf\"")
                .body(resource);
    }

    @PostMapping
    @PreAuthorize("hasAnyAuthority('SALARY_ASSIGNMENT:CREATE', 'SALARY_INCREMENT:CREATE')")
    @Operation(summary = "Create assignment")
    public ResponseEntity<ApiResponse<SalaryAssignmentResponse>> create(
            @Valid @RequestBody SalaryAssignmentCreateRequest request) {
        return ResponseEntity.ok(ApiResponse.success("Created", assignmentService.create(request)));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAnyAuthority('SALARY_ASSIGNMENT:UPDATE')")
    @Operation(summary = "Update open assignment")
    public ResponseEntity<ApiResponse<SalaryAssignmentResponse>> update(
            @PathVariable Long id,
            @Valid @RequestBody SalaryAssignmentUpdateRequest request) {
        return ResponseEntity.ok(ApiResponse.success("Updated", assignmentService.update(id, request)));
    }

    @PutMapping("/{id}/approve")
    @PreAuthorize("hasAuthority('SALARY_ASSIGNMENT:APPROVE')")
    @Operation(summary = "Approve assignment")
    public ResponseEntity<ApiResponse<SalaryAssignmentResponse>> approve(@PathVariable Long id) {
        return ResponseEntity.ok(ApiResponse.success("Approved", assignmentService.approve(id)));
    }

    @PutMapping("/{id}/reject")
    @PreAuthorize("hasAuthority('SALARY_ASSIGNMENT:APPROVE')")
    @Operation(summary = "Reject assignment")
    public ResponseEntity<ApiResponse<SalaryAssignmentResponse>> reject(
            @PathVariable Long id,
            @Valid @RequestBody SalaryAssignmentRejectRequest request) {
        return ResponseEntity.ok(ApiResponse.success("Rejected", assignmentService.reject(id, request)));
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAuthority('SALARY_ASSIGNMENT:DELETE')")
    @Operation(summary = "Delete open assignment")
    public ResponseEntity<ApiResponse<Void>> delete(@PathVariable Long id) {
        assignmentService.delete(id);
        return ResponseEntity.ok(ApiResponse.success("Deleted", null));
    }
}
