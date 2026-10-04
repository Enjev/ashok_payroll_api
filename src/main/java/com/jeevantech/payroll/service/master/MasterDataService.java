package com.jeevantech.payroll.service.master;

import com.jeevantech.payroll.config.CacheConfig;
import com.jeevantech.payroll.dto.request.master.*;
import com.jeevantech.payroll.dto.response.master.*;
import com.jeevantech.payroll.entity.master.*;
import com.jeevantech.payroll.exception.DuplicateResourceException;
import com.jeevantech.payroll.exception.ResourceNotFoundException;
import com.jeevantech.payroll.repository.master.*;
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
public class MasterDataService {

    private static final boolean DEFAULT_ACTIVE_STATUS = true;

    private final MasterCommonLookupRepository lookupRepository;
    private final MasterGeoTreeRepository geoTreeRepository;
    private final MasterEduTreeRepository eduTreeRepository;
    private final MasterBankBranchRepository bankBranchRepository;
    private final MasterBankRepository bankRepository;
    private final MasterSalaryCategoryRepository salaryCategoryRepository;

    // ===== Common Lookup CRUD =====

    @Transactional
    @Caching(evict = {
            @CacheEvict(value = CacheConfig.CACHE_LOOKUPS, allEntries = true),
            @CacheEvict(value = CacheConfig.CACHE_LOOKUP_BY_CATEGORY, allEntries = true)
    })
    public CommonLookupResponse createOrUpdateLookup(CommonLookupRequest request) {
        MasterCommonLookup lookup;
        String oldLookupValue = null;

        if (request.getLookupId() != null) {
            lookup = lookupRepository.findById(request.getLookupId())
                    .orElseThrow(() -> new ResourceNotFoundException("Lookup", "id", request.getLookupId()));
            log.info("Updating lookup: {}", request.getLookupId());

            oldLookupValue = lookup.getLookupValue();

            // Duplicate check for UPDATE
            validateLookupDuplicateForUpdate(request);
        } else {
            lookup = new MasterCommonLookup();
            log.info("Creating new lookup");

            // Duplicate check for CREATE
            validateLookupDuplicateForCreate(request);
        }

        // Validate if editing lookup value is allowed
        if (oldLookupValue != null && !oldLookupValue.equalsIgnoreCase(request.getLookupValue())) {
            validateLookupEdit(request.getLookupId(), oldLookupValue, request.getLookupValue(), request.getCategoryCode());
        }

        lookup.setCategoryCode(request.getCategoryCode());
        lookup.setLookupValue(request.getLookupValue());

        // Validate deactivation if status is changing to inactive
        if (request.getIsActive() != null && Boolean.FALSE.equals(request.getIsActive()) &&
                request.getLookupId() != null && Boolean.TRUE.equals(lookup.getIsActive())) {
            validateLookupDeactivation(request.getLookupId(), request.getLookupValue(), request.getCategoryCode());
        }

        lookup.setIsActive(request.getIsActive() != null ? request.getIsActive() : DEFAULT_ACTIVE_STATUS);

        lookup = lookupRepository.save(lookup);
        CommonLookupResponse response = mapToLookupResponse(lookup);

        if ("CATEGORY".equalsIgnoreCase(lookup.getCategoryCode())) {
            enrichCategoryResponses(java.util.Collections.singletonList(response));
        }

        return response;
    }

    /**
     * Validate duplicate lookup for CREATE operation
     */
    private void validateLookupDuplicateForCreate(CommonLookupRequest request) {
        if (lookupRepository.existsByCategoryCodeAndLookupValueIgnoreCase(
                request.getCategoryCode(), request.getLookupValue())) {
            String categoryName = getCategoryDisplayName(request.getCategoryCode());
            throw new DuplicateResourceException(
                    String.format("A %s with the name '%s' already exists", categoryName, request.getLookupValue()));
        }
    }

    /**
     * Validate duplicate lookup for UPDATE operation
     */
    private void validateLookupDuplicateForUpdate(CommonLookupRequest request) {
        if (lookupRepository.existsByCategoryCodeAndLookupValueIgnoreCaseExcludingId(
                request.getCategoryCode(), request.getLookupValue(), request.getLookupId())) {
            String categoryName = getCategoryDisplayName(request.getCategoryCode());
            throw new DuplicateResourceException(
                    String.format("A %s with the name '%s' already exists", categoryName, request.getLookupValue()));
        }
    }

    /**
     * Get user-friendly display name for category code
     */
    private String getCategoryDisplayName(String categoryCode) {
        return switch (categoryCode) {
            case "DEPT" -> "department";
            case "DIV" -> "division";
            case "CAT" -> "category";
            case "KYC_TYPE" -> "KYC category";
            case "DESG" -> "designation";
            case "QUAL" -> "qualification";
            case "BLOOD" -> "blood group";
            case "NATION" -> "nationality";
            case "LANG" -> "language";
            case "HANDICAP" -> "handicap category";
            case "RELATION", "FAMILY_RELATION" -> "relation type";
            case "EDU_DEPT" -> "academic department";
            case "WEEK_OFF" -> "week-off pattern";
            default -> "value";
        };
    }

    /**
     * Validate if lookup can be deactivated.
     * Checks if there are employees using this lookup value in job details or
     * employee master.
     */
    private void validateLookupDeactivation(Integer lookupId, String lookupValue, String categoryCode) {
        long jobDetailCount = lookupRepository.countEmployeesByLookup(lookupId);
        long empMasterCount = lookupRepository.countEmployeesMasterByLookup(lookupId);
        long kycCount = lookupRepository.countEmployeesKycByLookup(lookupId);
        long totalCount = jobDetailCount + empMasterCount + kycCount;
        
        if (totalCount > 0) {
            String categoryName = getCategoryDisplayName(categoryCode);
            throw new com.jeevantech.payroll.exception.ValidationException(
                    String.format(
                            "Cannot deactivate/delete %s '%s'. %d employee%s currently assigned to this %s. Please reassign employee%s before proceeding.",
                            categoryName, lookupValue, totalCount, totalCount == 1 ? " is" : "s are", categoryName,
                            totalCount == 1 ? "" : "s"));
        }
    }

    /**
     * Validate if lookup value can be edited.
     * Checks if there are employees using this lookup value in job details or
     * employee master.
     */
    private void validateLookupEdit(Integer lookupId, String oldLookupValue, String newLookupValue, String categoryCode) {
        long jobDetailCount = lookupRepository.countEmployeesByLookup(lookupId);
        long empMasterCount = lookupRepository.countEmployeesMasterByLookup(lookupId);
        long kycCount = lookupRepository.countEmployeesKycByLookup(lookupId);
        long totalCount = jobDetailCount + empMasterCount + kycCount;
        
        if (totalCount > 0) {
            String categoryName = getCategoryDisplayName(categoryCode);
            throw new com.jeevantech.payroll.exception.ValidationException(
                    String.format(
                            "Cannot edit %s '%s' to '%s'. %d employee%s currently assigned to this %s. Please reassign employee%s before editing.",
                            categoryName, oldLookupValue, newLookupValue, totalCount, totalCount == 1 ? " is" : "s are", categoryName,
                            totalCount == 1 ? "" : "s"));
        }
    }

    @Transactional(readOnly = true)
    @Cacheable(value = CacheConfig.CACHE_LOOKUP_BY_CATEGORY, key = "#categoryCode ?: 'ALL'")
    public List<CommonLookupResponse> getAllLookups(String categoryCode) {
        log.debug("Fetching lookups from database for category: {}", categoryCode);
        List<MasterCommonLookup> lookups;
        if (categoryCode != null && !categoryCode.isEmpty()) {
            lookups = lookupRepository.findByCategoryCode(categoryCode);
        } else {
            lookups = lookupRepository.findAll();
        }
        List<CommonLookupResponse> responses = lookups.stream()
                .map(this::mapToLookupResponse)
                .collect(Collectors.toList());

        if (responses.stream().anyMatch(r -> "CATEGORY".equalsIgnoreCase(r.getCategoryCode()))) {
            enrichCategoryResponses(responses);
        }

        return responses;
    }

    @Transactional(readOnly = true)
    public Page<CommonLookupResponse> searchLookupsByCategory(String categoryCode, String searchTerm,
            Pageable pageable) {
        // Trim and normalize search term
        String normalizedSearchTerm = (searchTerm != null && !searchTerm.trim().isEmpty())
                ? searchTerm.trim()
                : null;

        log.info("Searching lookups for category: {} with term: {}", categoryCode, normalizedSearchTerm);

        Page<MasterCommonLookup> lookups = lookupRepository.searchLookupsByCategory(categoryCode, normalizedSearchTerm,
                pageable);
        Page<CommonLookupResponse> responses = lookups.map(this::mapToLookupResponse);

        if ("CATEGORY".equalsIgnoreCase(categoryCode)) {
            enrichCategoryResponses(responses.getContent());
        }

        return responses;
    }

    @Transactional(readOnly = true)
    @Cacheable(value = CacheConfig.CACHE_LOOKUPS, key = "#lookupId")
    public CommonLookupResponse getLookupById(Integer lookupId) {
        log.debug("Fetching lookup from database: {}", lookupId);
        MasterCommonLookup lookup = lookupRepository.findById(lookupId)
                .orElseThrow(() -> new ResourceNotFoundException("Lookup", "id", lookupId));
        CommonLookupResponse response = mapToLookupResponse(lookup);

        if ("CATEGORY".equalsIgnoreCase(lookup.getCategoryCode())) {
            enrichCategoryResponses(java.util.Collections.singletonList(response));
        }

        return response;
    }

    /**
     * Enrich responses with salary type information from MasterSalaryCategory
     */
    private void enrichCategoryResponses(List<CommonLookupResponse> responses) {
        if (responses == null || responses.isEmpty()) return;

        List<String> categoryNames = responses.stream()
                .filter(r -> "CATEGORY".equalsIgnoreCase(r.getCategoryCode()))
                .map(CommonLookupResponse::getLookupValue)
                .collect(Collectors.toList());

        if (categoryNames.isEmpty()) return;

        // Fetch salary categories for these names
        List<MasterSalaryCategory> salaryCats = salaryCategoryRepository.findByCategoryNameIn(categoryNames);
        java.util.Map<String, MasterSalaryCategory> catMap = salaryCats.stream()
                .collect(Collectors.toMap(sc -> sc.getCategoryName().toLowerCase(), sc -> sc, (a, b) -> a));

        // Fetch salary type labels
        List<MasterCommonLookup> salaryTypes = lookupRepository.findByCategoryCode("SALARY_TYPE");
        java.util.Map<Integer, String> labelMap = salaryTypes.stream()
                .collect(Collectors.toMap(MasterCommonLookup::getLookupId, MasterCommonLookup::getLookupValue, (a, b) -> a));

        for (CommonLookupResponse res : responses) {
            if ("CATEGORY".equalsIgnoreCase(res.getCategoryCode()) && res.getLookupValue() != null) {
                MasterSalaryCategory sc = catMap.get(res.getLookupValue().toLowerCase());
                if (sc != null) {
                    res.setSalaryType(sc.getSalaryType());
                    res.setSalaryTypeLabel(labelMap.get(sc.getSalaryType()));
                }
            }
        }
    }

    @Transactional
    @Caching(evict = {
            @CacheEvict(value = CacheConfig.CACHE_LOOKUPS, key = "#lookupId"),
            @CacheEvict(value = CacheConfig.CACHE_LOOKUP_BY_CATEGORY, allEntries = true)
    })
    public void deleteLookup(Integer lookupId) {
        MasterCommonLookup lookup = lookupRepository.findById(lookupId)
                .orElseThrow(() -> new ResourceNotFoundException("Lookup", "id", lookupId));

        // Validate before deleting
        validateLookupDeactivation(lookupId, lookup.getLookupValue(), lookup.getCategoryCode());

        lookupRepository.deleteById(lookupId);
        log.info("Deleted lookup: {}", lookupId);
    }

    // ===== Geo Tree CRUD =====

    @Transactional
    @CacheEvict(value = CacheConfig.CACHE_GEO_TREE, allEntries = true)
    public GeoTreeResponse createOrUpdateGeoNode(GeoTreeRequest request) {
        MasterGeoTree geoNode;
        String trimmedName = request.getNodeName() != null ? request.getNodeName().trim() : null;
        request.setNodeName(trimmedName);

        if (request.getGeoId() != null) {
            geoNode = geoTreeRepository.findById(request.getGeoId())
                    .orElseThrow(() -> new ResourceNotFoundException("GeoTree", "id", request.getGeoId()));
            log.info("Updating geo node: {}", request.getGeoId());

            // Duplicate check for UPDATE
            validateGeoNodeDuplicateForUpdate(request, geoNode);
        } else {
            geoNode = new MasterGeoTree();
            log.info("Creating new geo node");

            // Duplicate check for CREATE
            validateGeoNodeDuplicateForCreate(request);
        }

        if (request.getParentGeoId() != null) {
            geoNode.setParentGeoId(request.getParentGeoId());
        }
        geoNode.setNodeName(trimmedName);
        if (request.getNodeType() != null) {
            geoNode.setNodeType(request.getNodeType());
        }

        geoNode = geoTreeRepository.save(geoNode);
        return mapToGeoTreeResponse(geoNode);
    }

    @Transactional(readOnly = true)
    @Cacheable(value = CacheConfig.CACHE_GEO_TREE, key = "(#nodeType ?: 'ALL') + '_' + (#parentId ?: 'ALL')")
    public List<GeoTreeResponse> getAllGeoNodes(String nodeType, Integer parentId) {
        log.debug("Fetching geo nodes from database for type: {}, parentId: {}", nodeType, parentId);
        List<MasterGeoTree> nodes;
        
        boolean hasNodeType = nodeType != null && !nodeType.trim().isEmpty();
        boolean hasParentId = parentId != null;

        if (hasNodeType && hasParentId) {
            nodes = geoTreeRepository.findByNodeTypeAndParentGeoId(nodeType, parentId);
        } else if (hasNodeType) {
            nodes = geoTreeRepository.findByNodeType(nodeType);
        } else if (hasParentId) {
            nodes = geoTreeRepository.findByParentGeoId(parentId);
        } else {
            nodes = geoTreeRepository.findAll();
        }
        
        return nodes.stream()
                .map(this::mapToGeoTreeResponse)
                .collect(Collectors.toList());
    }

    @Transactional(readOnly = true)
    @Cacheable(value = CacheConfig.CACHE_GEO_TREE, key = "'id:' + #geoId")
    public GeoTreeResponse getGeoNodeById(Integer geoId) {
        log.debug("Fetching geo node from database: {}", geoId);
        MasterGeoTree node = geoTreeRepository.findById(geoId)
                .orElseThrow(() -> new ResourceNotFoundException("GeoTree", "id", geoId));
        return mapToGeoTreeResponse(node);
    }

    @Transactional
    @CacheEvict(value = CacheConfig.CACHE_GEO_TREE, allEntries = true)
    public void deleteGeoNode(Integer geoId) {
        if (!geoTreeRepository.existsById(geoId)) {
            throw new ResourceNotFoundException("GeoTree", "id", geoId);
        }
        geoTreeRepository.deleteById(geoId);
        log.info("Deleted geo node: {}", geoId);
    }

    private void validateGeoNodeDuplicateForCreate(GeoTreeRequest request) {
        String nodeName = request.getNodeName() != null ? request.getNodeName().trim() : "";
        String nodeType = request.getNodeType();
        Integer parentGeoId = request.getParentGeoId();

        boolean exists;
        if (parentGeoId == null) {
            exists = geoTreeRepository.existsByNodeTypeAndNodeNameIgnoreCaseAndParentGeoIdIsNull(nodeType, nodeName);
        } else {
            exists = geoTreeRepository.existsByNodeTypeAndNodeNameIgnoreCaseAndParentGeoId(nodeType, nodeName, parentGeoId);
        }

        if (exists) {
            throw new DuplicateResourceException("Value already exist");
        }
    }

    private void validateGeoNodeDuplicateForUpdate(GeoTreeRequest request, MasterGeoTree existingNode) {
        String nodeName = request.getNodeName() != null ? request.getNodeName().trim() : "";
        String nodeType = request.getNodeType() != null ? request.getNodeType() : existingNode.getNodeType();
        Integer parentGeoId = request.getParentGeoId() != null ? request.getParentGeoId() : existingNode.getParentGeoId();
        Integer geoId = request.getGeoId();

        boolean exists;
        if (parentGeoId == null) {
            exists = geoTreeRepository.existsByNodeTypeAndNodeNameIgnoreCaseAndParentGeoIdIsNullAndGeoIdNot(nodeType, nodeName, geoId);
        } else {
            exists = geoTreeRepository.existsByNodeTypeAndNodeNameIgnoreCaseAndParentGeoIdAndGeoIdNot(nodeType, nodeName, parentGeoId, geoId);
        }

        if (exists) {
            throw new DuplicateResourceException("Value already exist");
        }
    }

    // ===== Edu Tree CRUD =====

    @Transactional
    @CacheEvict(value = CacheConfig.CACHE_EDU_TREE, allEntries = true)
    public EduTreeResponse createOrUpdateEduNode(EduTreeRequest request) {
        MasterEduTree eduNode;

        if (request.getEduNodeId() != null) {
            eduNode = eduTreeRepository.findById(request.getEduNodeId())
                    .orElseThrow(() -> new ResourceNotFoundException("EduTree", "id", request.getEduNodeId()));
            log.info("Updating edu node: {}", request.getEduNodeId());

            // Duplicate check for UPDATE
            validateEduNodeDuplicateForUpdate(request);
        } else {
            eduNode = new MasterEduTree();
            log.info("Creating new edu node");

            // Duplicate check for CREATE
            validateEduNodeDuplicateForCreate(request);
        }

        eduNode.setParentNodeId(request.getParentNodeId());
        eduNode.setNodeName(request.getNodeName());
        eduNode.setNodeType(request.getNodeType());

        eduNode = eduTreeRepository.save(eduNode);
        return mapToEduTreeResponse(eduNode);
    }

    /**
     * Validate duplicate edu node for CREATE operation
     * Here's a message you can send to the frontend team:
     * 
     * Subject: Backend Update - Duplicate Prevention for Universities/Institutions
     * 
     * Hi Team,
     * 
     * We've implemented duplicate prevention logic for the
     * Universities/Institutions module on the backend. Here are the details:
     * 
     * What Changed (Backend)
     * API Endpoint: POST /api/v1/master/edu-tree
     * 
     * When a user tries to add a duplicate university or institution, the API now
     * returns a 409 Conflict error with a user-friendly message.
     * 
     * Example Response:
     * 
     * Possible error messages:
     * 
     * "A university with the name '{name}' already exists" — for duplicate
     * university
     * "An institution with the name '{name}' already exists under this university"
     * — for duplicate institution under same parent
     * Frontend Action Required
     * 
     */
    private void validateEduNodeDuplicateForCreate(EduTreeRequest request) {
        if ("UNIVERSITY".equalsIgnoreCase(request.getNodeType())) {
            if (eduTreeRepository.existsUniversityByNameIgnoreCase(request.getNodeName())) {
                throw new DuplicateResourceException(
                        String.format("A university with the name '%s' already exists", request.getNodeName()));
            }
        } else if ("INSTITUTION".equalsIgnoreCase(request.getNodeType())) {
            if (eduTreeRepository.existsInstitutionByNameAndParentIgnoreCase(
                    request.getNodeName(), request.getParentNodeId())) {
                throw new DuplicateResourceException(
                        String.format("An institution with the name '%s' already exists under this university",
                                request.getNodeName()));
            }
        }
    }

    /**
     * Validate duplicate edu node for UPDATE operation
     */
    private void validateEduNodeDuplicateForUpdate(EduTreeRequest request) {
        if ("UNIVERSITY".equalsIgnoreCase(request.getNodeType())) {
            if (eduTreeRepository.existsUniversityByNameIgnoreCaseExcludingId(
                    request.getNodeName(), request.getEduNodeId())) {
                throw new DuplicateResourceException(
                        String.format("A university with the name '%s' already exists", request.getNodeName()));
            }
        } else if ("INSTITUTION".equalsIgnoreCase(request.getNodeType())) {
            if (eduTreeRepository.existsInstitutionByNameAndParentIgnoreCaseExcludingId(
                    request.getNodeName(), request.getParentNodeId(), request.getEduNodeId())) {
                throw new DuplicateResourceException(
                        String.format("An institution with the name '%s' already exists under this university",
                                request.getNodeName()));
            }
        }
    }

    @Transactional(readOnly = true)
    @Cacheable(value = CacheConfig.CACHE_EDU_TREE, key = "#nodeType ?: 'ALL'")
    public List<EduTreeResponse> getAllEduNodes(String nodeType) {
        log.debug("Fetching edu nodes from database for type: {}", nodeType);
        List<MasterEduTree> nodes;
        if (nodeType != null && !nodeType.isEmpty()) {
            nodes = eduTreeRepository.findByNodeType(nodeType);
        } else {
            nodes = eduTreeRepository.findAll();
        }
        return nodes.stream()
                .map(this::mapToEduTreeResponse)
                .collect(Collectors.toList());
    }

    @Transactional(readOnly = true)
    public Page<EduTreeResponse> searchUniversities(String searchTerm, Pageable pageable) {
        // Trim and normalize search term
        String normalizedSearchTerm = (searchTerm != null && !searchTerm.trim().isEmpty())
                ? searchTerm.trim()
                : null;

        log.info("Searching universities with term: {}", normalizedSearchTerm);

        Page<MasterEduTree> universities = eduTreeRepository.searchUniversities(normalizedSearchTerm, pageable);
        return universities.map(this::mapToEduTreeResponse);
    }

    @Transactional(readOnly = true)
    @Cacheable(value = CacheConfig.CACHE_EDU_TREE, key = "'id:' + #eduNodeId")
    public EduTreeResponse getEduNodeById(Integer eduNodeId) {
        log.debug("Fetching edu node from database: {}", eduNodeId);
        MasterEduTree node = eduTreeRepository.findById(eduNodeId)
                .orElseThrow(() -> new ResourceNotFoundException("EduTree", "id", eduNodeId));
        return mapToEduTreeResponse(node);
    }

    @Transactional(readOnly = true)
    public List<EduTreeResponse> getInstitutionsByUniversity(Integer universityId) {
        // Verify university exists
        if (!eduTreeRepository.existsById(universityId)) {
            throw new ResourceNotFoundException("University", "id", universityId);
        }

        List<MasterEduTree> institutions = eduTreeRepository.findByParentNodeId(universityId);
        log.info("Found {} institutions for university {}", institutions.size(), universityId);

        return institutions.stream()
                .map(this::mapToEduTreeResponse)
                .collect(Collectors.toList());
    }

    @Transactional
    @CacheEvict(value = CacheConfig.CACHE_EDU_TREE, allEntries = true)
    public void deleteEduNode(Integer eduNodeId) {
        if (!eduTreeRepository.existsById(eduNodeId)) {
            throw new ResourceNotFoundException("EduTree", "id", eduNodeId);
        }

        // Check if this university has child institutions
        List<MasterEduTree> children = eduTreeRepository.findByParentNodeId(eduNodeId);
        if (!children.isEmpty()) {
            throw new com.jeevantech.payroll.exception.ValidationException(
                    "Cannot delete University that has " + children.size() +
                            " child Institution(s). Please delete or reassign the institutions first.");
        }

        eduTreeRepository.deleteById(eduNodeId);
        log.info("Deleted edu node: {}", eduNodeId);
    }

    // ===== Fin Registry CRUD (Branches Only - Banks are managed by BankService)
    // =====

    @Transactional
    @CacheEvict(value = CacheConfig.CACHE_BANK_BRANCH, allEntries = true)
    public BankBranchResponse createOrUpdateBankBranch(BankBranchRequest request) {
        MasterBankBranch branch;

        if (request.getBranchId() != null) {
            // UPDATE operation
            branch = bankBranchRepository.findById(request.getBranchId())
                    .orElseThrow(() -> new ResourceNotFoundException("BankBranch", "id", request.getBranchId()));
            log.info("Updating branch: {}", request.getBranchId());

            // Duplicate check for UPDATE
            validateBranchForUpdate(request);
        } else {
            // CREATE operation
            branch = new MasterBankBranch();
            log.info("Creating new branch under bank ID: {}", request.getBankId());

            // Duplicate check for CREATE
            validateBranchForCreate(request);
        }

        // Fetch the parent bank
        MasterBank bank = bankRepository.findById(request.getBankId())
                .orElseThrow(() -> new ResourceNotFoundException("Bank", "bankId", request.getBankId()));

        // Set basic fields
        branch.setBank(bank);
        branch.setBranchName(request.getBranchName());
        branch.setIfscCode(request.getIfscCode());
        branch.setIsActive(request.getIsActive() != null ? request.getIsActive() : true);

        branch = bankBranchRepository.save(branch);
        return mapToBankBranchResponse(branch);
    }

    /**
     * Validate if branch can be deleted/deactivated.
     * Checks if there are employees using this branch in their bank details.
     * 
     * The old implementation relied on EmpBankDetail.bankBranch relationship which
     * no longer exists.
     * Need to implement a new query that checks if employees have bank accounts
     * with this branch's
     * bank_id and potentially matches branch details through IFSC code or branch
     * name.
     */
    /*
     * private void validateBankBranchDeactivation(Integer branchId, String
     * branchName, String bankName) {
     * long employeeCount = bankBranchRepository.countEmployeesByBranchId(branchId);
     * if (employeeCount > 0) {
     * throw new IllegalStateException(
     * String.
     * format("Cannot delete branch '%s' (%s). %d employee%s bank account%s linked to this branch. Please update employee bank details first."
     * ,
     * branchName, bankName, employeeCount, employeeCount == 1 ? " has" : "s have",
     * employeeCount == 1 ? " is" : "s are"));
     * }
     * }
     */

    /**
     * Validate branch for CREATE operation.
     */
    private void validateBranchForCreate(BankBranchRequest request) {
        // Check bank exists
        if (!bankRepository.existsById(request.getBankId())) {
            throw new ResourceNotFoundException("Bank", "bankId", request.getBankId());
        }

        // Check duplicate branch name under same bank
        if (bankBranchRepository.existsByBankIdAndBranchNameIgnoreCase(
                request.getBankId(), request.getBranchName())) {
            throw new DuplicateResourceException(
                    String.format("A branch with the name '%s' already exists under this bank",
                            request.getBranchName()));
        }

        // Check duplicate IFSC code
        if (bankBranchRepository.existsByIfscCode(request.getIfscCode())) {
            throw new DuplicateResourceException(
                    String.format("Branch with IFSC code '%s' already exists", request.getIfscCode()));
        }
    }

    /**
     * Validate branch for UPDATE operation.
     */
    private void validateBranchForUpdate(BankBranchRequest request) {
        // Check bank exists
        if (!bankRepository.existsById(request.getBankId())) {
            throw new ResourceNotFoundException("Bank", "bankId", request.getBankId());
        }

        // Check duplicate branch name under same bank excluding current
        if (bankBranchRepository.existsByBankIdAndBranchNameIgnoreCaseExcludingId(
                request.getBankId(), request.getBranchName(), request.getBranchId())) {
            throw new DuplicateResourceException(
                    String.format("A branch with the name '%s' already exists under this bank",
                            request.getBranchName()));
        }

        // Check duplicate IFSC code excluding current
        if (bankBranchRepository.existsByIfscCodeExcludingId(request.getIfscCode(), request.getBranchId())) {
            throw new DuplicateResourceException(
                    String.format("Branch with IFSC code '%s' already exists", request.getIfscCode()));
        }
    }

    @Transactional(readOnly = true)
    @Cacheable(value = CacheConfig.CACHE_BANK_BRANCH, key = "'all'")
    public List<BankBranchResponse> getAllBankBranches() {
        log.debug("Fetching all active branches from database");
        return bankBranchRepository.findAllActiveWithBank().stream()
                .map(this::mapToBankBranchResponse)
                .collect(Collectors.toList());
    }

    @Transactional(readOnly = true)
    public Page<BankBranchResponse> searchBranches(String searchTerm, Pageable pageable) {
        // Trim and normalize search term
        String normalizedSearchTerm = (searchTerm != null && !searchTerm.trim().isEmpty())
                ? searchTerm.trim()
                : "";

        log.info("Searching branches with term: {}", normalizedSearchTerm);

        Page<MasterBankBranch> branches = bankBranchRepository.searchBranches(normalizedSearchTerm, pageable);
        return branches.map(this::mapToBankBranchResponse);
    }

    @Transactional(readOnly = true)
    public Page<BankBranchResponse> getBranchesByBankId(Integer bankId, String searchTerm, Pageable pageable) {
        // Validate bank exists
        if (!bankRepository.existsById(bankId)) {
            throw new ResourceNotFoundException("Bank", "bankId", bankId);
        }

        String normalizedSearchTerm = (searchTerm != null && !searchTerm.trim().isEmpty())
                ? searchTerm.trim()
                : "";

        log.info("Fetching branches for bank ID: {} with search term: {}", bankId, normalizedSearchTerm);

        Page<MasterBankBranch> branches = bankBranchRepository.searchByBankId(bankId, normalizedSearchTerm, pageable);
        return branches.map(this::mapToBankBranchResponse);
    }

    @Transactional(readOnly = true)
    @Cacheable(value = CacheConfig.CACHE_BANK_BRANCH, key = "'id:' + #branchId")
    public BankBranchResponse getBankBranchById(Integer branchId) {
        log.debug("Fetching bank branch from database: {}", branchId);
        MasterBankBranch branch = bankBranchRepository.findById(branchId)
                .orElseThrow(() -> new ResourceNotFoundException("BankBranch", "id", branchId));
        return mapToBankBranchResponse(branch);
    }

    @Transactional(readOnly = true)
    @Cacheable(value = CacheConfig.CACHE_BANK_BRANCH, key = "'ifsc:' + #ifscCode")
    public BankBranchResponse getBankBranchByIfsc(String ifscCode) {
        log.debug("Fetching bank branch by IFSC from database: {}", ifscCode);
        MasterBankBranch branch = bankBranchRepository.findByIfscCode(ifscCode)
                .orElseThrow(() -> new ResourceNotFoundException("BankBranch", "ifscCode", ifscCode));
        return mapToBankBranchResponse(branch);
    }

    @Transactional
    @CacheEvict(value = CacheConfig.CACHE_BANK_BRANCH, allEntries = true)
    public void deleteBankBranch(Integer branchId) {
        bankBranchRepository.findById(branchId)
                .orElseThrow(() -> new ResourceNotFoundException("BankBranch", "id", branchId));

        // Validate before deleting
        // The old validation checked if employees had bank accounts linked to this
        // branch,
        // but EmpBankDetail no longer has a direct relationship to MasterBankBranch
        // validateBankBranchDeactivation(branchId, branch.getBranchName(),
        // branch.getBankName());

        bankBranchRepository.deleteById(branchId);
        log.info("Deleted branch: {}", branchId);
    }

    @Transactional(readOnly = true)
    @Cacheable(value = CacheConfig.CACHE_BANK_BRANCH, key = "'bankNames'")
    public List<String> getDistinctBankNames() {
        log.debug("Fetching distinct bank names from database");
        List<String> bankNames = bankBranchRepository.findDistinctBankNames();
        log.info("Fetched {} distinct bank names", bankNames.size());
        return bankNames;
    }

    // ===== Mapping Methods =====

    private CommonLookupResponse mapToLookupResponse(MasterCommonLookup lookup) {
        return CommonLookupResponse.builder()
                .lookupId(lookup.getLookupId())
                .categoryCode(lookup.getCategoryCode())
                .lookupValue(lookup.getLookupValue())
                .isActive(lookup.getIsActive())
                .build();
    }

    private GeoTreeResponse mapToGeoTreeResponse(MasterGeoTree node) {
        GeoTreeResponse.GeoTreeResponseBuilder builder = GeoTreeResponse.builder()
                .geoId(node.getGeoId())
                .parentGeoId(node.getParentGeoId())
                .nodeName(node.getNodeName())
                .nodeType(node.getNodeType());

        if (node.getParentNode() != null) {
            builder.parentNodeName(node.getParentNode().getNodeName());
        }

        return builder.build();
    }

    private EduTreeResponse mapToEduTreeResponse(MasterEduTree node) {
        EduTreeResponse.EduTreeResponseBuilder builder = EduTreeResponse.builder()
                .eduNodeId(node.getEduNodeId())
                .parentNodeId(node.getParentNodeId())
                .nodeName(node.getNodeName())
                .nodeType(node.getNodeType());

        if (node.getParentNode() != null) {
            builder.parentNodeName(node.getParentNode().getNodeName());
        }

        return builder.build();
    }

    private BankBranchResponse mapToBankBranchResponse(MasterBankBranch branch) {
        return BankBranchResponse.builder()
                .branchId(branch.getBranchId())
                .branchName(branch.getBranchName())
                .ifscCode(branch.getIfscCode())
                .isActive(branch.getIsActive())
                .bankId(branch.getBank() != null ? branch.getBank().getBankId() : null)
                .bankName(branch.getBank() != null ? branch.getBank().getBankName() : null)
                .build();
    }
}
