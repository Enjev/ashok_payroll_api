package com.jeevantech.payroll.controller.salary;

import com.jeevantech.payroll.dto.response.ApiResponse;
import com.jeevantech.payroll.service.salary.SalaryPoiService;
import com.jeevantech.payroll.util.IndianFinancialYear;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/salary/poi")
@RequiredArgsConstructor
@SecurityRequirement(name = "Bearer Authentication")
@Tag(name = "Proof of Investment", description = "POI uploads")
public class SalaryPoiController {

    private final SalaryPoiService poiService;

    @GetMapping
    @PreAuthorize("hasAnyAuthority('POI:VIEW_ALL', 'POI:UPLOAD', 'SALARY_ASSIGNMENT:VIEW_ALL', 'SALARY_ASSIGNMENT:UPDATE', 'SALARY_ASSIGNMENT:EDIT') or (hasAuthority('SALARY_ASSIGNMENT:VIEW_OWN') and @ownershipGuard.isSelf(authentication, #empNo))")
    @Operation(summary = "List POI for employee and FY")
    public ResponseEntity<ApiResponse<List<Map<String, Object>>>> list(
            @RequestParam String empNo,
            @RequestParam String fy) {
        IndianFinancialYear.validateFormat(fy);
        return ResponseEntity.ok(ApiResponse.success(poiService.list(empNo, fy)));
    }

    @GetMapping("/all")
    @PreAuthorize("hasAnyAuthority('POI:VIEW_ALL', 'POI:UPLOAD', 'SALARY_ASSIGNMENT:VIEW_ALL', 'SALARY_ASSIGNMENT:UPDATE', 'SALARY_ASSIGNMENT:EDIT')")
    @Operation(summary = "Get all POI by FY")
    public ResponseEntity<ApiResponse<List<Map<String, Object>>>> getAll(@RequestParam String fy) {
        IndianFinancialYear.validateFormat(fy);
        return ResponseEntity.ok(ApiResponse.success(poiService.listAll(fy)));
    }

    @PostMapping(consumes = "multipart/form-data")
    @PreAuthorize("hasAnyAuthority('SALARY_ASSIGNMENT:UPDATE', 'SALARY_ASSIGNMENT:EDIT') or (hasAuthority('POI:UPLOAD') and @ownershipGuard.isSelf(authentication, #empNo))")
    @Operation(summary = "Upload POI document")
    public ResponseEntity<ApiResponse<Map<String, Object>>> upload(
            @RequestParam String empNo,
            @RequestParam String fy,
            @RequestParam String section,
            @RequestParam(required = false) Integer docTypeLookupId,
            @RequestParam(required = false) Long declarationId,
            @RequestParam(required = false) BigDecimal amountClaimed,
            @RequestParam(required = false) String remarks,
            @RequestPart("file") MultipartFile file) throws IOException {
        IndianFinancialYear.validateFormat(fy);
        return ResponseEntity.ok(ApiResponse.success("Uploaded",
                poiService.upload(empNo, fy, section, docTypeLookupId, declarationId, amountClaimed, remarks, file)));
    }

    @PutMapping("/{id}/verify")
    @PreAuthorize("hasAnyAuthority('POI:APPROVE', 'SALARY_ASSIGNMENT:APPROVE')")
    @Operation(summary = "Verify POI")
    public ResponseEntity<ApiResponse<Map<String, Object>>> verify(@PathVariable Long id) {
        return ResponseEntity.ok(ApiResponse.success(poiService.verify(id)));
    }

    @PutMapping("/{id}/reject")
    @PreAuthorize("hasAnyAuthority('POI:APPROVE', 'SALARY_ASSIGNMENT:APPROVE')")
    @Operation(summary = "Reject POI")
    public ResponseEntity<ApiResponse<Map<String, Object>>> reject(
            @PathVariable Long id,
            @RequestBody(required = false) Map<String, String> body) {
        return ResponseEntity.ok(ApiResponse.success(poiService.reject(id, body != null ? body.get("remarks") : null)));
    }
}
