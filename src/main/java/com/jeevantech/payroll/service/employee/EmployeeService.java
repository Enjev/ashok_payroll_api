package com.jeevantech.payroll.service.employee;
import com.jeevantech.payroll.security.CachedUserPrincipalLoader;
import com.jeevantech.payroll.service.auth.UserManagementService;

import com.jeevantech.payroll.dto.request.employee.*;
import com.jeevantech.payroll.dto.response.employee.*;
import com.jeevantech.payroll.dto.response.view.ViewEmployeeResponse;
import com.jeevantech.payroll.entity.auth.AuthRole;
import com.jeevantech.payroll.entity.auth.AuthUser;
import com.jeevantech.payroll.entity.employee.*;
import com.jeevantech.payroll.entity.master.MasterCommonLookup;
import com.jeevantech.payroll.entity.master.MasterSalaryCategory;
import com.jeevantech.payroll.exception.DuplicateResourceException;
import com.jeevantech.payroll.exception.EmployeeNotFoundException;
import com.jeevantech.payroll.exception.ResourceNotFoundException;
import com.jeevantech.payroll.repository.employee.*;
import com.jeevantech.payroll.repository.master.*;
import com.jeevantech.payroll.repository.auth.AuthUserRepository;
import com.jeevantech.payroll.service.employee.*;
import com.jeevantech.payroll.service.storage.FileStorageService;
import com.jeevantech.payroll.dto.request.auth.CreateUserRequest;
import com.jeevantech.payroll.dto.response.auth.UserResponse;
import com.jeevantech.payroll.repository.auth.AuthRoleRepository;
import org.springframework.security.crypto.password.PasswordEncoder;
import com.jeevantech.payroll.security.SessionVersionCacheService;
import lombok.RequiredArgsConstructor;
import com.jeevantech.payroll.security.SupportProtection;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Optional;
import java.util.Set;
import java.util.HashSet;
import java.util.Map;
import java.util.HashMap;
import java.util.stream.Collectors;

/**
 * Core Employee Service - handles employee CRUD operations.
 * Delegates to specialized services for managing different aspects of employee
 * data.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class EmployeeService {

    // Repositories
    private final CachedUserPrincipalLoader principalLoader;
    private final EmpMasterRepository empMasterRepository;
    private final EmpContactDetailRepository contactDetailRepository;
    private final EmpJobDetailRepository empJobDetailRepository;
    private final EmpFamilyDetailRepository empFamilyDetailRepository;
    private final MasterCommonLookupRepository lookupRepository;
    private final MasterBankBranchRepository bankBranchRepository;
    private final MasterRecommendationRepository recommendationRepository;
    private final MasterSalaryCategoryRepository salaryCategoryRepository;

    // Specialized services
    private final EmployeeContactService contactService;
    private final EmployeeBankService bankService;
    private final EmployeeEducationService educationService;
    private final EmployeeExperienceService experienceService;
    private final EmployeeFamilyService familyService;
    private final EmployeeKycService kycService;
    private final EmployeeFitnessService fitnessService;
    private final EmployeeJobService jobService;
    private final EmployeeBenefitService benefitService;
    private final UserManagementService userManagementService;
    private final AuthUserRepository authUserRepository;
    private final AuthRoleRepository roleRepository;
    private final FileStorageService fileStorageService;

    // Validation
    private final EmployeeValidationService employeeValidationService;

    // Data-scope visibility (EMPLOYEE:VIEW_BRANCHWISE / VIEW_DIVISIONWISE / VIEW_DEPARTMENTWISE / VIEW_OWN)
    private final EmployeeScopeResolver employeeScopeResolver;

    // Grade assignment — used to populate gradeSalary for Worker category
    private final EmpWorkGradeAssignmentRepository workGradeAssignmentRepository;

    private final PasswordEncoder passwordEncoder;
    private final SessionVersionCacheService sessionVersionCacheService;
    private final ApplicationEventPublisher eventPublisher;

    /**
     * Create or update a complete employee record.
     */
    @Transactional
    public void updateUserAccess(String empNo, boolean enable, String password) {
        log.info("Updating user access for employee: {}, enable: {}", empNo, enable);
        if (!empMasterRepository.existsByEmpNo(empNo)) {
            throw new EmployeeNotFoundException(empNo, "emp_no");
        }

        if (enable) {
            empMasterRepository.findById(empNo).ifPresent(this::assertEditable);
            // Check if user exists
            Optional<AuthUser> existingUserOpt = authUserRepository.findByEmployee_EmpNo(empNo);
            if (existingUserOpt.isEmpty()) {
                // Create user
                EmpMaster employee = empMasterRepository.findById(empNo)
                        .orElseThrow(() -> new EmployeeNotFoundException(empNo, "emp_no"));
                createUserAccountForEmployee(employee, false, null, password);
            } else {
                AuthUser user = existingUserOpt.get();
                user.setCanLogin(true);
                user.setIsActive(true);
                if (password != null && !password.trim().isEmpty()) {
                    user.setPasswordHash(passwordEncoder.encode(password));
                    user.setForcePwChange(true);
                    authUserRepository.incrementSessionVersion(user.getUserId());
                    sessionVersionCacheService.evictForUser(user.getUserId());
                }
                authUserRepository.save(user);
                principalLoader.evict(user.getUsername());
            }
        } else {
            // Remove user
            authUserRepository.findByEmployee_EmpNo(empNo).ifPresent(user -> {
                authUserRepository.delete(user);
                principalLoader.evict(user.getUsername());

                // Clear userId in EmpMaster
                empMasterRepository.findById(empNo).ifPresent(emp -> {
                    emp.setUserId(null);
                    empMasterRepository.save(emp);
                });
            });
        }
    }

    @Transactional
    public void unlockEmployeeOtp(String empNo) {
        log.info("Admin unlocking OTP for employee: {}", empNo);
        AuthUser user = authUserRepository.findByEmployee_EmpNo(empNo)
                .orElseThrow(() -> new ResourceNotFoundException("User", "empNo", empNo));

        userManagementService.unlockOtp(user.getUserId());
    }

    /**
     * Toggle the login OTP (2FA) step for an employee's user account.
     *
     * <p>The login endpoint already consults {@code auth_user.is_2fa_enabled}: when it is true an
     * OTP is emailed and the session is only finalized after verification; when it is false the
     * password alone completes the login. This method is the admin control for that flag, exposed
     * next to the Can Login switch on the employee view page.</p>
     */
    @Transactional
    public void updateUserTwoFactor(String empNo, boolean enable) {
        log.info("Updating two-factor authentication for employee: {}, enable: {}", empNo, enable);
        AuthUser user = authUserRepository.findByEmployee_EmpNo(empNo)
                .orElseThrow(() -> new ResourceNotFoundException("User account", "empNo", empNo));
        user.setIs2faEnabled(enable);
        authUserRepository.save(user);
    }

    @Transactional
    public EmployeeResponse createOrUpdateEmployee(CreateEmployeeRequest request, boolean isExplicitUpdate) {
        log.info("Creating/Updating employee: {}, isExplicitUpdate={}", request.getEmpNo(), isExplicitUpdate);

        // NEW REQUIREMENT: familyPhoto requires at least one family member
        if (request.getFamilyPhoto() != null && !request.getFamilyPhoto().isEmpty()) {
            if (request.getFamilyDetails() == null || request.getFamilyDetails().isEmpty()) {
                throw new com.jeevantech.payroll.exception.ValidationException("Cannot upload family photo without any family members.");
            }
        }

        String empNoToCheck = request.getEmpNo() != null ? request.getEmpNo() : request.getEmployeeNo();
        boolean exists = empMasterRepository.existsByEmpNo(empNoToCheck);

        // Security/Integrity Check:
        // 1. If we are trying to UPDATE but it doesn't exist -> FAIL
        if (isExplicitUpdate && !exists) {
            throw new EmployeeNotFoundException(empNoToCheck, "emp_no");
        }
        if (isExplicitUpdate) {
            empMasterRepository.findById(empNoToCheck).ifPresent(this::assertEditable);
        }
        // 2. If we are trying to CREATE but it ALREADY exists -> FAIL
        if (!isExplicitUpdate && exists) {
            throw new DuplicateResourceException("Employee with employee number '" + empNoToCheck + "' already exists.");
        }

        // Delegate all business-rule validation to EmployeeValidationService
        employeeValidationService.validate(request, isExplicitUpdate);

        // Build or update employee master
        EmpMaster employee = buildEmployeeMaster(request);
        employee = empMasterRepository.save(employee);

        // Delegate to specialized services
        saveRelatedDetails(employee, request);

        // Final save/flush
        employee = empMasterRepository.save(employee);
        empMasterRepository.flush();

        // Create user account if requested
        if (Boolean.TRUE.equals(request.getIsUser())) {
            // Refresh employee to ensure all relationships (including contact details) are
            // loaded
            final String empNo = employee.getEmpNo();
            EmpMaster refreshedEmployee = empMasterRepository.findById(empNo)
                    .orElseThrow(() -> new EmployeeNotFoundException(empNo, "emp_no"));
            createUserAccountForEmployee(refreshedEmployee, isExplicitUpdate, request.getRoleIds(), null);
            employee = refreshedEmployee; // Update reference for response building
        }

        log.info("Employee saved successfully: {}", employee.getEmpNo());

        // Auto-reconcile any pending staged punches for this employee asynchronously
        eventPublisher.publishEvent(new EmployeeRegisteredEvent(employee.getEmpNo()));

        return buildEmployeeResponse(employee);
    }

    // =========================================================================
    // CRUD OPERATIONS
    // =========================================================================

    /**
     * Get complete employee details by ID.
     */
    @Transactional(readOnly = true)
    public EmployeeResponse getEmployeeById(String empNo) {
        log.info("Fetching employee details for: {}", empNo);

        EmpMaster employee = empMasterRepository.findById(empNo)
                .orElseThrow(() -> new EmployeeNotFoundException(empNo, "emp_no"));

        initializeLazyCollections(employee);
        return buildEmployeeResponse(employee);
    }

    /**
     * Get employee view (formatted for UI display).
     */
    @Transactional(readOnly = true)
    public ViewEmployeeResponse getEmployeeView(String empNo) {
        log.info("Fetching employee VIEW details for: {}", empNo);

        EmpMaster employee = empMasterRepository.findById(empNo)
                .orElseThrow(() -> new EmployeeNotFoundException(empNo, "emp_no"));

        initializeLazyCollections(employee);
        return mapToViewResponse(employee);
    }

    /**
     * Search employees with pagination using an EmployeeSearchCriteria object.
     */
    @Transactional(readOnly = true)
    public Page<EmployeeSummaryResponse> searchEmployees(EmployeeSearchCriteria criteria, Pageable pageable) {
        if (criteria == null) {
            criteria = new EmployeeSearchCriteria();
        }

        String normalizedSearchTerm = (criteria.getSearchTerm() != null && !criteria.getSearchTerm().trim().isEmpty())
                ? criteria.getSearchTerm().trim()
                : null;

        log.info("Searching employees with term: {}, dept: {}, desg: {}, branch: {}, div: {}, cat: {}, gender: {}, status: {}, country: {}, state: {}, district: {}, accommodation: {}, shift: {}, unassignedTD: {}", 
                normalizedSearchTerm, criteria.getDepartmentId(), criteria.getDesignationId(), criteria.getBranchId(), 
                criteria.getDivisionId(), criteria.getCategoryId(), criteria.getGender(), criteria.getStatus(), 
                criteria.getCountryId(), criteria.getStateId(), criteria.getDistrictId(), criteria.getAccommodationId(), 
                criteria.getShiftId(), criteria.getUnassignedTravelDeductionRuleId());

        // Enforce the caller's employee-data visibility scope (branch/division/department/own)
        EmployeeScopeResolver.EmployeeScope scope = employeeScopeResolver.resolve();
        if (scope.level() == EmployeeScopeResolver.Scope.OWN) {
            return searchOwnRecordOnly(scope, normalizedSearchTerm, pageable);
        }
        employeeScopeResolver.applyTo(criteria, scope);

        Page<EmpMaster> employees = empMasterRepository.searchEmployees(normalizedSearchTerm, criteria.getDepartmentId(),
                criteria.getDesignationId(), criteria.getBranchId(), criteria.getDivisionId(), criteria.getCategoryId(), criteria.getGender(), criteria.getStatus(),
                criteria.getCountryId(), criteria.getStateId(), criteria.getDistrictId(), criteria.getAccommodationId(), criteria.getShiftId(), 
                criteria.getUnassignedShiftOnly(),
                criteria.getUnassignedSalaryOnly(), criteria.getAssignedSalaryOnly(), criteria.getUnassignedGradeOnly(),
                criteria.getUnassignedTravelDeductionRuleId(), criteria.getUnassignedTravelDeductionOnly(),
                criteria.getExcludeAssignedVariableId(), criteria.getExcludeAssignedPayMonth(), pageable);

        if (employees.isEmpty()) {
            return employees.map(emp -> buildEmployeeSummary(emp, null));
        }

        List<String> empNos = employees.stream().map(EmpMaster::getEmpNo).collect(Collectors.toList());
        List<com.jeevantech.payroll.entity.employee.EmpWorkGradeAssignment> activeGrades = 
                workGradeAssignmentRepository.findAllByEmployee_EmpNoInAndStatus(empNos, "ACTIVE");

        Map<String, com.jeevantech.payroll.entity.employee.EmpWorkGradeAssignment> latestGrades = activeGrades.stream()
                .collect(Collectors.toMap(
                        g -> g.getEmployee().getEmpNo(),
                        g -> g,
                        (g1, g2) -> {
                            if (g1.getEffectiveDate() == null) return g2;
                            if (g2.getEffectiveDate() == null) return g1;
                            return g1.getEffectiveDate().isAfter(g2.getEffectiveDate()) ? g1 : g2;
                        }
                ));

        return employees.map(emp -> buildEmployeeSummary(emp, latestGrades.get(emp.getEmpNo())));
    }

    /**
     * OWN-scope shortcut: the paginated search collapses to at most the caller's own record.
     */
    private Page<EmployeeSummaryResponse> searchOwnRecordOnly(
            EmployeeScopeResolver.EmployeeScope scope, String normalizedSearchTerm, Pageable pageable) {
        if (scope.ownEmpNo() == null) {
            return Page.empty(pageable);
        }
        Optional<EmpMaster> own = empMasterRepository.findById(scope.ownEmpNo());
        if (own.isEmpty()) {
            return Page.empty(pageable);
        }
        if (normalizedSearchTerm != null) {
            String term = normalizedSearchTerm.toLowerCase();
            EmpMaster emp = own.get();
            boolean matches = (emp.getEmpNo() != null && emp.getEmpNo().toLowerCase().contains(term))
                    || (emp.getEmpName() != null && emp.getEmpName().toLowerCase().contains(term));
            if (!matches) {
                return Page.empty(pageable);
            }
        }
        return new PageImpl<>(List.of(buildEmployeeSummary(own.get(), null)), pageable, 1);
    }

    /**
     * Search employee IDs based on criteria.
     */
    @Transactional(readOnly = true)
    public List<String> searchEmployeeIds(EmployeeSearchCriteria criteria) {
        if (criteria == null) {
            criteria = new EmployeeSearchCriteria();
        }

        String normalizedSearchTerm = (criteria.getSearchTerm() != null && !criteria.getSearchTerm().trim().isEmpty())
                ? criteria.getSearchTerm().trim()
                : null;

        log.info("Searching employee IDs with term: {}, dept: {}, desg: {}, branch: {}", 
                normalizedSearchTerm, criteria.getDepartmentId(), criteria.getDesignationId(), criteria.getBranchId());

        // Enforce the caller's employee-data visibility scope
        EmployeeScopeResolver.EmployeeScope scope = employeeScopeResolver.resolve();
        if (scope.level() == EmployeeScopeResolver.Scope.OWN) {
            if (scope.ownEmpNo() == null || !empMasterRepository.existsByEmpNo(scope.ownEmpNo())) {
                return List.of();
            }
            return List.of(scope.ownEmpNo());
        }
        employeeScopeResolver.applyTo(criteria, scope);

        return empMasterRepository.searchEmployeeIds(normalizedSearchTerm, criteria.getDepartmentId(),
                criteria.getDesignationId(), criteria.getBranchId(), criteria.getDivisionId(), criteria.getCategoryId(), criteria.getGender(), criteria.getStatus(),
                criteria.getCountryId(), criteria.getStateId(), criteria.getDistrictId(), criteria.getAccommodationId(), criteria.getShiftId(), 
                criteria.getUnassignedShiftOnly(),
                criteria.getUnassignedSalaryOnly(), criteria.getAssignedSalaryOnly(), criteria.getUnassignedGradeOnly(),
                criteria.getUnassignedTravelDeductionRuleId(), criteria.getUnassignedTravelDeductionOnly(),
                criteria.getExcludeAssignedVariableId(), criteria.getExcludeAssignedPayMonth());
    }

    /**
     * Lightweight employee search for the Bulk Manual Attendance employee picker.
     *
     * <p>Returns a paged list of {@link com.jeevantech.payroll.dto.response.employee.EmployeeSearchResponse}
     * populated by a single {@code SELECT new} JPQL projection — no entity hydration, no MinIO
     * presigned-URL generation, no lazy-collection traversal. This makes it ~10–50× faster
     * than {@link #searchEmployees} when the caller only needs empNo / name / dept / desg /
     * branch.
     *
     * <p>Existing behaviour of all other endpoints is unaffected.
     */
    @Transactional(readOnly = true)
    public org.springframework.data.domain.Page<com.jeevantech.payroll.dto.response.employee.EmployeeSearchResponse>
            searchEmployeesForBulkSelect(EmployeeSearchCriteria criteria,
                                          org.springframework.data.domain.Pageable pageable) {
        if (criteria == null) {
            criteria = new EmployeeSearchCriteria();
        }

        String normalizedSearchTerm = (criteria.getSearchTerm() != null && !criteria.getSearchTerm().trim().isEmpty())
                ? criteria.getSearchTerm().trim()
                : null;

        log.debug("Bulk-select employee search: term={}, dept={}, desg={}, branch={}, div={}, cat={}, shift={}",
                normalizedSearchTerm, criteria.getDepartmentId(), criteria.getDesignationId(),
                criteria.getBranchId(), criteria.getDivisionId(), criteria.getCategoryId(), criteria.getShiftId());

        // Honour visibility scope — HR/Admin callers get all; OWN-scope employees see only themselves
        EmployeeScopeResolver.EmployeeScope scope = employeeScopeResolver.resolve();
        if (scope.level() == EmployeeScopeResolver.Scope.OWN) {
            // Collapse to a single-record page for the caller's own record
            if (scope.ownEmpNo() == null) {
                return org.springframework.data.domain.Page.empty(pageable);
            }
            var own = empMasterRepository.searchForBulkSelect(
                    scope.ownEmpNo(), null, null, null, null, null, null, "ACTIVE",
                    org.springframework.data.domain.PageRequest.of(0, 1));
            return own;
        }
        employeeScopeResolver.applyTo(criteria, scope);

        String effectiveStatus = (criteria.getStatus() != null && !criteria.getStatus().isBlank())
                ? criteria.getStatus() : "ACTIVE";

        return empMasterRepository.searchForBulkSelect(
                normalizedSearchTerm,
                criteria.getDepartmentId(),
                criteria.getDesignationId(),
                criteria.getBranchId(),
                criteria.getDivisionId(),
                criteria.getCategoryId(),
                criteria.getShiftId(),
                effectiveStatus,
                pageable);
    }


    @Transactional(readOnly = true)
    public Page<EmployeeSummaryResponse> searchEmployees(String searchTerm, Integer departmentId,
            Integer designationId, Integer branchId, Integer divisionId, Integer categoryId, String gender,
            String status, Integer countryId, Integer stateId, Integer districtId, Integer accommodationId,
            Integer shiftId, Boolean unassignedSalaryOnly, Boolean assignedSalaryOnly, Boolean unassignedGradeOnly,
            Integer unassignedTravelDeductionRuleId, Pageable pageable) {
        return searchEmployees(EmployeeSearchCriteria.builder()
                .searchTerm(searchTerm)
                .departmentId(departmentId)
                .designationId(designationId)
                .branchId(branchId)
                .divisionId(divisionId)
                .categoryId(categoryId)
                .gender(gender)
                .status(status)
                .countryId(countryId)
                .stateId(stateId)
                .districtId(districtId)
                .accommodationId(accommodationId)
                .shiftId(shiftId)
                .unassignedSalaryOnly(unassignedSalaryOnly)
                .assignedSalaryOnly(assignedSalaryOnly)
                .unassignedGradeOnly(unassignedGradeOnly)
                .unassignedTravelDeductionRuleId(unassignedTravelDeductionRuleId)
                .build(), pageable);
    }

    /**
     * Quick search for dropdowns/autocomplete.
     * 
     * Industry Standard Features:
     * - Minimum 3 characters required for name/empNo search (prevents wildcard abuse)
     * - Supports optional filters: departmentId, designationId, branchId
     * - Empty result returned if query < 3 chars (frontend debounce prevents calls)
     * - Filters work even without query (API can return all employees with filters applied)
     * 
     * @param query Search query (name or employee number) - min 3 characters
     * @param deptId Department ID filter (optional)
     * @param desigId Designation ID filter (optional)
     * @param branchId Branch ID filter (optional)
     * @param limit Result limit (max 50, enforced by controller)
     * @return List of matching employees or empty list if query validation fails
     */
    @Transactional(readOnly = true)
    public List<com.jeevantech.payroll.dto.response.employee.EmployeeSearchResponse> searchEmployeesQuick(
            String query, 
            Integer deptId, 
            Integer desigId, 
            Integer branchId, 
            Integer divisionId,
            Integer categoryId,
            String gender,
            int limit) {
        
        // Normalize query
        String normalizedQuery = (query != null && !query.trim().isEmpty()) ? query.trim() : null;
        
        // Validation: Minimum 3 characters required for search
        if (normalizedQuery != null && normalizedQuery.length() < 3) {
            log.debug("Quick employee search rejected: query length {} < 3 characters. Query: {}", 
                    normalizedQuery.length(), normalizedQuery);
            return List.of(); // Return empty list instead of searching with insufficient input
        }
        
        // Enforce the caller's employee-data visibility scope on dropdown searches too
        EmployeeScopeResolver.EmployeeScope scope = employeeScopeResolver.resolve();
        if (scope.level() == EmployeeScopeResolver.Scope.BRANCH) {
            branchId = scope.branchId();
        } else if (scope.level() == EmployeeScopeResolver.Scope.DIVISION) {
            divisionId = scope.divisionId();
        } else if (scope.level() == EmployeeScopeResolver.Scope.DEPARTMENT) {
            deptId = scope.departmentId();
        }
        
        if (normalizedQuery != null) {
            log.debug("Quick employee search: query='{}', deptId={}, desigId={}, branchId={}, divId={}, catId={}, gender={}, limit={}", 
                    normalizedQuery, deptId, desigId, branchId, divisionId, categoryId, gender, limit);
        } else {
            log.debug("Quick employee search (filters only): deptId={}, desigId={}, branchId={}, divId={}, catId={}, gender={}, limit={}", 
                    deptId, desigId, branchId, divisionId, categoryId, gender, limit);
        }
        
        List<com.jeevantech.payroll.dto.response.employee.EmployeeSearchResponse> results = 
                empMasterRepository.searchQuick(normalizedQuery, deptId, desigId, branchId, divisionId, categoryId, gender, Limit.of(limit));
        
        if (scope.level() == EmployeeScopeResolver.Scope.OWN) {
            String ownEmpNo = scope.ownEmpNo();
            results = results.stream()
                    .filter(r -> ownEmpNo != null && ownEmpNo.equals(r.getEmpNo()))
                    .collect(Collectors.toList());
        }
        
        log.debug("Quick employee search returned {} results", results.size());
        return results;
    }

    /**
     * Quick search for eligible managers (Staff category only)
     */
    @Transactional(readOnly = true)
    public List<com.jeevantech.payroll.dto.response.employee.EmployeeSearchResponse> searchManagersQuick(
            String query, int limit) {
        
        Integer staffCategoryId = null;
        List<MasterSalaryCategory> categories = salaryCategoryRepository.findAll();
        
        // Exact match first
        for (MasterSalaryCategory cat : categories) {
            if (cat.getCategoryName() != null && cat.getCategoryName().trim().equalsIgnoreCase("STAFF")) {
                staffCategoryId = cat.getId();
                break;
            }
        }
        
        // Partial match fallback
        if (staffCategoryId == null) {
            for (MasterSalaryCategory cat : categories) {
                if (cat.getCategoryName() != null && cat.getCategoryName().trim().toUpperCase().contains("STAFF")) {
                    staffCategoryId = cat.getId();
                    break;
                }
            }
        }
        
        // If no staff category found at all, return empty
        if (staffCategoryId == null) {
            log.warn("Cannot search managers: STAFF salary category not found in master data.");
            return List.of();
        }
        
        return searchEmployeesQuick(query, null, null, null, null, staffCategoryId, null, limit);
    }

    /**
     * Get all employees who directly report to a manager.
     * Used in approval pages to filter employees by manager/approver.
     * 
     * @param managerEmpNo Manager's employee number
     * @return List of subordinate employees or empty list if none found
     */
    @Transactional(readOnly = true)
    public List<EmployeeSearchResponse> getSubordinates(String managerEmpNo) {
        log.debug("Fetching subordinates for manager: {}", managerEmpNo);

        // Validate manager exists
        if (!empMasterRepository.existsByEmpNo(managerEmpNo)) {
            log.warn("Manager not found: {}", managerEmpNo);
            throw new EmployeeNotFoundException(managerEmpNo, "emp_no");
        }
        
        // Get all job details where this manager is the reporting manager
        List<EmpJobDetail> jobDetails = empJobDetailRepository.findByReportsTo(managerEmpNo);
        
        return jobDetails.stream()
            .map(jobDetail -> new EmployeeSearchResponse(
                jobDetail.getEmployee().getEmpNo(),
                jobDetail.getEmployee().getEmpName(),
                jobDetail.getDepartment() != null ? jobDetail.getDepartment().getLookupValue() : "",
                jobDetail.getDesignation() != null ? jobDetail.getDesignation().getLookupValue() : "",
                jobDetail.getBranch() != null ? jobDetail.getBranch().getBranchName() : "",
                null    // categoryName — not available from EmpJobDetail directly
            ))
            .collect(Collectors.toList());
    }

    /**
     * Resolve a JWT principal username to an employee number and return their subordinates.
     * Encapsulates the AuthUser → empNo lookup so controllers do not need AuthUserRepository.
     *
     * @param username The username extracted from the JWT principal
     * @return List of subordinate employees for the resolved manager
     */
    @Transactional(readOnly = true)
    public List<EmployeeSearchResponse> getSubordinatesByPrincipalUsername(String username) {
        log.debug("Resolving manager emp_no for username: {}", username);
        String managerEmpNo = authUserRepository.findByUsername(username)
                .map(AuthUser::getEmpNo)
                .orElseThrow(() -> new EmployeeNotFoundException(username, "username"));
        log.debug("Resolved manager emp_no: {}", managerEmpNo);
        return getSubordinates(managerEmpNo);
    }

    // =========================================================================
    // SECTION-SPECIFIC UPDATES
    // =========================================================================

    @Transactional
    public void updatePhoto(String empNo, String photoUrl) {
        log.info("Updating profile photo for employee: {}", empNo);
        EmpMaster emp = empMasterRepository.findById(empNo)
                .orElseThrow(() -> new ResourceNotFoundException("Employee not found with id: " + empNo));
        assertEditable(emp);
        emp.setPhoto(photoUrl);
        empMasterRepository.save(emp);
    }

    @Transactional
    public void updateFamilyPhoto(String empNo, String familyPhotoUrl) {
        log.info("Updating family photo for employee: {}", empNo);
        EmpMaster emp = empMasterRepository.findById(empNo)
                .orElseThrow(() -> new ResourceNotFoundException("Employee not found with id: " + empNo));
        assertEditable(emp);
                
        // NEW REQUIREMENT: familyPhoto requires at least one family member
        if (familyPhotoUrl != null && !familyPhotoUrl.isEmpty()) {
            List<EmpFamilyDetail> familyDetails = empFamilyDetailRepository.findByEmployee_EmpNo(empNo);
            if (familyDetails == null || familyDetails.isEmpty()) {
                throw new com.jeevantech.payroll.exception.ValidationException("Cannot upload family photo without any family members.");
            }
        }
        
        emp.setFamilyPhoto(familyPhotoUrl);
        empMasterRepository.save(emp);
    }

    /** Employee statuses accepted by {@link #updateStatus}; legacy aliases are mapped in {@link #normaliseStatus}. */
    private static final List<String> ALLOWED_EMPLOYEE_STATUSES =
            List.of("DRAFT", "PENDING", "APPROVED", "ACTIVE", "INACTIVE", "RESIGNED", "EXITED");

    private static String normaliseStatus(String status) {
        String s = status.trim().toUpperCase().replaceAll("[\\s_]+", " ");
        return switch (s) {
            case "APPROVAL PENDING" -> "PENDING";
            case "LEFT" -> "EXITED";
            default -> s;
        };
    }

    private static final String INACTIVE_LOCKED_MESSAGE =
            "This employee is Inactive and can no longer be edited or activated again.";

    /** An Inactive employee is read-only: no section can be edited. */
    private void assertEditable(EmpMaster emp) {
        if ("INACTIVE".equalsIgnoreCase(emp.getStatus())) {
            throw new com.jeevantech.payroll.exception.ValidationException(INACTIVE_LOCKED_MESSAGE);
        }
    }

    @Transactional
    public void updateStatus(String empNo, String status) {
        log.info("Updating status for employee: {} to {}", empNo, status);
        if (status == null || status.isBlank()) {
            throw new com.jeevantech.payroll.exception.ValidationException("Status is required.");
        }
        EmpMaster emp = empMasterRepository.findById(empNo)
                .orElseThrow(() -> new EmployeeNotFoundException(empNo, "emp_no"));

        String currentStatus = emp.getStatus() != null ? emp.getStatus().trim().toUpperCase() : "DRAFT";
        String newStatus = normaliseStatus(status);
        if (!ALLOWED_EMPLOYEE_STATUSES.contains(newStatus)) {
            throw new com.jeevantech.payroll.exception.ValidationException(
                    "Invalid status '" + status.trim() + "'. Allowed values: " + String.join(", ", ALLOWED_EMPLOYEE_STATUSES) + ".");
        }

        if (currentStatus.equals(newStatus)) {
            return;
        }

        if ("INACTIVE".equals(currentStatus)) {
            throw new com.jeevantech.payroll.exception.ValidationException(INACTIVE_LOCKED_MESSAGE);
        }

        if (("ACTIVE".equals(currentStatus) || "APPROVED".equals(currentStatus)) &&
            ("PENDING".equals(newStatus) || "APPROVAL PENDING".equals(newStatus))) {
            throw new com.jeevantech.payroll.exception.ValidationException("Cannot change from Active/Approved to Approval Pending.");
        }

        if (("EXITED".equals(currentStatus) || "LEFT".equals(currentStatus)) &&
            !("EXITED".equals(newStatus) || "LEFT".equals(newStatus))) {
            throw new com.jeevantech.payroll.exception.ValidationException("Cannot change status of an exited employee. Reverse exit data first.");
        }

        if ("DRAFT".equals(currentStatus) && ("ACTIVE".equals(newStatus) || "APPROVED".equals(newStatus))) {
            List<String> missingFields = new ArrayList<>();
            if (emp.getFirstName() == null || emp.getFirstName().trim().isEmpty()) {
                if (emp.getEmpName() == null || emp.getEmpName().trim().isEmpty()) {
                    missingFields.add("Name");
                }
            }
            if (emp.getGender() == null || emp.getGender().isEmpty()) missingFields.add("Gender");
            if (emp.getDob() == null) missingFields.add("Date of Birth");
            
            if (!missingFields.isEmpty()) {
                throw new com.jeevantech.payroll.exception.ValidationException("Cannot activate employee. Missing: " + String.join(", ", missingFields));
            }
        }

        emp.setStatus(newStatus);
        empMasterRepository.save(emp);

        if ("INACTIVE".equals(newStatus)) {
            // Marking an employee Inactive revokes their login access.
            updateUserAccess(empNo, false, null);
        }
    }

    @Transactional
    public EmployeeResponse updateBasicInfo(String empNo, BasicInfoDTO basicInfo) {
        log.info("Updating basic info for employee: {}", empNo);
        EmpMaster employee = empMasterRepository.findById(empNo)
                .orElseThrow(() -> new EmployeeNotFoundException(empNo, "emp_no"));
        assertEditable(employee);

        if (basicInfo.getFirstName() != null) employee.setFirstName(basicInfo.getFirstName());
        if (basicInfo.getMiddleName() != null) employee.setMiddleName(basicInfo.getMiddleName());
        if (basicInfo.getLastName() != null) employee.setLastName(basicInfo.getLastName());
        boolean isDraft = employee.getStatus() == null || employee.getStatus().equalsIgnoreCase("DRAFT");
        if (basicInfo.getDob() != null) {
            if (!isDraft && employee.getDob() != null && !basicInfo.getDob().equals(employee.getDob())) {
                throw new com.jeevantech.payroll.exception.ValidationException("Cannot update DOB for non-draft employees.");
            }
            if (isDraft) {
                employee.setDob(basicInfo.getDob());
            }
        }

        if (basicInfo.getFirstName() != null) {
            String computed = basicInfo.getFirstName() 
                + (basicInfo.getLastName() != null ? " " + basicInfo.getLastName() : "");
            employee.setEmpName(computed);
        }

        if (basicInfo.getGenderId() != null || basicInfo.getGender() != null) {
            if (!isDraft) {
                String newGender = null;
                if (basicInfo.getGenderId() != null) {
                    MasterCommonLookup g = getLookup(basicInfo.getGenderId());
                    if (g != null) newGender = g.getLookupValue();
                } else {
                    newGender = basicInfo.getGender();
                }
                if (newGender != null && employee.getGender() != null && !newGender.equals(employee.getGender())) {
                    throw new com.jeevantech.payroll.exception.ValidationException("Cannot update gender for non-draft employees.");
                }
            } else {
                if (basicInfo.getGenderId() != null) {
                    MasterCommonLookup g = getLookup(basicInfo.getGenderId());
                    if (g != null) employee.setGender(g.getLookupValue());
                } else if (basicInfo.getGender() != null) {
                    employee.setGender(basicInfo.getGender());
                }
            }
        }

        if (basicInfo.getMaritalStatusId() != null) {
            MasterCommonLookup m = getLookup(basicInfo.getMaritalStatusId());
            if (m != null) employee.setMaritalStatus(m.getLookupValue());
        } else if (basicInfo.getMaritalStatus() != null) {
            employee.setMaritalStatus(basicInfo.getMaritalStatus());
        }

        if (basicInfo.getNationalityId() != null || basicInfo.getNationality() != null) {
            if (!isDraft) {
                MasterCommonLookup newNationality = null;
                if (basicInfo.getNationalityId() != null) {
                    newNationality = getLookupByCategory(basicInfo.getNationalityId(), "NATION", "nationality");
                } else if (basicInfo.getNationality() != null) {
                    newNationality = getLookupByValue("NATION", basicInfo.getNationality());
                }
                if (newNationality != null && employee.getNationality() != null && !newNationality.getLookupId().equals(employee.getNationality().getLookupId())) {
                    throw new com.jeevantech.payroll.exception.ValidationException("Cannot update nationality for non-draft employees.");
                }
            } else {
                if (basicInfo.getNationalityId() != null) {
                    employee.setNationality(getLookupByCategory(basicInfo.getNationalityId(), "NATION", "nationality"));
                } else if (basicInfo.getNationality() != null) {
                    employee.setNationality(getLookupByValue("NATION", basicInfo.getNationality()));
                }
            }
        }

        if (basicInfo.getMotherTongueId() != null) {
            employee.setMotherTongue(getLookupByCategory(basicInfo.getMotherTongueId(), "LANG", "motherTongue"));
        } else if (basicInfo.getMotherTongue() != null) {
            employee.setMotherTongue(getLookupByValue("LANG", basicInfo.getMotherTongue()));
        }

        if (basicInfo.getReligionId() != null) {
            employee.setReligionLookup(getLookupByCategory(basicInfo.getReligionId(), "RELIGION", "religion"));
        }

        // Handle Recommendation
        if (basicInfo.getRecommendationId() != null) {
            employee.setRecommendationId(basicInfo.getRecommendationId());
        } else if (basicInfo.getRecommendationId() == null && basicInfo.getRecommendation() == null) {
            // Allow clearing the recommendation
            employee.setRecommendationId(null);
        }

        handleEmployeeRoles(employee, basicInfo.getRoleIds());

        if (basicInfo.getIsUser() != null) {
            updateUserAccess(empNo, basicInfo.getIsUser(), null);
        }

        if (basicInfo.getPhoto() != null) {
            employee.setPhoto(basicInfo.getPhoto());
        }
        if (basicInfo.getFamilyPhoto() != null) {
            employee.setFamilyPhoto(basicInfo.getFamilyPhoto());
        }

        EmpMaster savedEmployee = empMasterRepository.save(employee);

        // Keep auth_user roles in sync when role assignment changes in basic info.
        // View endpoint prefers user roles, so without this sync UI appears unchanged.
        if (basicInfo.getRoleIds() != null) {
            authUserRepository.findByEmployee_EmpNo(empNo).ifPresent(user -> {
                Set<AuthRole> roles = basicInfo.getRoleIds().isEmpty() 
                        ? new HashSet<>() 
                        : new HashSet<>(roleRepository.findAllById(basicInfo.getRoleIds()));
                SupportProtection.requireAssignable(roles);
                user.setRoles(roles);
                authUserRepository.save(user);
                principalLoader.evict(user.getUsername());
            });
        }

        return buildEmployeeResponse(savedEmployee);
    }

    @Transactional
    public EmployeeResponse updateJobInfo(String empNo, JobDetailDTO jobDetail) {
        log.info("Updating job info for employee: {}", empNo);
        EmpMaster employee = empMasterRepository.findById(empNo)
                .orElseThrow(() -> new EmployeeNotFoundException(empNo, "emp_no"));
        assertEditable(employee);
        jobService.saveJobDetail(employee, jobDetail);
        return buildEmployeeResponse(empMasterRepository.save(employee));
    }

    @Transactional
    public EmployeeResponse updateBenefitInfo(String empNo, BenefitDetailDTO benefitDetail) {
        log.info("Updating benefit info for employee: {}", empNo);
        EmpMaster employee = empMasterRepository.findById(empNo)
                .orElseThrow(() -> new EmployeeNotFoundException(empNo, "emp_no"));
        assertEditable(employee);
        benefitService.saveBenefitDetail(employee, benefitDetail);
        return buildEmployeeResponse(empMasterRepository.save(employee));
    }

    @Transactional
    public EmployeeResponse updateContactInfo(String empNo, List<ContactDetailDTO> contactDetails) {
        log.info("Updating contact info for employee: {}", empNo);
        EmpMaster employee = empMasterRepository.findById(empNo)
                .orElseThrow(() -> new EmployeeNotFoundException(empNo, "emp_no"));
        assertEditable(employee);
        
        // Get old email before update (from primary contact)
        String oldEmail = null;
        EmpContactDetail primaryContact = employee.getPrimaryContact();
        if (primaryContact != null && primaryContact.getEmailId() != null) {
            oldEmail = primaryContact.getEmailId().toLowerCase().trim();
        }
        
        // Update contact details
        contactService.saveContactDetails(employee, contactDetails);
        
        // Save the updated employee to persist contact changes
        EmpMaster savedEmployee = empMasterRepository.save(employee);
        
        // Sync email with auth_user if email changed
        syncEmailWithAuthUser(savedEmployee, oldEmail);
        
        return buildEmployeeResponse(savedEmployee);
    }

    @Transactional
    public EmployeeResponse updateFitnessInfo(String empNo, FitnessDetailDTO fitnessDetail) {
        log.info("Updating fitness info for employee: {}", empNo);
        EmpMaster employee = empMasterRepository.findById(empNo)
                .orElseThrow(() -> new EmployeeNotFoundException(empNo, "emp_no"));
        assertEditable(employee);
        fitnessService.saveFitnessDetail(employee, fitnessDetail);
        return buildEmployeeResponse(empMasterRepository.save(employee));
    }

    @Transactional
    public EmployeeResponse updateBankInfo(String empNo, List<BankDetailDTO> bankDetails) {
        log.info("Updating bank info for employee: {}", empNo);
        EmpMaster employee = empMasterRepository.findById(empNo)
                .orElseThrow(() -> new EmployeeNotFoundException(empNo, "emp_no"));
        assertEditable(employee);
        bankService.saveBankDetails(employee, bankDetails);
        return buildEmployeeResponse(empMasterRepository.save(employee));
    }

    @Transactional
    public EmployeeResponse updateKycInfo(String empNo, List<KycDetailDTO> kycDetails) {
        log.info("Updating KYC info for employee: {}", empNo);
        EmpMaster employee = empMasterRepository.findById(empNo)
                .orElseThrow(() -> new EmployeeNotFoundException(empNo, "emp_no"));
        assertEditable(employee);
        kycService.saveKycDetails(employee, kycDetails);
        return buildEmployeeResponse(empMasterRepository.save(employee));
    }

    @Transactional
    public EmployeeResponse updateEducationInfo(String empNo, List<EducationDetailDTO> educationDetails) {
        log.info("Updating education info for employee: {}", empNo);
        EmpMaster employee = empMasterRepository.findById(empNo)
                .orElseThrow(() -> new EmployeeNotFoundException(empNo, "emp_no"));
        assertEditable(employee);
        educationService.saveEducationDetails(employee, educationDetails);
        return buildEmployeeResponse(empMasterRepository.save(employee));
    }

    @Transactional
    public EmployeeResponse updateExperienceInfo(String empNo, List<ExperienceDetailDTO> experienceDetails) {
        log.info("Updating experience info for employee: {}", empNo);
        EmpMaster employee = empMasterRepository.findById(empNo)
                .orElseThrow(() -> new EmployeeNotFoundException(empNo, "emp_no"));
        assertEditable(employee);
        experienceService.saveExperienceDetails(employee, experienceDetails);
        return buildEmployeeResponse(empMasterRepository.save(employee));
    }

    @Transactional
    public EmployeeResponse updateFamilyInfo(String empNo, List<FamilyDetailDTO> familyDetails) {
        log.info("Updating family info for employee: {}", empNo);
        EmpMaster employee = empMasterRepository.findById(empNo)
                .orElseThrow(() -> new EmployeeNotFoundException(empNo, "emp_no"));
        assertEditable(employee);
        familyService.saveFamilyDetails(employee, familyDetails);
        return buildEmployeeResponse(empMasterRepository.save(employee));
    }

    /**
     * Delete an employee.
     */
    @Transactional
    public void deleteEmployee(String empNo) {
        log.info("Deleting employee: {}", empNo);

        if (!empMasterRepository.existsByEmpNo(empNo)) {
            throw new EmployeeNotFoundException(empNo, "emp_no");
        }

        // The fitness and benefit rows used to be removed by a cascade from EmpMaster.
        fitnessService.deleteFor(empNo);
        benefitService.deleteFor(empNo);
        empMasterRepository.deleteById(empNo);
        log.info("Employee deleted successfully: {}", empNo);
    }

    // ==================== Private Helper Methods ====================

    // validateDuplicates() has been extracted to
    // EmployeeValidationService.validateUniqueContactDetails()

    /**
     * NOTE: Employee completeness (required fields: name, gender, DOB, job details,
     * contact)
     * is now enforced declaratively via Spring Validation Groups in
     * {@code EmployeeController}.
     *
     * <ul>
     * <li>Full saves (POST /employees, PUT /employees/{empNo}) use
     * {@code @Validated(ValidationGroups.FullSave.class)} — all @NotNull
     * / @NotBlank
     * constraints fire before this service method is ever called.</li>
     * <li>Draft saves (POST /employees/draft) use
     * {@code @Validated(ValidationGroups.DraftSave.class)} — required-field
     * constraints
     * are skipped; format constraints still apply.</li>
     * </ul>
     *
     * The manual {@code isEmployeeComplete()} method has been removed in favour of
     * this
     * declarative approach to eliminate duplication and reduce maintenance burden.
     */

    private EmpMaster buildEmployeeMaster(CreateEmployeeRequest request) {
        String resolvedEmpNo = request.getEmpNo() != null ? request.getEmpNo() : request.getEmployeeNo();

        // For draft saves, load existing entity so we only patch provided fields
        // This prevents null values from overwriting valid DB data and avoids NOT NULL
        // violations
        boolean isExistingEmployee = empMasterRepository.existsByEmpNo(resolvedEmpNo);
        EmpMaster employee;

        if (isExistingEmployee) {
            // Load existing and patch only non-null fields
            employee = empMasterRepository.findById(resolvedEmpNo)
                    .orElseThrow(() -> new EmployeeNotFoundException(resolvedEmpNo, "emp_no"));
            applyPatchToEmployee(employee, request);
        } else {
            // New employee — build from scratch
            employee = buildNewEmployee(resolvedEmpNo, request);
        }

        // Always update status with validation
        if (request.getStatus() != null) {
            // Validate status transition: Cannot change from APPROVED/ACTIVE to PENDING
            String currentStatus = employee.getStatus();
            String newStatus = request.getStatus();

            // Delegate status-transition rule to EmployeeValidationService
            employeeValidationService.validateStatusTransition(currentStatus, newStatus);
            employee.setStatus(request.getStatus());
        } else if (!isExistingEmployee) {
            if (Boolean.TRUE.equals(request.getIsDraft())) {
                employee.setStatus("DRAFT");
            } else {
                employee.setStatus("ACTIVE");
            }
        }

        return employee;
    }

    /**
     * Patch an existing EmpMaster entity with only the non-null fields from the
     * request.
     */
    private void applyPatchToEmployee(EmpMaster employee, CreateEmployeeRequest request) {
        // Resolve emp_name
        if (request.getEmpName() != null) {
            employee.setEmpName(request.getEmpName());
        } else if (request.getFirstName() != null) {
            String fName = request.getFirstName() != null ? request.getFirstName() : employee.getFirstName();
            String lName = request.getLastName() != null ? request.getLastName() : employee.getLastName();
            String computed = fName + (lName != null ? " " + lName : "");
            employee.setEmpName(computed);
        }

        if (request.getFirstName() != null)
            employee.setFirstName(request.getFirstName());
        if (request.getMiddleName() != null)
            employee.setMiddleName(request.getMiddleName());
        if (request.getLastName() != null)
            employee.setLastName(request.getLastName());
        if (request.getPhoto() != null)
            employee.setPhoto(request.getPhoto());
        if (request.getFamilyPhoto() != null)
            employee.setFamilyPhoto(request.getFamilyPhoto());
        if (request.getDob() != null)
            employee.setDob(request.getDob());

        // Gender
        if (request.getGenderId() != null) {
            MasterCommonLookup g = getLookup(request.getGenderId());
            if (g != null) employee.setGender(g.getLookupValue());
        } else if (request.getGender() != null) {
            employee.setGender(request.getGender());
        }

        // Marital Status
        if (request.getMaritalStatusId() != null) {
            MasterCommonLookup m = getLookup(request.getMaritalStatusId());
            if (m != null) employee.setMaritalStatus(m.getLookupValue());
        } else if (request.getMaritalStatus() != null) {
            employee.setMaritalStatus(request.getMaritalStatus());
        }

        // Nationality
        if (request.getNationalityId() != null) {
            employee.setNationality(getLookupByCategory(request.getNationalityId(), "NATION", "nationality"));
        } else if (request.getNationality() != null && !request.getNationality().trim().isEmpty()
                && !request.getNationality().equals("*")) {
            try {
                employee.setNationality(getLookupByValue("NATION", request.getNationality()));
            } catch (ResourceNotFoundException e) {
                log.warn("Nationality lookup not found for value: {}, skipping", request.getNationality());
            }
        }

        // Mother Tongue
        if (request.getMotherTongueId() != null) {
            employee.setMotherTongue(getLookupByCategory(request.getMotherTongueId(), "LANG", "motherTongue"));
        } else if (request.getMotherTongue() != null && !request.getMotherTongue().trim().isEmpty()) {
            try {
                employee.setMotherTongue(getLookupByValue("LANG", request.getMotherTongue()));
            } catch (ResourceNotFoundException e) {
                log.warn("Mother tongue lookup not found for value: {}, skipping", request.getMotherTongue());
            }
        }

        // Religion
        if (request.getReligionId() != null) {
            try {
                employee.setReligionLookup(getLookupByCategory(request.getReligionId(), "RELIGION", "religion"));
            } catch (ResourceNotFoundException e) {
                log.warn("Religion lookup not found for id: {}, skipping", request.getReligionId());
            }
        }

        // Recommendation
        if (request.getRecommendationId() != null) {
            employee.setRecommendationId(request.getRecommendationId());
        }

        // Handle Roles
        handleEmployeeRoles(employee, request.getRoleIds());
    }

    private void handleEmployeeRoles(EmpMaster employee, List<Integer> roleIds) {
        if (roleIds != null) {
            if (roleIds.isEmpty()) {
                employee.getRoles().clear();
                employee.setRoleIds(null);
            } else {
                Set<AuthRole> roles = new HashSet<>(roleRepository.findAllById(roleIds));
                SupportProtection.requireAssignable(roles);
                employee.setRoles(roles);

                // Store as comma-separated string in emp_master table
                String roleIdsStr = roleIds.stream()
                        .map(Object::toString)
                        .collect(Collectors.joining(","));
                employee.setRoleIds(roleIdsStr);
            }
        }
    }

    /** Build a brand-new EmpMaster from scratch (first-time creation). */
    private EmpMaster buildNewEmployee(String resolvedEmpNo, CreateEmployeeRequest request) {
        String resolvedEmpName = request.getEmpName();
        if (resolvedEmpName == null && request.getFirstName() != null) {
            resolvedEmpName = request.getFirstName()
                    + (request.getLastName() != null ? " " + request.getLastName() : "");
        }

        EmpMaster.EmpMasterBuilder builder = EmpMaster.builder()
                .empNo(resolvedEmpNo)
                .empName(resolvedEmpName)
                .firstName(request.getFirstName())
                .middleName(request.getMiddleName())
                .lastName(request.getLastName())
                .photo(request.getPhoto())
                .familyPhoto(request.getFamilyPhoto())
                .dob(request.getDob());

        // Handle Gender
        if (request.getGenderId() != null) {
            MasterCommonLookup g = getLookup(request.getGenderId());
            if (g != null) builder.gender(g.getLookupValue());
        } else {
            builder.gender(request.getGender());
        }

        // Handle Marital Status
        if (request.getMaritalStatusId() != null) {
            MasterCommonLookup m = getLookup(request.getMaritalStatusId());
            if (m != null) builder.maritalStatus(m.getLookupValue());
        } else {
            builder.maritalStatus(request.getMaritalStatus());
        }

        EmpMaster employee = builder.build();

        // Handle nationality
        if (request.getNationalityId() != null) {
            employee.setNationality(getLookupByCategory(request.getNationalityId(), "NATION", "nationality"));
        } else if (request.getNationality() != null && !request.getNationality().trim().isEmpty()
                && !request.getNationality().equals("*")) {
            try {
                employee.setNationality(getLookupByValue("NATION", request.getNationality()));
            } catch (ResourceNotFoundException e) {
                log.warn("Nationality lookup not found for value: {}, skipping", request.getNationality());
            }
        }

        // Handle mother tongue
        if (request.getMotherTongueId() != null) {
            employee.setMotherTongue(getLookupByCategory(request.getMotherTongueId(), "LANG", "motherTongue"));
        } else if (request.getMotherTongue() != null && !request.getMotherTongue().trim().isEmpty()) {
            try {
                employee.setMotherTongue(getLookupByValue("LANG", request.getMotherTongue()));
            } catch (ResourceNotFoundException e) {
                log.warn("Mother tongue lookup not found for value: {}, skipping", request.getMotherTongue());
            }
        }

        // Handle religion
        if (request.getReligionId() != null) {
            try {
                employee.setReligionLookup(getLookupByCategory(request.getReligionId(), "RELIGION", "religion"));
            } catch (ResourceNotFoundException e) {
                log.warn("Religion lookup not found for id: {}, skipping", request.getReligionId());
            }
        }

        // Handle recommendation
        if (request.getRecommendationId() != null) {
            employee.setRecommendationId(request.getRecommendationId());
        }

        // Handle Roles
        handleEmployeeRoles(employee, request.getRoleIds());

        return employee;
    }

    private void saveRelatedDetails(EmpMaster employee, CreateEmployeeRequest request) {
        // Fitness
        if (request.getFitnessDetail() != null) {
            fitnessService.saveFitnessDetail(employee, request.getFitnessDetail());
        } else if (request.getBloodGroup() != null) {
            fitnessService.saveFitnessDetailFromBloodGroup(employee, request.getBloodGroup());
        }

        // Contact details
        if (request.getContactDetails() != null && !request.getContactDetails().isEmpty()) {
            contactService.saveContactDetails(employee, request.getContactDetails());
        } else if (request.getContactDetail() != null) {
            request.getContactDetail().setAddressType("PERMANENT");
            request.getContactDetail().setIsPrimary(true);
            contactService.saveContactDetails(employee, List.of(request.getContactDetail()));
        }

        // Job
        if (request.getJobDetail() != null) {
            jobService.saveJobDetail(employee, request.getJobDetail());
        }

        // Bank
        if (request.getBankDetails() != null && !request.getBankDetails().isEmpty()) {
            bankService.saveBankDetails(employee, request.getBankDetails());
        } else if (request.getBankDetail() != null) {
            bankService.saveBankDetails(employee, List.of(request.getBankDetail()));
        }

        // Benefit
        if (request.getBenefitDetail() != null) {
            benefitService.saveBenefitDetail(employee, request.getBenefitDetail());
        }

        // Education
        if (request.getEducationDetails() != null) {
            educationService.saveEducationDetails(employee, request.getEducationDetails());
        }

        // Experience
        if (request.getExperienceDetails() != null) {
            experienceService.saveExperienceDetails(employee, request.getExperienceDetails());
        }

        // Family
        if (request.getFamilyDetails() != null) {
            familyService.saveFamilyDetails(employee, request.getFamilyDetails());
        }

        // KYC
        if (request.getKycDetails() != null) {
            kycService.saveKycDetails(employee, request.getKycDetails());
        }
    }

    /**
     * Create a user account for an employee if one doesn't already exist.
     * Username is set to the employee's email ID from contact details.
     * Default password is set to "Welcome@123" (user will be forced to change on
     * first login).
     * 
     * @param employee The employee entity (must have contact details loaded)
     * @param isUpdate Whether this is an update operation
     * @throws IllegalStateException if email ID is not available
     */
    private void createUserAccountForEmployee(EmpMaster employee, boolean isUpdate, List<Integer> roleIds, String password) {
        // Resolve roleIds: prioritize employee.getRoles(), fallback to request roleIds,
        // then default to WORKER
        List<Integer> resolvedRoleIds = new ArrayList<>();
        if (employee.getRoles() != null && !employee.getRoles().isEmpty()) {
            resolvedRoleIds = employee.getRoles().stream()
                    .map(AuthRole::getRoleId)
                    .collect(Collectors.toList());
        } else if (roleIds != null && !roleIds.isEmpty()) {
            resolvedRoleIds = roleIds;
        }

        if (resolvedRoleIds.isEmpty()) {
            log.info("No roles found for employee {}. Defaulting to WORKER role.", employee.getEmpNo());
            resolvedRoleIds = roleRepository.findByRoleCodeIgnoreCase("WORKER")
                    .map(role -> List.of(role.getRoleId()))
                    .orElseGet(() -> {
                        log.warn("WORKER role not found in database. User will be created with no roles.");
                        return List.of();
                    });
        }

        // Check if user already exists
        Optional<AuthUser> existingUserOpt = authUserRepository.findByEmployee_EmpNo(employee.getEmpNo());
        if (existingUserOpt.isPresent()) {
            AuthUser user = existingUserOpt.get();
            log.info("User account already exists for employee: {}. Updating user roles to match: {}",
                    employee.getEmpNo(), resolvedRoleIds);

            Set<AuthRole> roles = new HashSet<>(roleRepository.findAllById(resolvedRoleIds));
            SupportProtection.requireAssignable(roles);
            user.setRoles(roles);
            authUserRepository.save(user);
            principalLoader.evict(user.getUsername());

            // Sync user_id back to Employee Master if not already set
            if (employee.getUserId() == null) {
                employee.setUserId(user.getUserId());
                empMasterRepository.save(employee);
            }
            return;
        }

        // Fetch email from primary contact
        EmpContactDetail primaryContact = employee.getPrimaryContact();
        if (primaryContact == null || primaryContact.getEmailId() == null
                || primaryContact.getEmailId().trim().isEmpty()) {
            log.error("Cannot create user account for employee {}: Email ID not found in contact details",
                    employee.getEmpNo());
            throw new com.jeevantech.payroll.exception.ValidationException(
                    "Email ID is required to create user account for employee " + employee.getEmpNo());
        }

        String emailId = primaryContact.getEmailId().toLowerCase().trim();

        // Validate email format
        if (!emailId.matches("^[A-Za-z0-9+_.-]+@(.+)$")) {
            log.error("Invalid email format for employee {}: {}", employee.getEmpNo(), emailId);
            throw new com.jeevantech.payroll.exception.ValidationException("Invalid email format: " + emailId);
        }

        // STRICT VALIDATION: Check if username already exists
        if (authUserRepository.existsByUsername(emailId)) {
            log.error("Cannot create user account: Email {} is already in use by another user", emailId);
            throw new DuplicateResourceException("The email '" + emailId
                    + "' is already used as a login username. Use a different email or turn off login access.");
        }

        // Use email as username directly
        String username = emailId;

        String finalPassword = (password != null && !password.trim().isEmpty()) ? password : "Welcome@123";

        // Create user request with default password and resolved roles
        CreateUserRequest userRequest = CreateUserRequest.builder()
                .empNo(employee.getEmpNo())
                .username(username)
                .password(finalPassword) // User will be forced to change
                .roleIds(resolvedRoleIds.isEmpty() ? null : resolvedRoleIds)
                .build();

        // Create the user account
        UserResponse userResponse = userManagementService.createUser(userRequest);

        // Update Employee with UserId (Bi-directional sync)
        employee.setUserId(userResponse.getUserId());
        empMasterRepository.save(employee);

        log.info("User account created successfully for employee: {} with username: {} and roles: {}",
                employee.getEmpNo(), username, resolvedRoleIds);
    }

    /**
     * Sync email changes from emp_contact_detail to auth_user.
     * When an employee's email is updated in the contact details, this method ensures
     * the auth_user.username is also updated so the user can login with the new email.
     *
     * @param employee The employee with updated contact details
     * @param oldEmail The old email before the update (null if first time updating)
     */
    private void syncEmailWithAuthUser(EmpMaster employee, String oldEmail) {
        // Check if employee has an auth user account
        Optional<AuthUser> authUserOpt = authUserRepository.findByEmployee_EmpNo(employee.getEmpNo());
        if (authUserOpt.isEmpty()) {
            log.debug("No auth user found for employee {}. Skipping username sync.", employee.getEmpNo());
            return;
        }

        // Get new email from primary contact
        EmpContactDetail primaryContact = employee.getPrimaryContact();
        if (primaryContact == null || primaryContact.getEmailId() == null || 
            primaryContact.getEmailId().trim().isEmpty()) {
            log.warn("Cannot sync email for employee {}: Primary contact email is empty", 
                    employee.getEmpNo());
            return;
        }

        String newEmail = primaryContact.getEmailId().toLowerCase().trim();

        // If email hasn't changed, no need to sync
        if (oldEmail != null && oldEmail.equals(newEmail)) {
            log.debug("Email unchanged for employee {}. No sync needed.", employee.getEmpNo());
            return;
        }

        // Validate new email format
        if (!newEmail.matches("^[A-Za-z0-9+_.-]+@(.+)$")) {
            log.error("Cannot sync email for employee {}: Invalid email format: {}", 
                    employee.getEmpNo(), newEmail);
            throw new com.jeevantech.payroll.exception.ValidationException("Invalid email format: " + newEmail);
        }

        AuthUser authUser = authUserOpt.get();

        // Check if new email is already used by another user (excluding current user)
        Optional<AuthUser> existingUser = authUserRepository.findByUsername(newEmail);
        if (existingUser.isPresent() && !existingUser.get().getUserId().equals(authUser.getUserId())) {
            log.error("Cannot sync email for employee {}: Email {} is already in use by another user", 
                    employee.getEmpNo(), newEmail);
            throw new DuplicateResourceException("The email '" + newEmail
                    + "' is already used as a login username by another user.");
        }

        // Update the username
        String oldUsername = authUser.getUsername();
        authUser.setUsername(newEmail);
        authUserRepository.save(authUser);

        log.info("Successfully synced email for employee {}: {} -> {}", 
                employee.getEmpNo(), oldUsername, newEmail);
    }

    private void initializeLazyCollections(EmpMaster employee) {
        org.hibernate.Hibernate.initialize(employee.getJobDetail());
        org.hibernate.Hibernate.initialize(employee.getContactDetails());
        org.hibernate.Hibernate.initialize(employee.getBankDetails());

        // Initialize bank relationship for each bank detail to load bank name
        if (employee.getBankDetails() != null) {
            employee.getBankDetails().forEach(bankDetail -> {
                if (bankDetail.getBank() != null) {
                    org.hibernate.Hibernate.initialize(bankDetail.getBank());
                }
            });
        }

        org.hibernate.Hibernate.initialize(employee.getEducationDetails());
        org.hibernate.Hibernate.initialize(employee.getExperienceDetails());
        org.hibernate.Hibernate.initialize(employee.getFamilyDetails());
        org.hibernate.Hibernate.initialize(employee.getKycDetails());
        org.hibernate.Hibernate.initialize(employee.getRoles());
    }

    // ==================== Lookup Helpers ====================

    private MasterCommonLookup getLookup(Integer lookupId) {
        Optional<MasterCommonLookup> opt = lookupRepository.findById(lookupId);
        if (opt.isEmpty()) {
            log.warn("Lookup not found for id: {} — skipping field update", lookupId);
            return null;
        }
        return opt.get();
    }

    private MasterCommonLookup getLookupByCategory(Integer lookupId, String expectedCategory, String fieldName) {
        Optional<MasterCommonLookup> opt = lookupRepository.findById(lookupId);
        if (opt.isEmpty()) {
            log.warn("Lookup not found for {} id: {} — skipping field update", fieldName, lookupId);
            return null;
        }
        MasterCommonLookup lookup = opt.get();
        if (!expectedCategory.equals(lookup.getCategoryCode())) {
            log.warn("Lookup id {} belongs to category '{}' but expected '{}' for field '{}' — skipping",
                    lookupId, lookup.getCategoryCode(), expectedCategory, fieldName);
            return null;
        }
        return lookup;
    }

    private MasterCommonLookup getLookupByValue(String categoryCode, String lookupValue) {
        return lookupRepository.findByCategoryCodeAndLookupValue(categoryCode, lookupValue)
                .orElseThrow(() -> new ResourceNotFoundException("Lookup", "categoryCode=" + categoryCode + ", value",
                        lookupValue));
    }

    // ==================== Response Builders ====================

    private EmployeeResponse buildEmployeeResponse(EmpMaster employee) {
        String[] nameParts = employee.getEmpName().split(" ", 2);
        String fName = nameParts[0];
        String lName = nameParts.length > 1 ? nameParts[1] : "";

        EmployeeResponse response = EmployeeResponse.builder()
                .empNo(employee.getEmpNo())
                .empName(employee.getEmpName())
                .status(employee.getStatus())
                .firstName(fName)
                .lastName(lName)
                .photo(fileStorageService.toPresignedUrl(employee.getPhoto()))
                .gender(employee.getGender())
                .dob(employee.getDob())
                .maritalStatus(employee.getMaritalStatus())
                .build();

        // Reverse lookups for IDs
        if (employee.getGender() != null) {
            lookupRepository.findByCategoryCodeAndLookupValue("GENDER", employee.getGender())
                    .ifPresent(l -> response.setGenderId(l.getLookupId()));
        }
        if (employee.getMaritalStatus() != null) {
            lookupRepository.findByCategoryCodeAndLookupValue("MARITAL_STATUS", employee.getMaritalStatus())
                    .ifPresent(l -> response.setMaritalStatusId(l.getLookupId()));
        }

        if (employee.getNationality() != null) {
            response.setNationality(employee.getNationality().getLookupValue());
            response.setNationalityId(employee.getNationality().getLookupId());
        }

        if (employee.getRecommendationId() != null) {
            response.setRecommendationId(employee.getRecommendationId());
            recommendationRepository.findById(employee.getRecommendationId())
                .ifPresent(rec -> response.setRecommendation(rec.getName()));
        }
        if (employee.getMotherTongue() != null) {
            response.setMotherTongue(employee.getMotherTongue().getLookupValue());
            response.setMotherTongueId(employee.getMotherTongue().getLookupId());
        }
        if (employee.getReligionLookup() != null) {
            response.setReligion(employee.getReligionLookup().getLookupValue());
            response.setReligionId(employee.getReligionLookup().getLookupId());
        }

        // Delegate to specialized services for building responses
        response.setFitnessDetail(fitnessService.buildFitnessResponse(fitnessService.findFor(employee.getEmpNo())));
        response.setJobDetail(jobService.buildJobResponse(employee.getJobDetail()));
        response.setBenefitDetail(benefitService.buildBenefitResponse(benefitService.findFor(employee.getEmpNo())));

        // Contact details
        if (employee.getContactDetails() != null && !employee.getContactDetails().isEmpty()) {
            response.setContactDetails(contactService.buildContactResponses(employee.getContactDetails()));
            response.setContactDetail(contactService.buildContactResponse(employee.getPrimaryContact()));
        }

        // Bank details
        if (employee.getBankDetails() != null && !employee.getBankDetails().isEmpty()) {
            response.setBankDetails(bankService.buildBankResponses(employee.getBankDetails()));
            response.setBankDetail(bankService.buildBankResponse(employee.getPrimaryBankAccount()));
        }

        // Education
        if (employee.getEducationDetails() != null && !employee.getEducationDetails().isEmpty()) {
            response.setEducationDetails(educationService.buildEducationResponses(employee.getEducationDetails()));
        }

        // Experience
        if (employee.getExperienceDetails() != null && !employee.getExperienceDetails().isEmpty()) {
            response.setExperienceDetails(experienceService.buildExperienceResponses(employee.getExperienceDetails()));
        }

        // Family
        if (employee.getFamilyDetails() != null && !employee.getFamilyDetails().isEmpty()) {
            response.setFamilyDetails(familyService.buildFamilyResponses(employee.getFamilyDetails()));
        }

        // KYC
        if (employee.getKycDetails() != null && !employee.getKycDetails().isEmpty()) {
            response.setKycDetails(kycService.buildKycResponses(employee.getKycDetails()));
        }

        // Check if user account exists for this employee
        authUserRepository.findByEmployee_EmpNo(employee.getEmpNo())
                .ifPresent(user -> {
                    response.setIsUser(true);
                    response.setUserId(user.getUserId());
                });

        if (response.getIsUser() == null) {
            response.setIsUser(false);
        }

        // Add roles from EmpMaster
        if (employee.getRoles() != null) {
            response.setRoleIds(employee.getRoles().stream()
                    .map(AuthRole::getRoleId)
                    .collect(Collectors.toList()));
        }

        return response;
    }

    /** Recommendation name for a single employee. Only used on single-employee view paths. */
    private String resolveRecommendationName(Integer recommendationId) {
        if (recommendationId == null) return null;
        return recommendationRepository.findById(recommendationId)
                .map(com.jeevantech.payroll.entity.master.MasterRecommendation::getName)
                .orElse(null);
    }

    private EmployeeSummaryResponse buildEmployeeSummary(EmpMaster employee,
            com.jeevantech.payroll.entity.employee.EmpWorkGradeAssignment grade) {
        EmployeeSummaryResponse.EmployeeSummaryResponseBuilder builder = EmployeeSummaryResponse.builder()
                .empNo(employee.getEmpNo())
                .empName(employee.getEmpName())
                .status(employee.getStatus())
                .gender(employee.getGender())
                .dob(employee.getDob())
                .photo(fileStorageService.toPresignedUrl(employee.getPhoto()));

        if (employee.getJobDetail() != null) {
            builder.dateOfJoining(employee.getJobDetail().getDateOfJoining());
            if (employee.getJobDetail().getDepartment() != null) {
                builder.department(employee.getJobDetail().getDepartment().getLookupValue());
            }
            if (employee.getJobDetail().getDivision() != null) {
                builder.division(employee.getJobDetail().getDivision().getLookupValue());
            }
            if (employee.getJobDetail().getDesignation() != null) {
                builder.designation(employee.getJobDetail().getDesignation().getLookupValue());
            }
            if (employee.getJobDetail().getAccommodation() != null) {
                builder.accommodation(employee.getJobDetail().getAccommodation().getLookupValue());
            }
            if (employee.getJobDetail().getBranch() != null) {
                builder.branchName(employee.getJobDetail().getBranch().getBranchName())
                        .branchCode(employee.getJobDetail().getBranch().getBranchCode())
                        .branchId(employee.getJobDetail().getBranch().getBranchId());
            }
            if (employee.getJobDetail().getSalaryCategory() != null) {
                builder.salaryCategoryName(employee.getJobDetail().getSalaryCategory().getCategoryName());
            }

            // Reporting Managers for Summary
            String allManagers = "";
            if (employee.getJobDetail().getReportingManagers() != null) {
                allManagers = employee.getJobDetail().getReportingManagers().stream()
                        .map(rm -> rm.getManager().getEmpName())
                        .collect(Collectors.joining(", "));
            }
            builder.reportingTo(allManagers);
        }

        if (grade != null) {
            builder.gradeSalary(grade.getTotalSalary());
            if (grade.getWorkGrade() != null) {
                builder.gradeAssigned(grade.getWorkGrade().getGrade());
            }
        }

        EmpContactDetail contact = employee.getPrimaryContact();
        if (contact != null) {
            builder.email(contact.getEmailId())
                    .mobileNo(contact.getMobileNo());
        }

        return builder.build();
    }

    private ViewEmployeeResponse mapToViewResponse(EmpMaster employee) {
        // Roles
        List<Integer> employeeRoleIds = employee.getRoles().stream()
                .map(AuthRole::getRoleId)
                .collect(Collectors.toList());
        List<String> employeeRoleNames = employee.getRoles().stream()
                .map(AuthRole::getRoleCode)
                .collect(Collectors.toList());
        List<String> employeeRoleDisplayNames = collectRoleDisplayNames(employee.getRoles());

        ViewEmployeeResponse.EmployeeBasicView basic = ViewEmployeeResponse.EmployeeBasicView.builder()
                .employeeNo(employee.getEmpNo())
                .empName(employee.getEmpName())
                .status(employee.getStatus())
                .employeePhotoId(fileStorageService.toPresignedUrl(employee.getPhoto()))
                .familyPhoto(fileStorageService.toPresignedUrl(employee.getFamilyPhoto()))
                .firstName(employee.getFirstName())
                .middleName(employee.getMiddleName())
                .lastName(employee.getLastName())
                .gender(employee.getGender())
                .dateOfBirth(employee.getDob() != null ? employee.getDob().toString() : null)
                .maritalStatus(employee.getMaritalStatus())
                .nationality(employee.getNationality() != null ? employee.getNationality().getLookupValue() : null)
                .motherTongue(employee.getMotherTongue() != null ? employee.getMotherTongue().getLookupValue() : null)
                .genderId(null) // Not stored in entity as ID
                .maritalStatusId(null) // Not stored in entity as ID
                .nationalityId(employee.getNationality() != null ? employee.getNationality().getLookupId() : null)
                .recommendationId(employee.getRecommendationId())
                .recommendation(resolveRecommendationName(employee.getRecommendationId()))
                .motherTongueId(employee.getMotherTongue() != null ? employee.getMotherTongue().getLookupId() : null)
                .religionId(employee.getReligionLookup() != null ? employee.getReligionLookup().getLookupId() : null)
                .religion(employee.getReligionLookup() != null ? employee.getReligionLookup().getLookupValue() : null)
                .isUser(employee.getUserId() != null)
                .userId(employee.getUserId())
                .roleIds(employeeRoleIds)
                .roleNames(employeeRoleNames)
                .roleDisplayNames(employeeRoleDisplayNames)
                .build();
        if (employee.getGender() != null) {
            lookupRepository.findByCategoryCodeAndLookupValue("GENDER", employee.getGender())
                    .ifPresent(l -> basic.setGenderId(l.getLookupId()));
        }
        if (employee.getMaritalStatus() != null) {
            lookupRepository.findByCategoryCodeAndLookupValue("MARITAL_STATUS", employee.getMaritalStatus())
                    .ifPresent(l -> basic.setMaritalStatusId(l.getLookupId()));
        }

        // Check if user account exists for this employee
        authUserRepository.findByEmployee_EmpNo(employee.getEmpNo())
                .ifPresent(user -> {
                    basic.setIsUser(true);
                    basic.setUserId(user.getUserId());
                    basic.setIs2faEnabled(user.getIs2faEnabled());
                    // Set hashpassword: 1 if user exists and has a passwordHash, 0 otherwise
                    basic.setHashpassword(
                            (user.getPasswordHash() != null && !user.getPasswordHash().isEmpty()) ? 1 : 0);

                    // Populate role IDs
                    if (user.getRoles() != null && !user.getRoles().isEmpty()) {
                        basic.setRoleIds(user.getRoles().stream()
                                .map(AuthRole::getRoleId)
                                .collect(Collectors.toList()));
                        basic.setRoleNames(user.getRoles().stream()
                                .map(AuthRole::getRoleCode)
                                .collect(Collectors.toList()));
                        basic.setRoleDisplayNames(collectRoleDisplayNames(user.getRoles()));
                    }
                });

        if (basic.getIsUser() == null) {
            basic.setIsUser(false);
            basic.setHashpassword(0); // No user means no password
        }

        // Merge Contact Info into Basic
        EmpContactDetail primaryContact = employee.getPrimaryContact();
        if (primaryContact != null) {
            basic.setEmailId(primaryContact.getEmailId());
            basic.setResEmailId(primaryContact.getResEmailId()); // Fixed: was missing
            basic.setMobile(primaryContact.getMobileNo());
            basic.setMobileCountryCode("+91");
            basic.setAltMobile(primaryContact.getResMobileNo());
            basic.setResMobileNo(primaryContact.getResMobileNo());
            basic.setAltMobileCountryCode("+91");
        }

        // Fitness
        ViewEmployeeResponse.FitnessView fitness = null;
        EmpFitnessDetail fd = fitnessService.findFor(employee.getEmpNo());
        if (fd != null) {
            fitness = ViewEmployeeResponse.FitnessView.builder()
                    .bloodGroup(fd.getBloodGroup() != null ? fd.getBloodGroup().getLookupValue() : null)
                    .height(fd.getHeight())
                    .weight(fd.getWeight())
                    .identificationMark1(fd.getIdMark1())
                    .identificationMark2(fd.getIdMark2())
                    .physicalChallenge(fd.getPhysicalChallenge() != null && fd.getPhysicalChallenge() ? "Yes" : "No")
                    .handicapCategory(
                            fd.getHandicapCategory() != null ? fd.getHandicapCategory().getLookupValue() : null)
                    .bloodGroupId(fd.getBloodGroup() != null ? fd.getBloodGroup().getLookupId() : null)
                    .handicapCatId(fd.getHandicapCategory() != null ? fd.getHandicapCategory().getLookupId() : null)
                    .build();
        }

        // Job
        ViewEmployeeResponse.JobView job = null;
        if (employee.getJobDetail() != null) {
            EmpJobDetail jd = employee.getJobDetail();
            ViewEmployeeResponse.JobView.JobViewBuilder jobBuilder = ViewEmployeeResponse.JobView.builder()
                    .dateOfJoining(jd.getDateOfJoining() != null ? jd.getDateOfJoining().toString() : null)
                    .category(jd.getCategory() != null ? jd.getCategory().getLookupValue() : null)
                    .division(jd.getDivision() != null ? jd.getDivision().getLookupValue() : null)
                    .department(jd.getDepartment() != null ? jd.getDepartment().getLookupValue() : null)
                    .designation(jd.getDesignation() != null ? jd.getDesignation().getLookupValue() : null)
                    .branchName(jd.getBranch() != null ? jd.getBranch().getBranchName() : null)
                    .branchCode(jd.getBranch() != null ? jd.getBranch().getBranchCode() : null)
                    .categoryId(jd.getCategory() != null ? jd.getCategory().getLookupId() : null)
                    .divisionId(jd.getDivision() != null ? jd.getDivision().getLookupId() : null)
                    .departmentId(jd.getDepartment() != null ? jd.getDepartment().getLookupId() : null)
                    .designationId(jd.getDesignation() != null ? jd.getDesignation().getLookupId() : null)
                    .branchId(jd.getBranch() != null ? jd.getBranch().getBranchId() : null)
                    .salaryCategoryName(
                            jd.getSalaryCategory() != null ? jd.getSalaryCategory().getCategoryName() : null)
                    .salaryCategoryId(jd.getSalaryCategory() != null ? jd.getSalaryCategory().getId() : null)
                    .accommodationId(jd.getAccommodation() != null ? jd.getAccommodation().getLookupId() : null)
                    .accommodationName(jd.getAccommodation() != null ? jd.getAccommodation().getLookupValue() : null)
                    .weekOffDayId(jd.getWeekOffDay() != null ? lookupRepository.findByCategoryCodeAndLookupValue("WEEK_OFF", jd.getWeekOffDay()).map(com.jeevantech.payroll.entity.master.MasterCommonLookup::getLookupId).orElse(null) : null)
                    .weekOffDayLabel(jd.getWeekOffDay());

            job = jobBuilder.build();

            if (employee.getJobDetail() != null && employee.getJobDetail().getReportingManagers() != null) {
                List<EmpReportingManager> mgrs = employee.getJobDetail().getReportingManagers();

                job.setReportingTo(getMgrEmpNo(mgrs, 1));
                job.setReportingToName(getMgrName(mgrs, 1));
                job.setReportingTo2(getMgrEmpNo(mgrs, 2));
                job.setReportingToName2(getMgrName(mgrs, 2));
                job.setReportingTo3(getMgrEmpNo(mgrs, 3));
                job.setReportingToName3(getMgrName(mgrs, 3));
                job.setReportingTo4(getMgrEmpNo(mgrs, 4));
                job.setReportingToName4(getMgrName(mgrs, 4));
                job.setReportingTo5(getMgrEmpNo(mgrs, 5));
                job.setReportingToName5(getMgrName(mgrs, 5));

                List<ViewEmployeeResponse.JobView.ManagerViewInfo> managerList = mgrs.stream()
                        .map(rm -> ViewEmployeeResponse.JobView.ManagerViewInfo.builder()
                                .empNo(rm.getManager().getEmpNo())
                                .empName(rm.getManager().getEmpName())
                                .priority(rm.getPriority())
                                .build())
                        .collect(Collectors.toList());
                job.setReportingManagers(managerList);
            }
        }

        // Education
        List<ViewEmployeeResponse.EducationView> education = null;
        if (employee.getEducationDetails() != null) {
            education = employee.getEducationDetails().stream()
                    .map(edu -> ViewEmployeeResponse.EducationView.builder()
                            .qualification(
                                    edu.getQualification() != null ? edu.getQualification().getLookupValue() : null)
                            .department(edu.getCollegeDepartment() != null ? edu.getCollegeDepartment().getLookupValue()
                                    : null)
                            .institution(edu.getInstitute() != null ? edu.getInstitute().getNodeName() : null)
                            .universityBoard(
                                    edu.getUniversityBoard() != null ? edu.getUniversityBoard().getNodeName() : null)
                            .yearOfPass(edu.getYearPass())
                            .educationDetailId(edu.getId())
                            .qualificationId(
                                    edu.getQualification() != null ? edu.getQualification().getLookupId() : null)
                            .departmentId(edu.getCollegeDepartment() != null ? edu.getCollegeDepartment().getLookupId()
                                    : null)
                            .instituteNodeId(edu.getInstitute() != null ? edu.getInstitute().getEduNodeId() : null)
                            .universityBoardId(
                                    edu.getUniversityBoard() != null ? edu.getUniversityBoard().getEduNodeId() : null)
                            // UI expects `rank` in ViewEmployeeResponse; backend stores value in `score`
                            .rank(edu.getScore())
                            .build())
                    .collect(Collectors.toList());
        }

        // Experience
        List<ViewEmployeeResponse.ExperienceView> experience = null;
        if (employee.getExperienceDetails() != null) {
            experience = employee.getExperienceDetails().stream()
                    .map(exp -> ViewEmployeeResponse.ExperienceView.builder()
                            .designation(exp.getDesignation() != null ? exp.getDesignation().getLookupValue() : null)
                            .company(exp.getCompany() != null ? exp.getCompany().getLookupValue() : null)
                            .responsibility(exp.getResponsibility())
                            .period(exp.getPeriod())
                            .salary(exp.getSalary())
                            .specialitySkill(exp.getSpecialitySkill())
                            .experienceDetailId(exp.getId())
                            .designationId(exp.getDesignation() != null ? exp.getDesignation().getLookupId() : null)
                            .companyId(exp.getCompany() != null ? exp.getCompany().getLookupId() : null)
                            .build())
                    .collect(Collectors.toList());
        }

        // Benefits
        ViewEmployeeResponse.BenefitsView benefits = null;
        EmpBenefitDetail benefitRow = benefitService.findFor(employee.getEmpNo());
        if (benefitRow != null) {
            EmployeeBenefitService.DerivedFlags derived = benefitService.deriveFlags(employee, java.time.LocalDate.now());
            benefits = ViewEmployeeResponse.BenefitsView.builder()
                    .pf(Boolean.TRUE.equals(benefitRow.getIsPf()) ? "Yes" : "No")
                    .pfNo(benefitRow.getPfNo())
                    .uanNo(benefitRow.getUanNo())
                    .esi(Boolean.TRUE.equals(benefitRow.getIsEsi()) ? "Yes" : "No")
                    .pfEffectiveFrom(benefitRow.getPfEffectiveFrom() != null ? benefitRow.getPfEffectiveFrom().toString() : null)
                    .pfEffectiveTo(benefitRow.getPfEffectiveTo() != null ? benefitRow.getPfEffectiveTo().toString() : null)
                    .esiEffectiveFrom(benefitRow.getEsiEffectiveFrom() != null ? benefitRow.getEsiEffectiveFrom().toString() : null)
                    .esiEffectiveTo(benefitRow.getEsiEffectiveTo() != null ? benefitRow.getEsiEffectiveTo().toString() : null)
                    .esiNo(benefitRow.getEsiNo())
                    .uhIdNo(benefitRow.getUhIdNo())
                    .voluntaryPfPercent(benefitRow.getVolPfPct() != null ? benefitRow.getVolPfPct().doubleValue() : null)
                    // Read only, derived from the real assignments (not the old stored columns)
                    .travel(derived.travel() ? "Yes" : "No")
                    .food(derived.food() ? "Yes" : "No")
                    .residence(derived.residence() ? "Yes" : "No")
                    .epfForm2Doc(fileStorageService.toPresignedUrl(benefitRow.getEpfForm2Doc()))
                    .esicPehchanDoc(fileStorageService.toPresignedUrl(benefitRow.getEsicPehchanDoc()))
                    .build();
        }

        // Address
        List<ViewEmployeeResponse.AddressView> address = new ArrayList<>();
        if (employee.getContactDetails() != null && !employee.getContactDetails().isEmpty()) {
            for (EmpContactDetail cd : employee.getContactDetails()) {
                address.add(ViewEmployeeResponse.AddressView.builder()
                        .addressType(cd.getAddressType() != null ? cd.getAddressType() : "Permanent")
                        .address(cd.getAddressText())
                        .district(cd.getDistrictGeo() != null ? cd.getDistrictGeo().getNodeName() : null)
                        .townPostal(cd.getPincode() != null ? cd.getPincode().toString() : null)
                        .state(cd.getCurrentStateGeo() != null ? cd.getCurrentStateGeo().getNodeName() : null)
                        .nation(cd.getCountryGeo() != null ? cd.getCountryGeo().getNodeName() : null)
                        .mobileNo(cd.getMobileNo())   // Added
                        .emailId(cd.getEmailId())     // Added
                        .resMobileNo(cd.getResMobileNo()) // Added
                        .resEmailId(cd.getResEmailId())   // Added
                        .currentStateGeoId(cd.getCurrentStateGeo() != null ? cd.getCurrentStateGeo().getGeoId() : null)
                        .countryGeoId(cd.getCountryGeo() != null ? cd.getCountryGeo().getGeoId() : null)
                        .districtGeoId(cd.getDistrictGeo() != null ? cd.getDistrictGeo().getGeoId() : null)
                        .build());
            }
        }

        // ID Proof (KYC)
        List<ViewEmployeeResponse.IdProofView> idProof = null;
        if (employee.getKycDetails() != null) {
            idProof = employee.getKycDetails().stream()
                    .map(kyc -> ViewEmployeeResponse.IdProofView.builder()
                            .kycType(kyc.getKycType() != null ? kyc.getKycType().getLookupValue() : null)
                            .nameOnKYC(kyc.getNameInKyc())
                            .kycNo(kyc.getKycNo())
                            .expiryDate(kyc.getExpiryDate() != null ? kyc.getExpiryDate().toString() : null)
                            .kycDetailId(kyc.getId())
                            .kycTypeId(kyc.getKycType() != null ? kyc.getKycType().getLookupId() : null)
                            .documentPhoto(kyc.getAttachment())
                            .documentPhotoBack(kyc.getAttachmentBack())
                            .build())
                    .collect(Collectors.toList());
        }

        // Bank Account
        List<ViewEmployeeResponse.BankAccView> bankAcc = new ArrayList<>();
        if (employee.getBankDetails() != null && !employee.getBankDetails().isEmpty()) {
            for (EmpBankDetail bd : employee.getBankDetails()) {
                // Look up branch_id from master_bank_branch using IFSC code
                Integer branchId = null;
                if (bd.getIfscCode() != null && !bd.getIfscCode().trim().isEmpty()) {
                    branchId = bankBranchRepository.findByIfscCode(bd.getIfscCode())
                            .map(branch -> branch.getBranchId())
                            .orElse(null);
                }

                bankAcc.add(ViewEmployeeResponse.BankAccView.builder()
                        .bankName(bd.getBank() != null ? bd.getBank().getBankName() : null)
                        .branchName(bd.getBranchName())
                        .ifscCode(bd.getIfscCode())
                        .nameOnKYC(bd.getNameInBank())
                        .accountNo(bd.getAcNo())
                        .status(bd.getStatus())
                        .accountType(bd.getAccountType())
                        .isPrimary(bd.getIsPrimary())
                        .branchId(branchId)
                        .passbookImage(bd.getPassbookImage())
                        .build());
            }
        }

        // Family
        List<ViewEmployeeResponse.FamilyView> family = null;
        if (employee.getFamilyDetails() != null) {
            family = employee.getFamilyDetails().stream()
                    .map(fam -> ViewEmployeeResponse.FamilyView.builder()
                            .relationName(fam.getRelationName())
                            .relationType(fam.getRelationType() != null ? fam.getRelationType().getLookupValue() : null)
                            .dateOfBirth(fam.getDob() != null ? fam.getDob().toString() : null)
                            .mobileCountryCode("+91")
                            .mobile(fam.getMobileNo())
                            .occupation(fam.getOccupation())
                            .heirshipStatus(Boolean.TRUE.equals(fam.getHeirshipStatus()) ? "Yes" : "No")
                            .heirshipPercent(fam.getHeirshipPct() != null ? fam.getHeirshipPct().doubleValue() : null)
                            .familyDetailId(fam.getId())
                            .relationTypeId(fam.getRelationType() != null ? fam.getRelationType().getLookupId() : null)
                            .uhIdNo(fam.getUhIdNo())
                            .build())
                    .collect(Collectors.toList());
        }

        java.math.BigDecimal gradeSalary = null;
        String gradeAssigned = null;
        java.util.Optional<com.jeevantech.payroll.entity.employee.EmpWorkGradeAssignment> activeGradeOpt =
                workGradeAssignmentRepository.findTopByEmployee_EmpNoAndStatusOrderByEffectiveDateDesc(employee.getEmpNo(), "ACTIVE");
        if (activeGradeOpt.isPresent()) {
            com.jeevantech.payroll.entity.employee.EmpWorkGradeAssignment grade = activeGradeOpt.get();
            gradeSalary = grade.getTotalSalary();
            if (grade.getWorkGrade() != null) {
                gradeAssigned = grade.getWorkGrade().getGrade();
            }
        }

        return ViewEmployeeResponse.builder()
                .employee(basic)
                .employeeFitness(fitness)
                .employeeJob(job)
                .employeeEducation(education)
                .employeeExperience(experience)
                .employeeBenefits(benefits)
                .employeeAddress(address)
                .employeeIdProof(idProof)
                .employeeBankAcc(bankAcc)
                .employeeFamilyData(family)
                .gradeSalary(gradeSalary)
                .gradeAssigned(gradeAssigned)
                .build();
    }

    /** Collects non-blank display names from a set of roles. */
    private List<String> collectRoleDisplayNames(Set<AuthRole> roles) {
        if (roles == null) return Collections.emptyList();
        return roles.stream()
                .map(AuthRole::getRoleDisplayName)
                .filter(name -> name != null && !name.isEmpty())
                .collect(Collectors.toList());
    }

    private String getMgrEmpNo(List<EmpReportingManager> mgrs, int priority) {
        if (mgrs == null)
            return null;
        return mgrs.stream()
                .filter(m -> m.getPriority() == priority)
                .findFirst()
                .map(m -> m.getManager().getEmpNo())
                .orElse(null);
    }

    private String getMgrName(List<EmpReportingManager> mgrs, int priority) {
        if (mgrs == null)
            return null;
        return mgrs.stream()
                .filter(m -> m.getPriority() == priority)
                .findFirst()
                .map(m -> m.getManager().getEmpName())
                .orElse(null);
    }
    /**
     * Check if empNo or emailId already exists in the system.
     * Returns a map with boolean values for each requested check.
     */
    @Transactional(readOnly = true)
    public Map<String, Boolean> checkUniqueness(String empNo, String email, String mobile,
                                                 String firstName, String middleName, String lastName,
                                                 String dob, String excludeEmpNo) {
        Map<String, Boolean> result = new HashMap<>();

        if (empNo != null && !empNo.trim().isEmpty()) {
            result.put("empNoExists", empMasterRepository.existsByEmpNo(empNo.trim()));
        }

        if (mobile != null && !mobile.trim().isEmpty()) {
            result.put("mobileExists", contactDetailRepository.existsByMobileNo(mobile.trim()));
        }

        if (firstName != null && !firstName.trim().isEmpty() && lastName != null && !lastName.trim().isEmpty() && dob != null && !dob.trim().isEmpty()) {
            try {
                java.time.LocalDate dobParsed = java.time.LocalDate.parse(dob.trim());
                String mid = (middleName != null && !middleName.trim().isEmpty()) ? middleName.trim() : null;
                boolean exists = empMasterRepository.existsByNameAndDob(firstName.trim(), mid, lastName.trim(), dobParsed, excludeEmpNo);
                result.put("nameDobExists", exists);
            } catch (java.time.format.DateTimeParseException e) {
                result.put("nameDobExists", false);
            }
        }

        return result;
    }
}




