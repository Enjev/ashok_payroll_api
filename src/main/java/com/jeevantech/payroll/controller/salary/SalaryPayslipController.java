package com.jeevantech.payroll.controller.salary;

import com.jeevantech.payroll.dto.response.ApiResponse;
import com.jeevantech.payroll.service.salary.SalaryPayslipService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/salary/payslips")
@RequiredArgsConstructor
@SecurityRequirement(name = "Bearer Authentication")
@Tag(name = "Payslips", description = "Manual payslip entry")
public class SalaryPayslipController {

    private final SalaryPayslipService payslipService;

    @GetMapping
    @PreAuthorize("hasAnyAuthority('PAYSLIP:VIEW_ALL', 'PAYSLIP:VIEW_OWN')")
    @Operation(summary = "List payslips")
    public ResponseEntity<ApiResponse<Map<String, Object>>> list(
            @RequestParam(required = false) String empNo,
            @RequestParam(required = false) String month,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        var p = payslipService.list(empNo, month, PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "payMonth")));
        Map<String, Object> body = new HashMap<>();
        body.put("content", p.getContent());
        body.put("totalElements", p.getTotalElements());
        return ResponseEntity.ok(ApiResponse.success(body));
    }

    @GetMapping("/{empNo}/{month}")
    @PreAuthorize("hasAnyAuthority('PAYSLIP:VIEW_ALL', 'PAYSLIP:VIEW_OWN')")
    @Operation(summary = "Get payslip")
    public ResponseEntity<ApiResponse<Map<String, Object>>> one(
            @PathVariable String empNo,
            @PathVariable String month) {
        return ResponseEntity.ok(ApiResponse.success(payslipService.get(empNo, month)));
    }

    @PostMapping
    @PreAuthorize("hasAuthority('PAYSLIP:VIEW_ALL')")
    @Operation(summary = "Create payslip (manual)")
    public ResponseEntity<ApiResponse<Map<String, Object>>> create(@RequestBody Map<String, Object> body) {
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> lines = (List<Map<String, Object>>) body.get("lines");
        @SuppressWarnings("unchecked")
        Map<String, Object> header = (Map<String, Object>) body.get("header");
        return ResponseEntity.ok(ApiResponse.success("Created",
                payslipService.createManual(
                        (String) body.get("empNo"),
                        (String) body.get("payMonth"),
                        header != null ? header : Map.of(),
                        lines != null ? lines : List.of())));
    }

    @PutMapping("/{id}/publish")
    @PreAuthorize("hasAuthority('PAYSLIP:VIEW_ALL')")
    @Operation(summary = "Publish payslip")
    public ResponseEntity<ApiResponse<Map<String, Object>>> publish(@PathVariable Long id) {
        return ResponseEntity.ok(ApiResponse.success(payslipService.publish(id)));
    }
}
