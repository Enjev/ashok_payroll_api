package com.jeevantech.payroll.service.master;

import com.jeevantech.payroll.dto.request.master.BenefitsNormsRequest;
import com.jeevantech.payroll.dto.response.master.BenefitsNormsResponse;
import com.jeevantech.payroll.entity.master.BenefitsNorms;
import com.jeevantech.payroll.exception.DuplicateResourceException;
import com.jeevantech.payroll.exception.ResourceNotFoundException;
import com.jeevantech.payroll.repository.master.BenefitsNormsRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.List;
import java.util.stream.Collectors;

/**
 * Service for Benefits Norms Management
 * 
 * Handles:
 * - Create/Update benefits norms
 * - Retrieve current and historical norms
 * - Validation of duplicate entries
 * - Audit trail through BaseAuditEntity
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class BenefitsNormsService {

    private final BenefitsNormsRepository benefitsNormsRepository;

    /**
     * Create or Update benefits norms
     * 
     * - New record (no ID): Creates new entry
     * - Existing record (with ID): Updates existing entry
     * - Validates: No duplicate benefit names
     */
    @Transactional
    public BenefitsNormsResponse createOrUpdateBenefitsNorms(BenefitsNormsRequest request) {
        BenefitsNorms benefitsNorms;

        if (request.getId() != null && request.getId() > 0) {
            // UPDATE Mode
            benefitsNorms = benefitsNormsRepository.findById(request.getId())
                    .orElseThrow(() -> new ResourceNotFoundException(
                            "BenefitsNorms", "id", request.getId()));

            log.info("Updating BenefitsNorms with ID: {}", request.getId());

            // Check for duplicate benefit name (excluding current record)
            if (!benefitsNorms.getBenefitName().equalsIgnoreCase(request.getBenefitName()) &&
                    benefitsNormsRepository.existsByBenefitNameIgnoreCase(request.getBenefitName())) {
                throw new DuplicateResourceException(
                        String.format("Benefit norms with name '%s' already exists", request.getBenefitName()));
            }
        } else {
            // CREATE Mode
            benefitsNorms = new BenefitsNorms();

            log.info("Creating new BenefitsNorms with name: {}", request.getBenefitName());

            // Check for duplicate benefit name
            if (benefitsNormsRepository.existsByBenefitNameIgnoreCase(request.getBenefitName())) {
                throw new DuplicateResourceException(
                        String.format("Benefit norms with name '%s' already exists", request.getBenefitName()));
            }
        }

        // Map request fields to entity
        benefitsNorms.setBenefitName(request.getBenefitName());
        benefitsNorms.setMinimumLimit(request.getMinimumLimit());
        benefitsNorms.setCeilingLimit(request.getCeilingLimit());
        benefitsNorms.setEmployeeContribution(request.getEmployeeContribution());
        benefitsNorms.setEmployerContribution(request.getEmployerContribution());
        benefitsNorms.setEmployerEPS(request.getEmployerEPS());
        benefitsNorms.setEpfAdmin(request.getEpfAdmin());
        benefitsNorms.setEdli(request.getEdli());
        benefitsNorms.setEdliAdmin(request.getEdliAdmin());
        benefitsNorms.setEffectiveFrom(request.getEffectiveFrom());
        benefitsNorms.setStatus(1); // Always set as active

        // Save to database
        BenefitsNorms saved = benefitsNormsRepository.save(benefitsNorms);

        log.info("BenefitsNorms saved successfully with ID: {}", saved.getId());

        return mapToResponse(saved);
    }

    /**
     * Get benefits norms by ID
     */
    @Transactional(readOnly = true)
    public BenefitsNormsResponse getBenefitsNormsById(Long id) {
        BenefitsNorms benefitsNorms = benefitsNormsRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("BenefitsNorms", "id", id));
        return mapToResponse(benefitsNorms);
    }

    /**
     * Get currently active benefits norms
     * Returns the most recent active record
     */
    @Transactional(readOnly = true)
    public List<BenefitsNormsResponse> getCurrentActiveBenefitsNorms() {
        List<BenefitsNorms> benefitsNormsList = benefitsNormsRepository.findAllActive();
        if (benefitsNormsList.isEmpty()) {
            throw new ResourceNotFoundException(
                    "No active benefits norms found. Please create one first.");
        }
        return benefitsNormsList.stream()
                .map(this::mapToResponse)
                .collect(Collectors.toList());
    }

    /**
     * Get all active benefits norms (ordered by effective date)
     */
    @Transactional(readOnly = true)
    public List<BenefitsNormsResponse> getAllActiveBenefitsNorms() {
        return benefitsNormsRepository.findAllActive()
                .stream()
                .map(this::mapToResponse)
                .collect(Collectors.toList());
    }

    /**
     * Get benefits norms effective on or before a specific date
     */
    @Transactional(readOnly = true)
    public BenefitsNormsResponse getBenefitsNormsByDate(LocalDate date) {
        List<BenefitsNorms> norms = benefitsNormsRepository.findActiveByDate(date);
        if (norms.isEmpty()) {
            throw new ResourceNotFoundException(
                    String.format("No active benefits norms found for date: %s", date));
        }
        return mapToResponse(norms.get(0)); // Most recent one
    }

    /**
     * Search benefits norms with pagination
     */
    @Transactional(readOnly = true)
    public Page<BenefitsNormsResponse> searchBenefitsNorms(String searchTerm, Pageable pageable) {
        Page<BenefitsNorms> page = benefitsNormsRepository.searchBenefitsNorms(searchTerm, pageable);
        return page.map(this::mapToResponse);
    }

    /**
     * Get all benefits norms with pagination
     */
    @Transactional(readOnly = true)
    public Page<BenefitsNormsResponse> getAllBenefitsNorms(Pageable pageable) {
        Page<BenefitsNorms> page = benefitsNormsRepository.findAll(pageable);
        return page.map(this::mapToResponse);
    }

    /**
     * Get benefits norms by benefit name
     */
    @Transactional(readOnly = true)
    public BenefitsNormsResponse getBenefitsNormsByName(String benefitName) {
        BenefitsNorms benefitsNorms = benefitsNormsRepository.findByBenefitNameIgnoreCase(benefitName)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "BenefitsNorms", "benefitName", benefitName));
        return mapToResponse(benefitsNorms);
    }

    /**
     * Delete benefits norms (soft delete via status)
     */
    @Transactional
    public void deactivateBenefitsNorms(Long id) {
        BenefitsNorms benefitsNorms = benefitsNormsRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("BenefitsNorms", "id", id));

        benefitsNorms.setStatus(0); // Mark as inactive
        benefitsNormsRepository.save(benefitsNorms);

        log.info("BenefitsNorms with ID {} deactivated", id);
    }

    /**
     * Mapper: Convert Entity to Response DTO
     */
    private BenefitsNormsResponse mapToResponse(BenefitsNorms entity) {
        return BenefitsNormsResponse.builder()
                .id(entity.getId())
                .benefitName(entity.getBenefitName())
                .minimumLimit(entity.getMinimumLimit())
                .ceilingLimit(entity.getCeilingLimit())
                .employeeContribution(entity.getEmployeeContribution())
                .employerContribution(entity.getEmployerContribution())
                .employerEPS(entity.getEmployerEPS())
                .epfAdmin(entity.getEpfAdmin())
                .edli(entity.getEdli())
                .edliAdmin(entity.getEdliAdmin())
                .effectiveFrom(entity.getEffectiveFrom())
                .status(entity.getStatus())
                .createdBy(entity.getCreatedBy())
                .createdDateTime(entity.getCreatedDateTime())
                .updatedBy(entity.getUpdatedBy())
                .updatedDateTime(entity.getUpdatedDateTime())
                .build();
    }
}
