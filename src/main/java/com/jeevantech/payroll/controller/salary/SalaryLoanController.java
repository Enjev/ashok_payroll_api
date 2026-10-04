package com.jeevantech.payroll.controller.salary;

import com.jeevantech.payroll.config.PaginationConfig;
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
        
        org.springframework.security.core.Authentication auth = org.springframework.security.core.context.SecurityContextHolder.getContext().getAuthentication();
        boolean hasGlobalView = auth.getAuthorities().stream().anyMatch(a -> a.getAuthority().equals("LOAN:VIEW_ALL") || a.getAuthority().equals("LOAN:CREATE"));
        if (!hasGlobalView) {
            if (auth.getPrincipal() instanceof com.jeevantech.payroll.security.UserPrincipal) {
                empNo = ((com.jeevantech.payroll.security.UserPrincipal) auth.getPrincipal()).getEmpNo();
            } else {
                throw new org.springframework.security.access.AccessDeniedException("Missing principal");
            }
        }
        
        var p = loanService.list(empNo, status, PageRequest.of(page, PaginationConfig.capSize(size), Sort.by(Sort.Direction.DESC, "id")));
        Map<String, Object> body = new HashMap<>();
        body.put("content", p.getContent());
        body.put("totalElements", p.getTotalElements());
        return ResponseEntity.ok(ApiResponse.success(body));
    }

    @PostMapping
    @PreAuthorize("hasAuthority('LOAN:CREATE')")
    @Operation(summary = "Create loan and repayment schedule")
    public ResponseEntity<ApiResponse<Map<String, Object>>> create(@jakarta.validation.Valid @RequestBody com.jeevantech.payroll.dto.request.salary.LoanCreateRequest body) {
        return ResponseEntity.ok(ApiResponse.success("Created", loanService.create(
                body.getEmpNo(),
                body.getLoanTypeLookupId(),
                body.getBranchId(),
                body.getPrincipal(),
                body.getSanctionedDate(),
                body.getTotalInstallments(),
                body.getEmiAmount(),
                body.getInterestRate(),
                body.getRemarks(),
                body.getFirstPayMonth())));
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAnyAuthority('LOAN:VIEW_ALL', 'LOAN:CREATE') or (hasAuthority('LOAN:VIEW_OWN') and @ownershipGuard.isSelf(authentication, @empLoanRepository.findById(#id).orElse(null)?.employee?.empNo))")
    @Operation(summary = "Get loan details")
    public ResponseEntity<ApiResponse<Map<String, Object>>> get(@PathVariable Long id) {
        return ResponseEntity.ok(ApiResponse.success(loanService.get(id)));
    }

    @GetMapping("/{id}/schedule")
    @PreAuthorize("hasAnyAuthority('LOAN:VIEW_ALL', 'LOAN:CREATE') or (hasAuthority('LOAN:VIEW_OWN') and @ownershipGuard.isSelf(authentication, @empLoanRepository.findById(#id).orElse(null)?.employee?.empNo))")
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
            @jakarta.validation.Valid @RequestBody com.jeevantech.payroll.dto.request.salary.ManualRepaymentRequest body) {
        return ResponseEntity.ok(ApiResponse.success(loanService.recordManualRepayment(
                id, 
                body.getPaymentType(), 
                body.getAmount(), 
                body.getPartPaymentStrategy(), 
                body.getRemarks(),
                body.getPaymentDate())));
    }
}
