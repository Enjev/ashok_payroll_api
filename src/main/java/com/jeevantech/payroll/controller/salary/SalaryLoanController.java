package com.jeevantech.payroll.controller.salary;

import com.jeevantech.payroll.dto.response.ApiResponse;
import com.jeevantech.payroll.service.salary.SalaryLoanService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/salary/loans")
@RequiredArgsConstructor
@SecurityRequirement(name = "Bearer Authentication")
@Tag(name = "Salary Loans", description = "Employee loans and repayment schedule")
public class SalaryLoanController {

    private final SalaryLoanService loanService;

    @GetMapping
    @PreAuthorize("hasAnyAuthority('LOAN:VIEW_ALL', 'LOAN:VIEW_OWN', 'LOAN:CREATE')")
    @Operation(summary = "List loans")
    public ResponseEntity<ApiResponse<Map<String, Object>>> list(
            @RequestParam(required = false) String empNo,
            @RequestParam(required = false) String status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        var p = loanService.list(empNo, status, PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "id")));
        Map<String, Object> body = new HashMap<>();
        body.put("content", p.getContent());
        body.put("totalElements", p.getTotalElements());
        return ResponseEntity.ok(ApiResponse.success(body));
    }

    @PostMapping
    @PreAuthorize("hasAuthority('LOAN:CREATE')")
    @Operation(summary = "Create loan and repayment schedule")
    public ResponseEntity<ApiResponse<Map<String, Object>>> create(@RequestBody Map<String, Object> body) {
        BigDecimal ir = body.get("interestRate") != null ? new BigDecimal(body.get("interestRate").toString()) : null;
        Integer branchId = body.get("branchId") != null ? Integer.parseInt(body.get("branchId").toString()) : null;
        return ResponseEntity.ok(ApiResponse.success("Created", loanService.create(
                (String) body.get("empNo"),
                Integer.parseInt(body.get("loanTypeLookupId").toString()),
                branchId,
                new BigDecimal(body.get("principal").toString()),
                LocalDate.parse(body.get("sanctionedDate").toString()),
                Integer.parseInt(body.get("totalInstallments").toString()),
                new BigDecimal(body.get("emiAmount").toString()),
                ir,
                body.get("remarks") != null ? body.get("remarks").toString() : null,
                body.get("firstPayMonth") != null ? body.get("firstPayMonth").toString() : null)));
    }

    @GetMapping("/{id}/schedule")
    @PreAuthorize("hasAnyAuthority('LOAN:VIEW_ALL', 'LOAN:VIEW_OWN', 'LOAN:CREATE')")
    @Operation(summary = "Repayment schedule")
    public ResponseEntity<ApiResponse<List<Map<String, Object>>>> schedule(@PathVariable Long id) {
        return ResponseEntity.ok(ApiResponse.success(loanService.schedule(id)));
    }

    @PutMapping("/{id}/close")
    @PreAuthorize("hasAuthority('LOAN:CREATE')")
    @Operation(summary = "Close loan")
    public ResponseEntity<ApiResponse<Map<String, Object>>> close(@PathVariable Long id) {
        return ResponseEntity.ok(ApiResponse.success(loanService.closeLoan(id)));
    }

    @PutMapping("/{id}/manual-repayment")
    @PreAuthorize("hasAuthority('LOAN:CREATE')")
    @Operation(summary = "Record a manual repayment")
    public ResponseEntity<ApiResponse<Map<String, Object>>> manualRepayment(
            @PathVariable Long id,
            @RequestBody Map<String, Object> body) {
        String type = body.get("paymentType") != null ? body.get("paymentType").toString() : null;
        BigDecimal amount = body.get("amount") != null ? new BigDecimal(body.get("amount").toString()) : null;
        String strategy = body.get("partPaymentStrategy") != null ? body.get("partPaymentStrategy").toString() : null;
        String remarks = body.get("remarks") != null ? body.get("remarks").toString() : null;
        
        return ResponseEntity.ok(ApiResponse.success(loanService.recordManualRepayment(id, type, amount, strategy, remarks)));
    }
}
