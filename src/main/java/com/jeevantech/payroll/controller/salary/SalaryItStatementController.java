package com.jeevantech.payroll.controller.salary;

import com.jeevantech.payroll.dto.response.ApiResponse;
import com.jeevantech.payroll.service.salary.SalaryItStatementService;
import com.jeevantech.payroll.util.IndianFinancialYear;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;
import org.springframework.security.access.prepost.PreAuthorize;

@RestController
@RequestMapping("/api/v1/salary/it-statement")
@RequiredArgsConstructor
@SecurityRequirement(name = "Bearer Authentication")
@PreAuthorize("hasAuthority('IT_STATEMENT:VIEW_ALL')")
@Tag(name = "IT Statement", description = "Tax statement (computation deferred)")
public class SalaryItStatementController {

    private final SalaryItStatementService service;

    @GetMapping
    @Operation(summary = "IT computation summary (declaration-based)")
    public ResponseEntity<ApiResponse<Map<String, Object>>> get(
            @RequestParam String empNo,
            @RequestParam String fy) {
        IndianFinancialYear.validateFormat(fy);
        return ResponseEntity.ok(ApiResponse.success(service.statement(empNo, fy)));
    }

    @GetMapping("/pdf")
    @Operation(summary = "Form 16 PDF (deferred)")
    public ResponseEntity<ApiResponse<Map<String, String>>> pdf(
            @RequestParam String empNo,
            @RequestParam String fy) {
        IndianFinancialYear.validateFormat(fy);
        return ResponseEntity.ok(ApiResponse.success(Map.of(
                "message", "Form 16 PDF generation deferred (see SALARY_IMPLEMENTATION.md).",
                "empNo", empNo,
                "fy", fy)));
    }

    @GetMapping("/summary")
    @Operation(summary = "Bulk admin view placeholder")
    public ResponseEntity<ApiResponse<Map<String, String>>> summary(@RequestParam String fy) {
        IndianFinancialYear.validateFormat(fy);
        return ResponseEntity.ok(ApiResponse.success(Map.of("message", "Bulk IT summary not implemented in this phase.")));
    }
}
