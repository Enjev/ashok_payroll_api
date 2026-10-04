package com.jeevantech.payroll.controller.salary;

import com.jeevantech.payroll.dto.response.ApiResponse;
import com.jeevantech.payroll.service.salary.SalaryYtdService;
import com.jeevantech.payroll.util.IndianFinancialYear;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/v1/salary/ytd")
@RequiredArgsConstructor
@SecurityRequirement(name = "Bearer Authentication")
@Tag(name = "YTD Reports", description = "Year-to-date from payslips")
public class SalaryYtdController {

    private final SalaryYtdService ytdService;

    @GetMapping
    @PreAuthorize("hasAuthority('SALARY_ASSIGNMENT:VIEW_ALL') or (hasAuthority('PAYSLIP:VIEW_OWN') and @ownershipGuard.isSelf(authentication, #empNo))")
    @Operation(summary = "YTD statement")
    public ResponseEntity<ApiResponse<Map<String, Object>>> ytd(
            @RequestParam String empNo,
            @RequestParam String fy) {
        IndianFinancialYear.validateFormat(fy);
        return ResponseEntity.ok(ApiResponse.success(ytdService.ytdForEmployee(empNo, fy)));
    }

    @GetMapping("/pf")
    @PreAuthorize("hasAuthority('SALARY_ASSIGNMENT:VIEW_ALL') or (hasAuthority('PAYSLIP:VIEW_OWN') and @ownershipGuard.isSelf(authentication, #empNo))")
    @Operation(summary = "PF YTD")
    public ResponseEntity<ApiResponse<Map<String, Object>>> pf(
            @RequestParam String empNo,
            @RequestParam String fy) {
        IndianFinancialYear.validateFormat(fy);
        return ResponseEntity.ok(ApiResponse.success(ytdService.pfYtd(empNo, fy)));
    }

    @GetMapping("/export")
    @PreAuthorize("hasAuthority('SALARY_ASSIGNMENT:VIEW_ALL') or (hasAuthority('PAYSLIP:VIEW_OWN') and @ownershipGuard.isSelf(authentication, #empNo))")
    @Operation(summary = "Export placeholder (deferred binary export)")
    public ResponseEntity<ApiResponse<Map<String, String>>> export(
            @RequestParam String empNo,
            @RequestParam String fy,
            @RequestParam(defaultValue = "xlsx") String format) {
        IndianFinancialYear.validateFormat(fy);
        return ResponseEntity.ok(ApiResponse.success(Map.of(
                "message", "Export format " + format + " is deferred; use GET /ytd for JSON aggregates.",
                "empNo", empNo,
                "fy", fy)));
    }

    @GetMapping("/summary")
    @PreAuthorize("hasAuthority('SALARY_ASSIGNMENT:VIEW_ALL')")
    @Operation(summary = "Admin summary placeholder")
    public ResponseEntity<ApiResponse<Map<String, String>>> summary(@RequestParam String fy) {
        IndianFinancialYear.validateFormat(fy);
        return ResponseEntity.ok(ApiResponse.success(
                Map.of("message", "All-employee YTD summary not implemented in this phase; use per-employee /ytd.")));
    }
}
