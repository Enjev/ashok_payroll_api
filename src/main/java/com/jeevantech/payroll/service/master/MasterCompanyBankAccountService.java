package com.jeevantech.payroll.service.master;

import com.jeevantech.payroll.dto.request.master.CompanyBankAccountRequest;
import com.jeevantech.payroll.dto.response.master.CompanyBankAccountResponse;
import com.jeevantech.payroll.entity.master.MasterCompany;
import com.jeevantech.payroll.entity.master.MasterCompanyBankAccount;
import com.jeevantech.payroll.exception.DuplicateResourceException;
import com.jeevantech.payroll.exception.ResourceNotFoundException;
import com.jeevantech.payroll.repository.master.MasterCompanyBankAccountRepository;
import com.jeevantech.payroll.repository.master.MasterCompanyRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class MasterCompanyBankAccountService {

    private final MasterCompanyBankAccountRepository bankAccountRepository;
    private final MasterCompanyRepository companyRepository;

    @Transactional
    public CompanyBankAccountResponse createBankAccount(CompanyBankAccountRequest request) {
        log.info("Creating new bank account for company ID: {}, account number: {}",
                request.getCompanyId(), request.getAccountNumber());

        MasterCompany company = companyRepository.findById(request.getCompanyId())
                .orElseThrow(() -> new ResourceNotFoundException("Company", "companyId", request.getCompanyId()));

        if (bankAccountRepository.existsByCompanyCompanyIdAndAccountNumber(
                request.getCompanyId(), request.getAccountNumber().trim())) {
            throw new DuplicateResourceException("BankAccount", "accountNumber", request.getAccountNumber());
        }

        boolean active = request.getIsActive() != null ? request.getIsActive()
                : (request.getStatus() == null || "Active".equalsIgnoreCase(request.getStatus()));
        String statusText = request.getStatus() != null && !request.getStatus().trim().isEmpty()
                ? request.getStatus()
                : (active ? "Active" : "Inactive");

        MasterCompanyBankAccount bankAccount = MasterCompanyBankAccount.builder()
                .company(company)
                .bankName(request.getBankName().trim())
                .ifscCode(request.getIfscCode().trim().toUpperCase())
                .accountNumber(request.getAccountNumber().trim())
                .accountType(request.getAccountType().trim())
                .accountPurpose(request.getAccountPurpose().trim())
                .city(request.getCity().trim())
                .status(statusText)
                .isActive(active)
                .build();

        bankAccount = bankAccountRepository.save(bankAccount);
        log.info("Bank account created successfully with ID: {}", bankAccount.getBankAccountId());
        return mapToResponse(bankAccount);
    }

    @Transactional
    public CompanyBankAccountResponse updateBankAccount(Integer bankAccountId, CompanyBankAccountRequest request) {
        log.info("Updating bank account with ID: {}", bankAccountId);

        MasterCompanyBankAccount bankAccount = bankAccountRepository.findByIdWithCompany(bankAccountId)
                .orElseThrow(() -> new ResourceNotFoundException("BankAccount", "bankAccountId", bankAccountId));

        Integer targetCompanyId = request.getCompanyId() != null ? request.getCompanyId() : bankAccount.getCompany().getCompanyId();
        if (bankAccountRepository.existsByCompanyCompanyIdAndAccountNumberAndBankAccountIdNot(
                targetCompanyId, request.getAccountNumber().trim(), bankAccountId)) {
            throw new DuplicateResourceException("BankAccount", "accountNumber", request.getAccountNumber());
        }

        if (request.getCompanyId() != null && !request.getCompanyId().equals(bankAccount.getCompany().getCompanyId())) {
            MasterCompany company = companyRepository.findById(request.getCompanyId())
                    .orElseThrow(() -> new ResourceNotFoundException("Company", "companyId", request.getCompanyId()));
            bankAccount.setCompany(company);
        }

        boolean active = request.getIsActive() != null ? request.getIsActive()
                : (request.getStatus() != null ? "Active".equalsIgnoreCase(request.getStatus()) : bankAccount.getIsActive());
        String statusText = request.getStatus() != null && !request.getStatus().trim().isEmpty()
                ? request.getStatus()
                : (active ? "Active" : "Inactive");

        bankAccount.setBankName(request.getBankName().trim());
        bankAccount.setIfscCode(request.getIfscCode().trim().toUpperCase());
        bankAccount.setAccountNumber(request.getAccountNumber().trim());
        bankAccount.setAccountType(request.getAccountType().trim());
        bankAccount.setAccountPurpose(request.getAccountPurpose().trim());
        bankAccount.setCity(request.getCity().trim());
        bankAccount.setStatus(statusText);
        bankAccount.setIsActive(active);

        bankAccount = bankAccountRepository.save(bankAccount);
        log.info("Bank account updated successfully with ID: {}", bankAccount.getBankAccountId());
        return mapToResponse(bankAccount);
    }

    @Transactional(readOnly = true)
    public CompanyBankAccountResponse getBankAccountById(Integer bankAccountId) {
        MasterCompanyBankAccount bankAccount = bankAccountRepository.findByIdWithCompany(bankAccountId)
                .orElseThrow(() -> new ResourceNotFoundException("BankAccount", "bankAccountId", bankAccountId));
        return mapToResponse(bankAccount);
    }

    @Transactional(readOnly = true)
    public List<CompanyBankAccountResponse> getBankAccountsByCompany(Integer companyId) {
        return bankAccountRepository.findByCompanyIdWithCompany(companyId).stream()
                .map(this::mapToResponse)
                .collect(Collectors.toList());
    }

    @Transactional(readOnly = true)
    public List<CompanyBankAccountResponse> getActiveBankAccountsByCompany(Integer companyId) {
        return bankAccountRepository.findActiveByCompanyIdWithCompany(companyId).stream()
                .map(this::mapToResponse)
                .collect(Collectors.toList());
    }

    @Transactional(readOnly = true)
    public Page<CompanyBankAccountResponse> searchBankAccounts(Integer companyId, String searchTerm, Pageable pageable) {
        String normalizedSearch = (searchTerm != null && !searchTerm.trim().isEmpty()) ? searchTerm.trim() : null;
        Page<MasterCompanyBankAccount> results = bankAccountRepository.searchByCompany(companyId, normalizedSearch, pageable);
        return results.map(this::mapToResponse);
    }

    @Transactional
    public CompanyBankAccountResponse updateStatus(Integer bankAccountId, Boolean isActive) {
        MasterCompanyBankAccount bankAccount = bankAccountRepository.findByIdWithCompany(bankAccountId)
                .orElseThrow(() -> new ResourceNotFoundException("BankAccount", "bankAccountId", bankAccountId));

        bankAccount.setIsActive(isActive);
        bankAccount.setStatus(Boolean.TRUE.equals(isActive) ? "Active" : "Inactive");
        bankAccount = bankAccountRepository.save(bankAccount);
        log.info("Bank account ID: {} status updated to: {}", bankAccountId, isActive);
        return mapToResponse(bankAccount);
    }

    @Transactional
    public void deleteBankAccount(Integer bankAccountId) {
        MasterCompanyBankAccount bankAccount = bankAccountRepository.findById(bankAccountId)
                .orElseThrow(() -> new ResourceNotFoundException("BankAccount", "bankAccountId", bankAccountId));
        bankAccountRepository.delete(bankAccount);
        log.info("Bank account ID: {} deleted successfully", bankAccountId);
    }

    private CompanyBankAccountResponse mapToResponse(MasterCompanyBankAccount bankAccount) {
        return CompanyBankAccountResponse.builder()
                .bankAccountId(bankAccount.getBankAccountId())
                .companyId(bankAccount.getCompany() != null ? bankAccount.getCompany().getCompanyId() : null)
                .companyCode(bankAccount.getCompany() != null ? bankAccount.getCompany().getCompanyCode() : null)
                .companyName(bankAccount.getCompany() != null ? bankAccount.getCompany().getCompanyName() : null)
                .bankName(bankAccount.getBankName())
                .ifscCode(bankAccount.getIfscCode())
                .accountNumber(bankAccount.getAccountNumber())
                .accountType(bankAccount.getAccountType())
                .accountPurpose(bankAccount.getAccountPurpose())
                .city(bankAccount.getCity())
                .status(bankAccount.getStatus())
                .isActive(bankAccount.getIsActive())
                .createdBy(bankAccount.getCreatedBy())
                .createdDateTime(bankAccount.getCreatedDateTime())
                .updatedBy(bankAccount.getUpdatedBy())
                .updatedDateTime(bankAccount.getUpdatedDateTime())
                .build();
    }
}