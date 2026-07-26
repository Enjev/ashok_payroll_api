package com.jeevantech.payroll.service.master;

import com.jeevantech.payroll.dto.request.master.BankRequest;
import com.jeevantech.payroll.dto.response.master.BankResponse;
import com.jeevantech.payroll.entity.master.MasterBank;
import com.jeevantech.payroll.exception.DuplicateResourceException;
import com.jeevantech.payroll.exception.ResourceNotFoundException;
import com.jeevantech.payroll.exception.ValidationException;
import com.jeevantech.payroll.repository.master.MasterBankRepository;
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
public class BankService {

    private final MasterBankRepository bankRepository;

    @Transactional
    public BankResponse createBank(BankRequest request) {
        log.info("Creating new bank: {}", request.getBankName());

        // Check for duplicate bank name
        if (bankRepository.existsByBankNameIgnoreCase(request.getBankName().trim())) {
            throw new DuplicateResourceException("Bank", "bankName", request.getBankName());
        }

        MasterBank bank = MasterBank.builder()
                .bankName(request.getBankName().trim())
                .bankCode(request.getBankCode() != null ? request.getBankCode().trim() : null)
                .isActive(request.getIsActive() != null ? request.getIsActive() : true)
                .build();

        bank = bankRepository.save(bank);
        log.info("Bank created successfully with ID: {}", bank.getBankId());
        
        return mapToResponse(bank, 0L);
    }

    @Transactional
    public BankResponse updateBank(Integer bankId, BankRequest request) {
        log.info("Updating bank with ID: {}", bankId);

        MasterBank bank = bankRepository.findById(bankId)
                .orElseThrow(() -> new ResourceNotFoundException("Bank", "bankId", bankId));

        // Check for duplicate name if name is being changed
        if (!bank.getBankName().equalsIgnoreCase(request.getBankName().trim())) {
            if (bankRepository.existsByBankNameIgnoreCase(request.getBankName().trim())) {
                throw new DuplicateResourceException("Bank", "bankName", request.getBankName());
            }
        }

        bank.setBankName(request.getBankName().trim());
        bank.setBankCode(request.getBankCode() != null ? request.getBankCode().trim() : null);
        
        if (request.getIsActive() != null) {
            bank.setIsActive(request.getIsActive());
        }

        bank = bankRepository.save(bank);
        log.info("Bank updated successfully: {}", bank.getBankId());
        
        Long branchCount = bankRepository.countBranchesByBankId(bankId);
        return mapToResponse(bank, branchCount);
    }

    @Transactional(readOnly = true)
    public BankResponse getBankById(Integer bankId) {
        MasterBank bank = bankRepository.findById(bankId)
                .orElseThrow(() -> new ResourceNotFoundException("Bank", "bankId", bankId));
        
        Long branchCount = bankRepository.countBranchesByBankId(bankId);
        return mapToResponse(bank, branchCount);
    }

    @Transactional(readOnly = true)
    public List<BankResponse> getAllActiveBanks() {
        return bankRepository.findAllActive().stream()
                .map(bank -> {
                    Long branchCount = bankRepository.countBranchesByBankId(bank.getBankId());
                    return mapToResponse(bank, branchCount);
                })
                .collect(Collectors.toList());
    }

    @Transactional(readOnly = true)
    public Page<BankResponse> searchBanks(String searchTerm, Pageable pageable) {
        return bankRepository.searchBanks(searchTerm, pageable)
                .map(bank -> {
                    Long branchCount = bankRepository.countBranchesByBankId(bank.getBankId());
                    return mapToResponse(bank, branchCount);
                });
    }

    @Transactional
    public void deleteBank(Integer bankId) {
        log.info("Deleting bank with ID: {}", bankId);
        
        MasterBank bank = bankRepository.findById(bankId)
                .orElseThrow(() -> new ResourceNotFoundException("Bank", "bankId", bankId));

        // Check if bank has branches
        Long branchCount = bankRepository.countBranchesByBankId(bankId);
        if (branchCount > 0) {
            throw new ValidationException(
                "Cannot delete bank '" + bank.getBankName() + "'. It has " + branchCount + " branch(es). " +
                "Please remove all branches first or deactivate the bank instead."
            );
        }

        bankRepository.delete(bank);
        log.info("Bank deleted successfully: {}", bankId);
    }

    @Transactional
    public BankResponse deactivateBank(Integer bankId) {
        log.info("Deactivating bank with ID: {}", bankId);
        
        MasterBank bank = bankRepository.findById(bankId)
                .orElseThrow(() -> new ResourceNotFoundException("Bank", "bankId", bankId));

        bank.setIsActive(false);
        bank = bankRepository.save(bank);
        
        Long branchCount = bankRepository.countBranchesByBankId(bankId);
        return mapToResponse(bank, branchCount);
    }

    private BankResponse mapToResponse(MasterBank bank, Long branchCount) {
        return BankResponse.builder()
                .bankId(bank.getBankId())
                .bankName(bank.getBankName())
                .bankCode(bank.getBankCode())
                .isActive(bank.getIsActive())
                .branchCount(branchCount)
                .build();
    }
}
