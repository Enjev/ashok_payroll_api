package com.jeevantech.payroll.service.master;

import com.jeevantech.payroll.config.CacheConfig;
import com.jeevantech.payroll.dto.request.master.CompanyRequest;
import com.jeevantech.payroll.dto.response.master.CompanyResponse;
import com.jeevantech.payroll.entity.master.MasterCompany;
import com.jeevantech.payroll.exception.DuplicateResourceException;
import com.jeevantech.payroll.exception.ResourceNotFoundException;
import com.jeevantech.payroll.repository.master.MasterCompanyRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class MasterCompanyService {

    private final MasterCompanyRepository companyRepository;

    @Transactional
    @CacheEvict(value = CacheConfig.CACHE_COMPANIES, allEntries = true)
    public CompanyResponse createCompany(CompanyRequest request) {
        log.info("Creating new company with code: {}", request.getCompanyCode());

        if (companyRepository.existsByCompanyCode(request.getCompanyCode())) {
            throw new DuplicateResourceException("Company", "companyCode", request.getCompanyCode());
        }

        MasterCompany company = MasterCompany.builder()
                .companyCode(request.getCompanyCode())
                .companyName(request.getCompanyName())
                .companyRegNo(request.getCompanyRegNo())
                .gstNo(request.getGstNo())
                .panNo(request.getPanNo())
                .cinNo(request.getCinNo())
                .pfRegNo(request.getPfRegNo())
                .esiRegNo(request.getEsiRegNo())
                .ebServiceNo(request.getEbServiceNo())
                .logo(request.getLogo())
                .website(request.getWebsite())
                .email(request.getEmail())
                .phone(request.getPhone())
                .isActive(request.getIsActive() != null ? request.getIsActive() : true)
                .build();

        company = companyRepository.save(company);
        log.info("Company created successfully with ID: {}", company.getCompanyId());
        return mapToResponse(company);
    }

    @Transactional
    @CacheEvict(value = CacheConfig.CACHE_COMPANIES, allEntries = true)
    public CompanyResponse updateCompany(Integer companyId, CompanyRequest request) {
        log.info("Updating company with ID: {}", companyId);

        MasterCompany company = companyRepository.findById(companyId)
                .orElseThrow(() -> new ResourceNotFoundException("Company", "companyId", companyId));

        // Check for duplicate code if code is being changed
        if (!company.getCompanyCode().equals(request.getCompanyCode()) &&
            companyRepository.existsByCompanyCode(request.getCompanyCode())) {
            throw new DuplicateResourceException("Company", "companyCode", request.getCompanyCode());
        }

        company.setCompanyCode(request.getCompanyCode());
        company.setCompanyName(request.getCompanyName());
        company.setCompanyRegNo(request.getCompanyRegNo());
        company.setGstNo(request.getGstNo());
        company.setPanNo(request.getPanNo());
        company.setCinNo(request.getCinNo());
        company.setPfRegNo(request.getPfRegNo());
        company.setEsiRegNo(request.getEsiRegNo());
        company.setEbServiceNo(request.getEbServiceNo());
        company.setLogo(request.getLogo());
        company.setWebsite(request.getWebsite());
        company.setEmail(request.getEmail());
        company.setPhone(request.getPhone());
        if (request.getIsActive() != null) {
            // Validate deactivation if status is changing to inactive
            if (Boolean.FALSE.equals(request.getIsActive()) && Boolean.TRUE.equals(company.getIsActive())) {
                validateDeactivation(companyId, company.getCompanyName());
            }
            company.setIsActive(request.getIsActive());
        }

        company = companyRepository.save(company);
        log.info("Company updated successfully with ID: {}", company.getCompanyId());
        return mapToResponse(company);
    }

    @Transactional(readOnly = true)
    @Cacheable(value = CacheConfig.CACHE_COMPANIES, key = "#companyId")
    public CompanyResponse getCompanyById(Integer companyId) {
        MasterCompany company = companyRepository.findById(companyId)
                .orElseThrow(() -> new ResourceNotFoundException("Company", "companyId", companyId));
        return mapToResponse(company);
    }

    @Transactional(readOnly = true)
    public CompanyResponse getCompanyByCode(String companyCode) {
        MasterCompany company = companyRepository.findByCompanyCode(companyCode)
                .orElseThrow(() -> new ResourceNotFoundException("Company", "companyCode", companyCode));
        return mapToResponse(company);
    }

    @Transactional(readOnly = true)
    public List<CompanyResponse> getAllCompanies() {
        return companyRepository.findAll().stream()
                .map(this::mapToResponse)
                .collect(Collectors.toList());
    }

    @Transactional(readOnly = true)
    @Cacheable(value = CacheConfig.CACHE_COMPANIES, key = "'active'")
    public List<CompanyResponse> getActiveCompanies() {
        return companyRepository.findByIsActiveTrue().stream()
                .map(this::mapToResponse)
                .collect(Collectors.toList());
    }
    
    @Transactional(readOnly = true)
    public Page<CompanyResponse> searchCompanies(String searchTerm, Boolean isActive, Pageable pageable) {
        // Trim and normalize search term
        String normalizedSearchTerm = (searchTerm != null && !searchTerm.trim().isEmpty()) 
                ? searchTerm.trim() 
                : null;
        
        log.info("Searching companies with term: {}, isActive: {}", normalizedSearchTerm, isActive);
        
        Page<MasterCompany> companies = companyRepository.searchCompanies(normalizedSearchTerm, isActive, pageable);
        return companies.map(this::mapToResponse);
    }

    @Transactional
    @CacheEvict(value = CacheConfig.CACHE_COMPANIES, allEntries = true)
    public CompanyResponse updateStatus(Integer companyId, Boolean isActive) {
        MasterCompany company = companyRepository.findById(companyId)
                .orElseThrow(() -> new ResourceNotFoundException("Company", "companyId", companyId));
        
        // Validate deactivation
        if (Boolean.FALSE.equals(isActive) && Boolean.TRUE.equals(company.getIsActive())) {
            validateDeactivation(companyId, company.getCompanyName());
        }
        
        company.setIsActive(isActive);
        company = companyRepository.save(company);
        log.info("Company status updated to {} for ID: {}", isActive, companyId);
        return mapToResponse(company);
    }
    
    /**
     * Validate if company can be deactivated.
     * Checks if there are active branches associated with this company.
     */
    private void validateDeactivation(Integer companyId, String companyName) {
        long branchCount = companyRepository.countBranchesByCompany(companyId);
        if (branchCount > 0) {
            throw new com.jeevantech.payroll.exception.ValidationException(
                String.format("Cannot deactivate company '%s'. %d branch%s currently associated with this company. Please deactivate or remove branch%s first.",
                    companyName, branchCount, branchCount == 1 ? " is" : "es are", branchCount == 1 ? "" : "es"));
        }
    }

    private CompanyResponse mapToResponse(MasterCompany company) {
        return CompanyResponse.builder()
                .companyId(company.getCompanyId())
                .companyCode(company.getCompanyCode())
                .companyName(company.getCompanyName())
                .companyRegNo(company.getCompanyRegNo())
                .gstNo(company.getGstNo())
                .panNo(company.getPanNo())
                .cinNo(company.getCinNo())
                .pfRegNo(company.getPfRegNo())
                .esiRegNo(company.getEsiRegNo())
                .ebServiceNo(company.getEbServiceNo())
                .logo(company.getLogo())
                .website(company.getWebsite())
                .email(company.getEmail())
                .phone(company.getPhone())
                .isActive(company.getIsActive())
                .createdBy(company.getCreatedBy())
                .createdDateTime(company.getCreatedDateTime())
                .updatedBy(company.getUpdatedBy())
                .updatedDateTime(company.getUpdatedDateTime())
                .build();
    }
}

