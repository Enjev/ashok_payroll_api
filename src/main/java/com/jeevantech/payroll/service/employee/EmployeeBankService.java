package com.jeevantech.payroll.service.employee;

import com.jeevantech.payroll.dto.request.employee.BankDetailDTO;
import com.jeevantech.payroll.dto.response.employee.BankResponse;
import com.jeevantech.payroll.entity.employee.EmpBankDetail;
import com.jeevantech.payroll.entity.employee.EmpMaster;
import com.jeevantech.payroll.entity.master.MasterBankBranch;
import com.jeevantech.payroll.mapper.master.BankMapper;
import com.jeevantech.payroll.repository.master.MasterBankBranchRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Service for managing employee bank account details.
 * Handles SALARY and REIMBURSEMENT account types with primary flag management.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class EmployeeBankService {

    private final MasterBankBranchRepository bankBranchRepository;
    private final BankMapper bankMapper;

    /**
     * Save or update bank details for an employee.
     * Supports multiple accounts (SALARY, REIMBURSEMENT) with primary flag.
     * Intelligently merges accounts: updates by account number, inserts new ones.
     */
    @Transactional
    public void saveBankDetails(EmpMaster employee, List<BankDetailDTO> dtos) {
        if (dtos == null || dtos.isEmpty()) {
            return;
        }

        // Load existing bank details from database for merging
        List<EmpBankDetail> dbBankDetails = employee.getBankDetails() != null
                ? new ArrayList<>(employee.getBankDetails())
                : new ArrayList<>();
        Map<String, EmpBankDetail> existingByAcNo = new HashMap<>();
        for (EmpBankDetail detail : dbBankDetails) {
            if (detail.getAcNo() != null) {
                existingByAcNo.put(detail.getAcNo(), detail);
            }
        }

        // Initialize list if null
        if (employee.getBankDetails() == null) {
            employee.setBankDetails(new ArrayList<>());
        }

        // Process incoming DTOs - merge intelligently by account number
        for (BankDetailDTO dto : dtos) {
            EmpBankDetail bankDetail = null;

            // If DTO has account number, try to find and update existing
            if (dto.getAcNo() != null) {
                bankDetail = existingByAcNo.get(dto.getAcNo());
                if (bankDetail != null) {
                    existingByAcNo.remove(dto.getAcNo());
                }
            }

            // If not found by acNo, check entity list
            if (bankDetail == null && dto.getAcNo() != null) {
                bankDetail = employee.getBankDetails().stream()
                        .filter(b -> dto.getAcNo().equals(b.getAcNo()))
                        .findFirst()
                        .orElse(null);
            }

            // If still not found, create new
            if (bankDetail == null) {
                bankDetail = EmpBankDetail.builder().employee(employee).build();
                employee.getBankDetails().add(bankDetail);
            }

            // Map DTO to entity
            mapDtoToEntity(dto, bankDetail);
        }

        // Remove orphaned bank details (those not in the incoming list)
        employee.getBankDetails().removeIf(b -> b.getAcNo() != null && existingByAcNo.containsKey(b.getAcNo()));

        // Ensure at least one account is marked as primary
        ensurePrimaryAccount(employee.getBankDetails());
    }

    /**
     * Map BankDetailDTO to EmpBankDetail entity.
     */
    private void mapDtoToEntity(BankDetailDTO dto, EmpBankDetail bankDetail) {
        // Resolve from registry ID if provided, ensuring all string labels are populated correctly
        if (dto.getBranchId() != null) {
            MasterBankBranch registryEntry = bankBranchRepository.findById(dto.getBranchId())
                    .orElse(null);
            if (registryEntry != null) {
                bankDetail.setBankId(registryEntry.getBank() != null ? registryEntry.getBank().getBankId() : null);
                bankDetail.setBranchName(registryEntry.getBranchName());
                bankDetail.setIfscCode(registryEntry.getIfscCode());
            }
        }

        // Apply DTO overrides if present (e.g. specialized bank IDs)
        if (dto.getBankId() != null) {
            bankDetail.setBankId(dto.getBankId());
        }
        if (dto.getBranchName() != null && !dto.getBranchName().trim().isEmpty()) {
            bankDetail.setBranchName(dto.getBranchName());
        }
        if (dto.getIfscCode() != null && !dto.getIfscCode().trim().isEmpty()) {
            bankDetail.setIfscCode(dto.getIfscCode());
        }

        if (dto.getNameInBank() != null) {
            bankDetail.setNameInBank(dto.getNameInBank());
        }
        if (dto.getAcNo() != null) {
            bankDetail.setAcNo(dto.getAcNo());
        }
        if (dto.getStatus() != null) {
            bankDetail.setStatus(dto.getStatus());
        } else if (bankDetail.getStatus() == null) {
            bankDetail.setStatus("Operative");
        }
        if (dto.getAccountType() != null) {
            bankDetail.setAccountType(dto.getAccountType());
        } else if (bankDetail.getAccountType() == null) {
            bankDetail.setAccountType("SALARY");
        }
        bankDetail.setIsPrimary(Boolean.TRUE.equals(dto.getIsPrimary()));
        if (dto.getPassbookImage() != null) {
            bankDetail.setPassbookImage(dto.getPassbookImage());
        }
    }

    /**
     * Ensure at least one account is marked as primary.
     */
    private void ensurePrimaryAccount(List<EmpBankDetail> bankDetails) {
        if (bankDetails == null || bankDetails.isEmpty()) {
            return;
        }

        boolean hasPrimary = bankDetails.stream()
                .anyMatch(b -> Boolean.TRUE.equals(b.getIsPrimary()));

        if (!hasPrimary) {
            // Mark the first SALARY account as primary, or first account if no SALARY
            EmpBankDetail primaryCandidate = bankDetails.stream()
                    .filter(b -> "SALARY".equals(b.getAccountType()))
                    .findFirst()
                    .orElse(bankDetails.get(0));
            primaryCandidate.setIsPrimary(true);
        }
    }

    /**
     * Build BankResponse list from entity list using MapStruct.
     */
    public List<BankResponse> buildBankResponses(List<EmpBankDetail> bankDetails) {
        if (bankDetails == null || bankDetails.isEmpty()) {
            return new ArrayList<>();
        }
        return bankMapper.toResponseList(bankDetails);
    }

    /**
     * Build a single BankResponse from entity using MapStruct.
     */
    public BankResponse buildBankResponse(EmpBankDetail bank) {
        if (bank == null) {
            return null;
        }
        return bankMapper.toResponse(bank);
    }
}
