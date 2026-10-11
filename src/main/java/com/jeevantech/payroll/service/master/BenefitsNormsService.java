package com.jeevantech.payroll.service.master;

import com.jeevantech.payroll.dto.request.master.BenefitsNormsRequest;
import com.jeevantech.payroll.dto.response.master.BenefitsNormsResponse;
import com.jeevantech.payroll.entity.master.BenefitsNorms;
import com.jeevantech.payroll.exception.DuplicateResourceException;
import com.jeevantech.payroll.exception.ResourceNotFoundException;
import com.jeevantech.payroll.exception.ValidationException;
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
     * Create or update one dated version of a benefit's norms.
     *
     * <p>A benefit (PF, ESI) can have several versions, each starting on its own
     * {@code effectiveFrom}. Payroll applies the version in force on each day, so adding a new
     * version with a mid-month date makes that month use the previous norms up to the day before
     * and the new norms from that day (see the PF split in the salary engine).</p>
     *
     * <ul>
     *   <li>No id: creates a new version. If the benefit already has versions, the new row takes the
     *       name as it is already spelled so "PF" and "Pf" never become two benefits.</li>
     *   <li>With id: edits that version in place.</li>
     *   <li>Refuses only an exact duplicate of (name, effective-from).</li>
     *   <li>After saving, every version's {@code effectiveTo} is recomputed as the day before the
     *       next version starts, so the history reads correctly on screen.</li>
     * </ul>
     */
    @Transactional
    public BenefitsNormsResponse createOrUpdateBenefitsNorms(BenefitsNormsRequest request) {
        if (request.getCeilingLimit().signum() > 0
                && request.getCeilingLimit().compareTo(request.getMinimumLimit()) < 0) {
            throw new ValidationException("Ceiling limit must be greater than or equal to the minimum limit.");
        }

        BenefitsNorms benefitsNorms;
        String requestedName = request.getBenefitName() == null ? null : request.getBenefitName().trim();

        if (request.getId() != null && request.getId() > 0) {
            benefitsNorms = benefitsNormsRepository.findById(request.getId())
                    .orElseThrow(() -> new ResourceNotFoundException(
                            "BenefitsNorms", "id", request.getId()));
            log.info("Updating BenefitsNorms with ID: {}", request.getId());
        } else {
            benefitsNorms = new BenefitsNorms();
            log.info("Creating new BenefitsNorms version for: {}", requestedName);
        }

        if (benefitsNormsRepository.existsVersion(requestedName, request.getEffectiveFrom(), benefitsNorms.getId())) {
            throw new DuplicateResourceException(String.format(
                    "A '%s' version effective from %s already exists. Edit that version, or choose a different date.",
                    requestedName, request.getEffectiveFrom()));
        }

        // Keep one spelling per benefit: reuse the name already stored for it, if any.
        String storedName = benefitsNormsRepository.findAllByBenefitNameIgnoreCase(requestedName).stream()
                .map(BenefitsNorms::getBenefitName)
                .findFirst()
                .orElse(requestedName);
        String previousName = benefitsNorms.getBenefitName();

        benefitsNorms.setBenefitName(benefitsNorms.getId() == null ? storedName : requestedName);
        benefitsNorms.setMinimumLimit(request.getMinimumLimit());
        benefitsNorms.setCeilingLimit(request.getCeilingLimit());
        benefitsNorms.setEmployeeContribution(request.getEmployeeContribution());
        benefitsNorms.setEmployerContribution(request.getEmployerContribution());
        benefitsNorms.setEmployerEPS(request.getEmployerEPS());
        benefitsNorms.setEpfAdmin(request.getEpfAdmin());
        benefitsNorms.setEdli(request.getEdli());
        benefitsNorms.setEdliAdmin(request.getEdliAdmin());
        benefitsNorms.setBelowMinEmployee(request.getBelowMinEmployee());
        benefitsNorms.setBelowMinEmployer(request.getBelowMinEmployer());
        benefitsNorms.setAboveCeilingEmployee(request.getAboveCeilingEmployee());
        benefitsNorms.setAboveCeilingEmployer(request.getAboveCeilingEmployer());
        benefitsNorms.setAboveCeilingBase(request.getAboveCeilingBase());
        benefitsNorms.setEffectiveFrom(request.getEffectiveFrom());
        benefitsNorms.setStatus(1); // Always set as active

        BenefitsNorms saved = benefitsNormsRepository.saveAndFlush(benefitsNorms);
        rebuildEffectiveTo(saved.getBenefitName());
        if (previousName != null && !previousName.equalsIgnoreCase(saved.getBenefitName())) {
            rebuildEffectiveTo(previousName); // a row was renamed away from its old benefit
        }

        log.info("BenefitsNorms saved successfully with ID: {}", saved.getId());
        return mapToResponse(benefitsNormsRepository.findById(saved.getId()).orElse(saved));
    }

    /**
     * Recompute {@code effectiveTo} for every active version of a benefit: each version ends the day
     * before the next one starts, and the latest version stays open (null).
     */
    private void rebuildEffectiveTo(String benefitName) {
        List<BenefitsNorms> versions = benefitsNormsRepository.findAllByBenefitNameIgnoreCase(benefitName).stream()
                .filter(v -> Integer.valueOf(1).equals(v.getStatus()))
                .sorted(java.util.Comparator.comparing(BenefitsNorms::getEffectiveFrom))
                .collect(Collectors.toList());
        for (int i = 0; i < versions.size(); i++) {
            LocalDate end = (i + 1 < versions.size()) ? versions.get(i + 1).getEffectiveFrom().minusDays(1) : null;
            BenefitsNorms v = versions.get(i);
            if (!java.util.Objects.equals(v.getEffectiveTo(), end)) {
                v.setEffectiveTo(end);
                benefitsNormsRepository.save(v);
            }
        }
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
     * The version of a benefit in force today (latest version starting on or before today);
     * falls back to the earliest version when all of them start in the future.
     */
    @Transactional(readOnly = true)
    public BenefitsNormsResponse getBenefitsNormsByName(String benefitName) {
        List<BenefitsNorms> inForce = benefitsNormsRepository.findEffectiveFor(benefitName, LocalDate.now());
        BenefitsNorms benefitsNorms = !inForce.isEmpty()
                ? inForce.get(0)
                : benefitsNormsRepository.findAllByBenefitNameIgnoreCase(benefitName).stream()
                        .reduce((first, second) -> second) // list is newest-first, so the last one is the earliest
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
        benefitsNormsRepository.saveAndFlush(benefitsNorms);
        rebuildEffectiveTo(benefitsNorms.getBenefitName());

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
                .belowMinEmployee(entity.getBelowMinEmployee())
                .belowMinEmployer(entity.getBelowMinEmployer())
                .aboveCeilingEmployee(entity.getAboveCeilingEmployee())
                .aboveCeilingEmployer(entity.getAboveCeilingEmployer())
                .aboveCeilingBase(entity.getAboveCeilingBase())
                .effectiveFrom(entity.getEffectiveFrom())
                .effectiveTo(entity.getEffectiveTo())
                .status(entity.getStatus())
                .createdBy(entity.getCreatedBy())
                .createdDateTime(entity.getCreatedDateTime())
                .updatedBy(entity.getUpdatedBy())
                .updatedDateTime(entity.getUpdatedDateTime())
                .build();
    }
}
