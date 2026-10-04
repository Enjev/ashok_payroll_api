package com.jeevantech.payroll.service.master;

import com.jeevantech.payroll.config.CacheConfig;
import com.jeevantech.payroll.dto.request.master.BranchRequest;
import com.jeevantech.payroll.dto.response.master.BranchResponse;
import com.jeevantech.payroll.entity.master.MasterBranch;
import com.jeevantech.payroll.entity.master.MasterCompany;
import com.jeevantech.payroll.entity.master.MasterGeoTree;
import com.jeevantech.payroll.exception.DuplicateResourceException;
import com.jeevantech.payroll.exception.ResourceNotFoundException;
import com.jeevantech.payroll.repository.master.MasterBranchRepository;
import com.jeevantech.payroll.repository.master.MasterCompanyRepository;
import com.jeevantech.payroll.repository.master.MasterGeoTreeRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.cache.annotation.Caching;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class MasterBranchService {

    private final MasterBranchRepository branchRepository;
    private final MasterCompanyRepository companyRepository;
    private final MasterGeoTreeRepository geoTreeRepository;


    @Transactional
    @Caching(evict = {
            @CacheEvict(value = CacheConfig.CACHE_BRANCHES, allEntries = true),
            @CacheEvict(value = CacheConfig.CACHE_BRANCHES_BY_COMPANY, allEntries = true)
    })
    public BranchResponse createBranch(BranchRequest request) {
        log.info("Creating new branch: {} for company: {}", request.getBranchName(), request.getCompanyId());

        // Validate duplicate branch code (globally unique)
        if (branchRepository.existsByBranchCode(request.getBranchCode())) {
            throw new DuplicateResourceException(
                String.format("Branch code '%s' already exists. Please use a different branch code.", 
                    request.getBranchCode())
            );
        }
        
        // Validate duplicate branch name within the same company
        if (branchRepository.existsByCompanyIdAndBranchNameIgnoreCase(
                request.getCompanyId(), request.getBranchName())) {
            throw new DuplicateResourceException(
                String.format("A branch with the name '%s' already exists in this company. Please use a different name.", 
                    request.getBranchName())
            );
        }

        MasterCompany company = companyRepository.findById(request.getCompanyId())
                .orElseThrow(() -> new ResourceNotFoundException("Company", "companyId", request.getCompanyId()));

        MasterBranch branch = MasterBranch.builder()
                .company(company)
                .branchCode(request.getBranchCode())
                .branchName(request.getBranchName())
                .address(request.getAddress())
                .phone(request.getPhone())
                .email(request.getEmail())
                .isHeadOffice(request.getIsHeadOffice() != null ? request.getIsHeadOffice() : false)
                .isActive(request.getIsActive() != null ? request.getIsActive() : true)
                .build();

        // Set geo location if provided
        if (request.getGeoId() != null) {
            MasterGeoTree geoTree = geoTreeRepository.findById(request.getGeoId())
                    .orElseThrow(() -> new ResourceNotFoundException("GeoTree", "geoId", request.getGeoId()));
            branch.setGeoLocation(geoTree);
        }

        branch = branchRepository.save(branch);
        log.info("Branch created successfully with ID: {}", branch.getBranchId());
        return mapToResponse(branch);
    }

    @Transactional
    @Caching(evict = {
            @CacheEvict(value = CacheConfig.CACHE_BRANCHES, allEntries = true),
            @CacheEvict(value = CacheConfig.CACHE_BRANCHES_BY_COMPANY, allEntries = true)
    })
    public BranchResponse updateBranch(Integer branchId, BranchRequest request) {
        log.info("Updating branch with ID: {}", branchId);

        MasterBranch branch = branchRepository.findById(branchId)
                .orElseThrow(() -> new ResourceNotFoundException("Branch", "branchId", branchId));

        // Check for duplicate code if code is being changed
        if (!branch.getBranchCode().equals(request.getBranchCode()) &&
            branchRepository.existsByBranchCode(request.getBranchCode())) {
            throw new DuplicateResourceException(
                String.format("Branch code '%s' already exists. Please use a different branch code.", 
                    request.getBranchCode())
            );
        }
        
        // Check for duplicate branch name within company if name is being changed
        if (!branch.getBranchName().equalsIgnoreCase(request.getBranchName()) &&
            branchRepository.existsByCompanyIdAndBranchNameIgnoreCaseExcludingId(
                request.getCompanyId(), request.getBranchName(), branchId)) {
            throw new DuplicateResourceException(
                String.format("A branch with the name '%s' already exists in this company. Please use a different name.", 
                    request.getBranchName())
            );
        }

        // Update company if changed
        if (!branch.getCompany().getCompanyId().equals(request.getCompanyId())) {
            MasterCompany company = companyRepository.findById(request.getCompanyId())
                    .orElseThrow(() -> new ResourceNotFoundException("Company", "companyId", request.getCompanyId()));
            branch.setCompany(company);
        }

        branch.setBranchCode(request.getBranchCode());
        branch.setBranchName(request.getBranchName());
        branch.setAddress(request.getAddress());
        branch.setPhone(request.getPhone());
        branch.setEmail(request.getEmail());
        
        if (request.getIsHeadOffice() != null) {
            branch.setIsHeadOffice(request.getIsHeadOffice());
        }
        if (request.getIsActive() != null) {
            // Validate deactivation if status is changing to inactive
            if (Boolean.FALSE.equals(request.getIsActive()) && Boolean.TRUE.equals(branch.getIsActive())) {
                validateDeactivation(branchId, branch.getBranchName());
            }
            branch.setIsActive(request.getIsActive());
        }

        // Update geo location
        if (request.getGeoId() != null) {
            MasterGeoTree geoTree = geoTreeRepository.findById(request.getGeoId())
                    .orElseThrow(() -> new ResourceNotFoundException("GeoTree", "geoId", request.getGeoId()));
            branch.setGeoLocation(geoTree);
        } else {
            branch.setGeoLocation(null);
        }

        branch = branchRepository.save(branch);
        log.info("Branch updated successfully with ID: {}", branch.getBranchId());
        return mapToResponse(branch);
    }

    @Transactional(readOnly = true)
    @Cacheable(value = CacheConfig.CACHE_BRANCHES, key = "#branchId")
    public BranchResponse getBranchById(Integer branchId) {
        MasterBranch branch = branchRepository.findByIdWithCompany(branchId)
                .orElseThrow(() -> new ResourceNotFoundException("Branch", "branchId", branchId));
        return mapToResponse(branch);
    }

    @Transactional(readOnly = true)
    public BranchResponse getBranchByCode(String branchCode) {
        MasterBranch branch = branchRepository.findByBranchCode(branchCode)
                .orElseThrow(() -> new ResourceNotFoundException("Branch", "branchCode", branchCode));
        return mapToResponse(branch);
    }

    @Transactional(readOnly = true)
    public List<BranchResponse> getAllBranches() {
        return branchRepository.findAll().stream()
                .map(this::mapToResponse)
                .collect(Collectors.toList());
    }

    @Transactional(readOnly = true)
    @Cacheable(value = CacheConfig.CACHE_BRANCHES, key = "'active'")
    public List<BranchResponse> getActiveBranches() {
        return branchRepository.findByIsActiveTrue().stream()
                .map(this::mapToResponse)
                .collect(Collectors.toList());
    }

    @Transactional(readOnly = true)
    @Cacheable(value = CacheConfig.CACHE_BRANCHES_BY_COMPANY, key = "#companyId")
    public List<BranchResponse> getBranchesByCompany(Integer companyId) {
        return branchRepository.findByCompanyCompanyId(companyId).stream()
                .map(this::mapToResponse)
                .collect(Collectors.toList());
    }

    @Transactional(readOnly = true)
    public List<BranchResponse> getActiveBranchesByCompany(Integer companyId) {
        return branchRepository.findByCompanyCompanyIdAndIsActiveTrue(companyId).stream()
                .map(this::mapToResponse)
                .collect(Collectors.toList());
    }
    
    @Transactional(readOnly = true)
    public Page<BranchResponse> searchBranches(String searchTerm, Boolean isActive, Pageable pageable) {
        // Trim and normalize search term
        String normalizedSearchTerm = (searchTerm != null && !searchTerm.trim().isEmpty()) 
                ? searchTerm.trim() 
                : null;
        
        log.info("Searching branches with term: {}, isActive: {}", normalizedSearchTerm, isActive);
        
        Page<MasterBranch> branches = branchRepository.searchBranches(normalizedSearchTerm, isActive, pageable);
        return branches.map(this::mapToResponse);
    }

    @Transactional
    @Caching(evict = {
            @CacheEvict(value = CacheConfig.CACHE_BRANCHES, allEntries = true),
            @CacheEvict(value = CacheConfig.CACHE_BRANCHES_BY_COMPANY, allEntries = true)
    })
    public BranchResponse updateStatus(Integer branchId, Boolean isActive) {
        MasterBranch branch = branchRepository.findById(branchId)
                .orElseThrow(() -> new ResourceNotFoundException("Branch", "branchId", branchId));
        
        // Validate deactivation
        if (Boolean.FALSE.equals(isActive) && Boolean.TRUE.equals(branch.getIsActive())) {
            validateDeactivation(branchId, branch.getBranchName());
        }
        
        branch.setIsActive(isActive);
        branch = branchRepository.save(branch);
        log.info("Branch status updated to {} for ID: {}", isActive, branchId);
        return mapToResponse(branch);
    }
    
    /**
     * Validate if branch can be deactivated.
     * Checks if there are employees assigned to this branch.
     */
    private void validateDeactivation(Integer branchId, String branchName) {
        long employeeCount = branchRepository.countEmployeesByBranch(branchId);
        if (employeeCount > 0) {
            throw new com.jeevantech.payroll.exception.ValidationException(
                String.format("Cannot deactivate branch '%s'. %d employee%s currently assigned to this branch. Please reassign or remove employee%s before deactivating.",
                    branchName, employeeCount, employeeCount == 1 ? " is" : "s are", employeeCount == 1 ? "" : "s"));
        }
    }

    private BranchResponse mapToResponse(MasterBranch branch) {
        BranchResponse.BranchResponseBuilder builder = BranchResponse.builder()
                .branchId(branch.getBranchId())
                .branchCode(branch.getBranchCode())
                .branchName(branch.getBranchName())
                .address(branch.getAddress())
                .phone(branch.getPhone())
                .email(branch.getEmail())
                .isHeadOffice(branch.getIsHeadOffice())
                .isActive(branch.getIsActive())
                .createdBy(branch.getCreatedBy())
                .createdDateTime(branch.getCreatedDateTime())
                .updatedBy(branch.getUpdatedBy())
                .updatedDateTime(branch.getUpdatedDateTime());

        if (branch.getCompany() != null) {
            builder.companyId(branch.getCompany().getCompanyId())
                   .companyCode(branch.getCompany().getCompanyCode())
                   .companyName(branch.getCompany().getCompanyName());
        }

        if (branch.getGeoLocation() != null) {
            builder.geoId(branch.getGeoLocation().getGeoId())
                   .geoLocationName(branch.getGeoLocation().getNodeName());
        }

        return builder.build();
    }
}

