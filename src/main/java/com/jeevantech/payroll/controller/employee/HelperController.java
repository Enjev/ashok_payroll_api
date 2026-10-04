package com.jeevantech.payroll.controller.employee;

import com.jeevantech.payroll.config.PaginationConfig;
import com.jeevantech.payroll.dto.request.employee.HelperCertificateRequest;
import com.jeevantech.payroll.dto.response.ApiResponse;
import com.jeevantech.payroll.dto.response.PagedResponse;
import com.jeevantech.payroll.dto.response.employee.HelperCertificateResponse;
import com.jeevantech.payroll.dto.response.employee.HelperSummaryResponse;
import com.jeevantech.payroll.service.employee.HelperService;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.Map;

@Slf4j
@RestController
@RequestMapping("/api/v1/helpers")
@RequiredArgsConstructor
@SecurityRequirement(name = "Bearer Authentication")
@Tag(name = "Helper Module", description = "Management of minor employees (< 18 years old) and work certificates")
public class HelperController {

    private final HelperService helperService;

    @GetMapping
    @PreAuthorize("hasAuthority('HELPER:VIEW_ALL')")
    @Operation(summary = "Get list of minor employees (< 18 years old)",
               description = "Returns all employees under 18 years old based on DOB with certificate details.")
    public ResponseEntity<ApiResponse<?>> getUnder18Helpers(
            @Parameter(description = "Search term for employee name or employee number")
            @RequestParam(required = false) String searchTerm,

            @Parameter(description = "Filter by department ID")
            @RequestParam(required = false) Integer departmentId,

            @Parameter(description = "Filter by branch ID")
            @RequestParam(required = false) Integer branchId,

            @Parameter(description = "Filter by division ID")
            @RequestParam(required = false) Integer divisionId,

            @Parameter(description = "Filter by designation ID")
            @RequestParam(required = false) Integer designationId,

            @Parameter(description = "Filter by salary category ID")
            @RequestParam(required = false) Integer salaryCategoryId,

            @Parameter(description = "Filter by certificate status (Active, Inactive, Not Uploaded)")
            @RequestParam(required = false) String certificateStatus,

            @Parameter(description = "Filter by gender")
            @RequestParam(required = false) String gender,

            @Parameter(description = "Filter by accommodation ID")
            @RequestParam(required = false) Integer accommodationId,

            @Parameter(description = "Page number (0-based)")
            @RequestParam(required = false) Integer page,

            @Parameter(description = "Page size")
            @RequestParam(required = false) Integer size) {

        if (page != null || size != null) {
            int pageNum = page != null ? Math.max(0, page) : 0;
            int pageSize = size != null ? PaginationConfig.capSize(Math.max(1, size)) : 10;
            Page<HelperSummaryResponse> pagedHelpers = helperService.getUnder18HelpersPaged(
                    searchTerm, departmentId, branchId, divisionId, designationId, salaryCategoryId, certificateStatus, gender, accommodationId, PageRequest.of(pageNum, pageSize));
            return ResponseEntity.ok(ApiResponse.success("Helpers retrieved successfully", PagedResponse.from(pagedHelpers)));
        }

        List<HelperSummaryResponse> helpers = helperService.getUnder18Helpers(
                searchTerm, departmentId, branchId, divisionId, designationId, salaryCategoryId, certificateStatus, gender, accommodationId);

        return ResponseEntity.ok(ApiResponse.success("Helpers retrieved successfully", helpers));
    }

    @GetMapping("/{empNo}")
    @PreAuthorize("hasAuthority('HELPER:VIEW_ALL')")
    @Operation(summary = "Get helper details by employee number",
               description = "Retrieve helper employee and certificate details using emp_no.")
    public ResponseEntity<ApiResponse<HelperSummaryResponse>> getHelperByEmpNo(
            @PathVariable String empNo) {

        HelperSummaryResponse response = helperService.getHelperByEmpNo(empNo);
        return ResponseEntity.ok(ApiResponse.success(response));
    }

    @PostMapping("/{empNo}/certificate")
    @PreAuthorize("hasAnyAuthority('EMPLOYEE:CREATE', 'EMPLOYEE:UPDATE')")
    @Operation(summary = "Create or update work certificate",
               description = "Saves certificate details to emp_job_detail, automatically calculates expiry date and sets status to Active/Inactive.")
    public ResponseEntity<ApiResponse<HelperCertificateResponse>> saveCertificate(
            @PathVariable String empNo,
            @Valid @RequestBody HelperCertificateRequest request) {

        HelperCertificateResponse response = helperService.saveOrUpdateCertificate(empNo, request);
        return ResponseEntity.ok(ApiResponse.success("Certificate saved successfully", response));
    }

    @PutMapping("/{empNo}/certificate")
    @PreAuthorize("hasAuthority('EMPLOYEE:UPDATE')")
    @Operation(summary = "Update work certificate",
               description = "Updates certificate details in emp_job_detail.")
    public ResponseEntity<ApiResponse<HelperCertificateResponse>> updateCertificate(
            @PathVariable String empNo,
            @Valid @RequestBody HelperCertificateRequest request) {

        HelperCertificateResponse response = helperService.saveOrUpdateCertificate(empNo, request);
        return ResponseEntity.ok(ApiResponse.success("Certificate updated successfully", response));
    }

    @PostMapping(value = "/certificate/upload", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasAnyAuthority('EMPLOYEE:CREATE', 'EMPLOYEE:UPDATE', 'EMPLOYEE:UPLOAD', 'HELPER:CREATE', 'HELPER:UPDATE')")
    @Operation(summary = "Upload certificate file to AWS S3/MinIO bucket",
               description = "Uploads certificate document (PDF, PNG, JPG) to storage and returns file key and presigned URL.")
    public ResponseEntity<ApiResponse<Map<String, String>>> uploadCertificateFile(
            @RequestParam("file") MultipartFile file) {

        Map<String, String> response = helperService.uploadCertificateFile(file);
        return ResponseEntity.ok(ApiResponse.success("Certificate file uploaded successfully", response));
    }
}

