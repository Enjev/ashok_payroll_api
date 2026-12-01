package com.jeevantech.payroll.controller.process;

import com.jeevantech.payroll.dto.response.ApiResponse;
import com.jeevantech.payroll.service.process.EmployeeMonthService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/api/v1/payroll/employee-month")
@RequiredArgsConstructor
@SecurityRequirement(name = "Bearer Authentication")
@Tag(name = "Employee month", description = "Everything about one employee for one pay month")
public class EmployeeMonthController {

    private final EmployeeMonthService service;

    @GetMapping("/{empNo}/{payMonth}")
    @PreAuthorize("hasAuthority('PAYROLL_RUN:VIEW_ALL')")
    @Operation(summary = "Attendance, overtime, allowances and deductions, EL, payroll, payslip, bonus and payments for one employee and month")
    public ResponseEntity<ApiResponse<Map<String, Object>>> view(@PathVariable String empNo, @PathVariable String payMonth) {
        return ResponseEntity.ok(ApiResponse.success(service.view(empNo.trim(), payMonth.trim())));
    }
}
