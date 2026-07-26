package com.jeevantech.payroll.controller.salary;

import com.jeevantech.payroll.dto.response.ApiResponse;
import com.jeevantech.payroll.service.salary.SalaryItDeclarationService;
import com.jeevantech.payroll.util.IndianFinancialYear;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/salary/it-declaration")
@RequiredArgsConstructor
@SecurityRequirement(name = "Bearer Authentication")
@Tag(name = "IT Declaration", description = "Investment declarations")
public class SalaryItDeclarationController {

    private final SalaryItDeclarationService service;

    @GetMapping
    @Operation(summary = "Get declaration by employee and FY")
    public ResponseEntity<ApiResponse<Map<String, Object>>> get(
            @RequestParam String empNo,
            @RequestParam String fy) {
        IndianFinancialYear.validateFormat(fy);
        return ResponseEntity.ok(ApiResponse.success(service.get(empNo, fy)));
    }

    @GetMapping("/all")
    @Operation(summary = "Get all declarations by FY")
    public ResponseEntity<ApiResponse<List<Map<String, Object>>>> getAll(@RequestParam String fy) {
        IndianFinancialYear.validateFormat(fy);
        return ResponseEntity.ok(ApiResponse.success(service.listAll(fy)));
    }

    @PostMapping
    @Operation(summary = "Create draft declaration if missing")
    public ResponseEntity<ApiResponse<Map<String, Object>>> create(
            @RequestParam String empNo,
            @RequestParam String fy) {
        IndianFinancialYear.validateFormat(fy);
        return ResponseEntity.ok(ApiResponse.success("OK", service.createOrGetDraft(empNo, fy)));
    }

    @PutMapping("/{id}")
    @Operation(summary = "Update draft declaration")
    public ResponseEntity<ApiResponse<Map<String, Object>>> update(
            @PathVariable Long id,
            @RequestBody Map<String, Object> body) {
        return ResponseEntity.ok(ApiResponse.success("Updated", service.update(id, body)));
    }

    @PutMapping("/{id}/submit")
    @Operation(summary = "Submit declaration")
    public ResponseEntity<ApiResponse<Map<String, Object>>> submit(@PathVariable Long id) {
        return ResponseEntity.ok(ApiResponse.success(service.submit(id)));
    }

    @PutMapping("/{id}/approve")
    @Operation(summary = "Approve declaration")
    public ResponseEntity<ApiResponse<Map<String, Object>>> approve(@PathVariable Long id) {
        return ResponseEntity.ok(ApiResponse.success(service.approve(id)));
    }

    @PutMapping("/{id}/reject")
    @Operation(summary = "Reject declaration")
    public ResponseEntity<ApiResponse<Map<String, Object>>> reject(
            @PathVariable Long id,
            @RequestBody(required = false) Map<String, String> body) {
        String remarks = body != null ? body.get("remarks") : null;
        return ResponseEntity.ok(ApiResponse.success(service.reject(id, remarks)));
    }
}
