package com.jeevantech.payroll.controller.master;

import com.jeevantech.payroll.config.PaginationConfig;
import com.jeevantech.payroll.dto.request.master.CompanyBankAccountRequest;
import com.jeevantech.payroll.dto.response.ApiResponse;
import com.jeevantech.payroll.dto.response.master.CompanyBankAccountResponse;
import com.jeevantech.payroll.service.master.MasterCompanyBankAccountService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/master/company-bank-account")
@RequiredArgsConstructor
@SecurityRequirement(name = "Bearer Authentication")
@Tag(name = "Master Company Bank Account Management", description = "APIs for managing company bank accounts")
public class MasterCompanyBankAccountController {

    private final MasterCompanyBankAccountService bankAccountService;

    @PostMapping
    @PreAuthorize("hasAuthority('PAYROLL_SETTINGS:CREATE')")
    @Operation(summary = "Create company bank account", description = "Create a new bank account for a company")
    public ResponseEntity<ApiResponse<CompanyBankAccountResponse>> createBankAccount(
            @Valid @RequestBody CompanyBankAccountRequest request) {
        CompanyBankAccountResponse bankAccount = bankAccountService.createBankAccount(request);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success("Bank account created successfully", bankAccount));
    }

    @PutMapping("/{bankAccountId}")
    @PreAuthorize("hasAuthority('PAYROLL_SETTINGS:UPDATE')")
    @Operation(summary = "Update company bank account", description = "Update an existing bank account")
    public ResponseEntity<ApiResponse<CompanyBankAccountResponse>> updateBankAccount(
            @Parameter(description = "Bank Account ID") @PathVariable("bankAccountId") Integer bankAccountId,
            @Valid @RequestBody CompanyBankAccountRequest request) {
        CompanyBankAccountResponse bankAccount = bankAccountService.updateBankAccount(bankAccountId, request);
        return ResponseEntity.ok(ApiResponse.success("Bank account updated successfully", bankAccount));
    }

    @GetMapping("/{bankAccountId}")
    @PreAuthorize("hasAuthority('PAYROLL_SETTINGS:VIEW_ALL')")
    @Operation(summary = "Get bank account by ID", description = "Retrieve a company bank account by its ID")
    public ResponseEntity<ApiResponse<CompanyBankAccountResponse>> getBankAccountById(
            @Parameter(description = "Bank Account ID") @PathVariable("bankAccountId") Integer bankAccountId) {
        CompanyBankAccountResponse bankAccount = bankAccountService.getBankAccountById(bankAccountId);
        return ResponseEntity.ok(ApiResponse.success(bankAccount));
    }

    @GetMapping("/company/{companyId}")
    @PreAuthorize("hasAuthority('PAYROLL_SETTINGS:VIEW_ALL')")
    @Operation(summary = "Get bank accounts by company", description = "Retrieve all bank accounts for a specific company")
    public ResponseEntity<ApiResponse<List<CompanyBankAccountResponse>>> getBankAccountsByCompany(
            @Parameter(description = "Company ID") @PathVariable("companyId") Integer companyId) {
        List<CompanyBankAccountResponse> bankAccounts = bankAccountService.getBankAccountsByCompany(companyId);
        return ResponseEntity.ok(ApiResponse.success(bankAccounts));
    }

    // Dropdown/reference source: any authenticated user (used by salary payment
    // distribution dialogs, not only the control page).
    @GetMapping("/company/{companyId}/active")
    @Operation(summary = "Get active bank accounts by company", description = "Retrieve active bank accounts for a specific company")
    public ResponseEntity<ApiResponse<List<CompanyBankAccountResponse>>> getActiveBankAccountsByCompany(
            @Parameter(description = "Company ID") @PathVariable("companyId") Integer companyId) {
        List<CompanyBankAccountResponse> bankAccounts = bankAccountService.getActiveBankAccountsByCompany(companyId);
        return ResponseEntity.ok(ApiResponse.success(bankAccounts));
    }

    @GetMapping("/company/{companyId}/search")
    @PreAuthorize("hasAuthority('PAYROLL_SETTINGS:VIEW_ALL')")
    @Operation(summary = "Search bank accounts for company", description = "Search company bank accounts with pagination")
    public ResponseEntity<ApiResponse<Map<String, Object>>> searchBankAccounts(
            @Parameter(description = "Company ID") @PathVariable("companyId") Integer companyId,
            @Parameter(description = "Search term") @RequestParam(value = "searchTerm", required = false) String searchTerm,
            @Parameter(description = "Page number (0-based)") @RequestParam(defaultValue = "0") int page,
            @Parameter(description = "Page size") @RequestParam(defaultValue = "10") int size,
            @Parameter(description = "Sort field") @RequestParam(defaultValue = "bankAccountId") String sortBy,
            @Parameter(description = "Sort direction (asc/desc)") @RequestParam(defaultValue = "desc") String sortDir) {

        Sort sort = sortDir.equalsIgnoreCase("desc")
                ? Sort.by(sortBy).descending()
                : Sort.by(sortBy).ascending();

        Pageable pageable = PageRequest.of(page, PaginationConfig.capSize(size), sort);
        Page<CompanyBankAccountResponse> results = bankAccountService.searchBankAccounts(companyId, searchTerm, pageable);

        Map<String, Object> response = new HashMap<>();
        response.put("content", results.getContent());
        response.put("totalElements", results.getTotalElements());
        response.put("totalPages", results.getTotalPages());
        response.put("currentPage", results.getNumber());
        response.put("pageSize", results.getSize());

        return ResponseEntity.ok(ApiResponse.success(response));
    }

    @PatchMapping("/{bankAccountId}/status")
    @PreAuthorize("hasAuthority('PAYROLL_SETTINGS:UPDATE')")
    @Operation(summary = "Update bank account status", description = "Activate or deactivate a company bank account")
    public ResponseEntity<ApiResponse<CompanyBankAccountResponse>> updateStatus(
            @Parameter(description = "Bank Account ID") @PathVariable("bankAccountId") Integer bankAccountId,
            @Parameter(description = "Active status") @RequestParam("isActive") Boolean isActive) {
        CompanyBankAccountResponse bankAccount = bankAccountService.updateStatus(bankAccountId, isActive);
        return ResponseEntity.ok(ApiResponse.success("Bank account status updated successfully", bankAccount));
    }

    @DeleteMapping("/{bankAccountId}")
    @PreAuthorize("hasAuthority('PAYROLL_SETTINGS:DELETE')")
    @Operation(summary = "Delete bank account", description = "Delete a company bank account")
    public ResponseEntity<ApiResponse<Void>> deleteBankAccount(
            @Parameter(description = "Bank Account ID") @PathVariable("bankAccountId") Integer bankAccountId) {
        bankAccountService.deleteBankAccount(bankAccountId);
        return ResponseEntity.ok(ApiResponse.success("Bank account deleted successfully", null));
    }
}