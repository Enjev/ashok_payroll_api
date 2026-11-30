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
import java.util.LinkedHashMap;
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
     * Save bank details for an employee. The incoming list is the full, final set of accounts.
     *
     * <p>Rules that keep the table clean (the old merge broke each of them):
     * <ul>
     *   <li>An account is identified by its trimmed account number. A DTO with no account number
     *       (a draft save) reuses an existing number-less row instead of inserting another one,
     *       and a completely blank DTO is ignored.</li>
     *   <li>The same account number twice in one request, or twice already in the database,
     *       collapses to one row.</li>
     *   <li>Any existing row that is not in the incoming list is removed, number-less rows included.</li>
     *   <li>Exactly one account is primary, whatever flags the payload carries.</li>
     * </ul>
     */
    @Transactional
    public void saveBankDetails(EmpMaster employee, List<BankDetailDTO> dtos) {
        if (dtos == null || dtos.isEmpty()) {
            return;
        }
        if (employee.getBankDetails() == null) {
            employee.setBankDetails(new ArrayList<>());
        }

        // Existing rows by account number (first row wins) and the number-less ones in order.
        Map<String, EmpBankDetail> existingByAcNo = new LinkedHashMap<>();
        List<EmpBankDetail> existingNoAcNo = new ArrayList<>();
        List<EmpBankDetail> duplicateRows = new ArrayList<>();
        for (EmpBankDetail detail : employee.getBankDetails()) {
            String acNo = normalizeAcNo(detail.getAcNo());
            if (acNo == null) {
                existingNoAcNo.add(detail);
            } else if (existingByAcNo.putIfAbsent(acNo, detail) != null) {
                duplicateRows.add(detail);
            }
        }

        // Rows that survive this save, in payload order, with the DTO that drives each one.
        Map<EmpBankDetail, BankDetailDTO> kept = new LinkedHashMap<>();
        Map<String, EmpBankDetail> keptByAcNo = new HashMap<>();
        int noAcNoUsed = 0;
        for (BankDetailDTO dto : dtos) {
            String acNo = normalizeAcNo(dto.getAcNo());
            if (acNo == null && isBlank(dto)) {
                continue;
            }
            EmpBankDetail target;
            if (acNo != null) {
                target = keptByAcNo.get(acNo);               // repeated in this very request
                if (target == null) {
                    target = existingByAcNo.get(acNo);
                }
            } else {
                target = noAcNoUsed < existingNoAcNo.size() ? existingNoAcNo.get(noAcNoUsed++) : null;
            }
            if (target == null) {
                target = EmpBankDetail.builder().employee(employee).build();
                employee.getBankDetails().add(target);
            }
            mapDtoToEntity(dto, target);
            if (acNo != null) {
                target.setAcNo(acNo);
                keptByAcNo.put(acNo, target);
            }
            kept.put(target, dto);
        }

        // Everything not kept goes: accounts the user removed, number-less leftovers, duplicates.
        employee.getBankDetails().removeIf(b -> !kept.containsKey(b));

        enforceSinglePrimary(new ArrayList<>(kept.keySet()));
    }

    private static String normalizeAcNo(String acNo) {
        if (acNo == null) return null;
        String t = acNo.trim();
        return t.isEmpty() ? null : t;
    }

    /**
     * A DTO with no account number and no account-holder name is an empty form row, even when a
     * branch or IFSC is pre-filled. Persisting it created the number-less rows seen on employee 13341.
     */
    private static boolean isBlank(BankDetailDTO d) {
        return d.getNameInBank() == null || d.getNameInBank().isBlank();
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
     * Exactly one primary account. The first account flagged primary (payload order) keeps it, but an
     * In-operative one cannot be primary; with no valid flag the first Operative SALARY account, then
     * the first Operative one, then the first account is promoted.
     */
    private void enforceSinglePrimary(List<EmpBankDetail> accounts) {
        if (accounts == null || accounts.isEmpty()) {
            return;
        }
        EmpBankDetail primary = accounts.stream()
                .filter(b -> Boolean.TRUE.equals(b.getIsPrimary()) && !"In-operative".equals(b.getStatus()))
                .findFirst()
                .orElseGet(() -> accounts.stream()
                        .filter(b -> !"In-operative".equals(b.getStatus()) && "SALARY".equals(b.getAccountType()))
                        .findFirst()
                        .orElseGet(() -> accounts.stream()
                                .filter(b -> !"In-operative".equals(b.getStatus()))
                                .findFirst()
                                .orElse(accounts.get(0))));
        for (EmpBankDetail b : accounts) {
            b.setIsPrimary(b == primary);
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
