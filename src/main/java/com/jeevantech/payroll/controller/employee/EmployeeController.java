package com.jeevantech.payroll.controller.employee;

import com.jeevantech.payroll.config.PaginationConfig;
import com.jeevantech.payroll.dto.request.employee.*;
import com.jeevantech.payroll.dto.response.ApiResponse;
import com.jeevantech.payroll.dto.response.PagedResponse;
import com.jeevantech.payroll.dto.response.employee.EmployeeResponse;
import com.jeevantech.payroll.dto.response.employee.EmployeeSearchResponse;
import com.jeevantech.payroll.dto.response.employee.EmployeeSummaryResponse;
import com.jeevantech.payroll.service.employee.EmployeeService;
import com.jeevantech.payroll.service.auth.PermissionService;
import com.jeevantech.payroll.validation.ValidationGroups;
import com.jeevantech.payroll.dto.response.tams.ApproverInfoResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;
import java.security.Principal;

/**
 * Employee Management REST Controller.
 *
 * <h3>Validation strategy</h3>
 * <ul>
 *   <li>POST  {@code /employees}        – full save, uses {@link ValidationGroups.FullSave}</li>
 *   <li>PUT   {@code /employees/{empNo}}– full save, uses {@link ValidationGroups.FullSave}</li>
 *   <li>POST  {@code /employees/draft}  – draft save, uses {@link ValidationGroups.DraftSave}.
 *       Required-field constraints are skipped; format constraints still apply.</li>
 * </ul>
 *
 * <p>Spring's {@code @Validated} (not {@code @Valid}) is used on request bodies so that
 * validation groups are honoured by the framework.
 */
@Slf4j
@RestController
@RequestMapping("/api/v1/employees")
@RequiredArgsConstructor
@SecurityRequirement(name = "Bearer Authentication")
@Tag(name = "Employee Management", description = "Employee management APIs")
public class EmployeeController {

    private final EmployeeService employeeService;
    private final PermissionService permissionService;

    // -----------------------------------------------------------------------
    // CREATE (full) — FullSave group enforces all @NotNull / @NotBlank rules
    // -----------------------------------------------------------------------

    @PostMapping
    @PreAuthorize("hasAuthority('EMPLOYEE:CREATE')")
    @Operation(
        summary = "Create employee",
        description = "Create a new, fully-complete employee record. "
                    + "All required fields (name, gender, DOB, job details, contact) must be present."
    )
    public ResponseEntity<ApiResponse<EmployeeResponse>> createEmployee(
            @Validated(ValidationGroups.FullSave.class) @RequestBody CreateEmployeeRequest request) {

        log.debug("Creating employee: empNo={}, empName={}", request.getEmpNo(), request.getEmpName());
        EmployeeResponse response = employeeService.createOrUpdateEmployee(request, false);
        log.info("Employee created successfully: {}", response.getEmpNo());
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success("Employee created successfully", response));
    }

    // -----------------------------------------------------------------------
    // DRAFT SAVE — DraftSave group skips required-field checks
    // -----------------------------------------------------------------------

    @PostMapping("/draft")
    @PreAuthorize("hasAuthority('EMPLOYEE:CREATE')")
    @Operation(
        summary = "Save employee draft",
        description = "Persist a partial employee record as DRAFT. "
                    + "Required fields are not enforced; format constraints still apply. "
                    + "The record is set to status=DRAFT automatically."
    )
    public ResponseEntity<ApiResponse<EmployeeResponse>> saveEmployeeDraft(
            @Validated(ValidationGroups.DraftSave.class) @RequestBody CreateEmployeeRequest request) {

        log.debug("Saving employee draft: empNo={}", request.getEmpNo());
        // Mark as draft so the service sets status=DRAFT regardless of the payload value
        request.setIsDraft(true);
        EmployeeResponse response = employeeService.createOrUpdateEmployee(request, false);
        log.info("Employee draft saved: {}", response.getEmpNo());
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success("Employee draft saved successfully", response));
    }

    // -----------------------------------------------------------------------
    // UPDATE (full) — FullSave group
    // -----------------------------------------------------------------------

    @PutMapping("/{empNo}")
    @PreAuthorize("hasAuthority('EMPLOYEE:UPDATE')")
    @Operation(
        summary = "Update employee",
        description = "Update an existing employee and all associated details. "
                    + "All required fields must be present (same rules as create)."
    )
    public ResponseEntity<ApiResponse<EmployeeResponse>> updateEmployee(
            @Parameter(description = "Employee number", example = "EMP001") @PathVariable String empNo,
            @Validated(ValidationGroups.FullSave.class) @RequestBody CreateEmployeeRequest request) {

        request.setEmpNo(empNo);
        EmployeeResponse response = employeeService.createOrUpdateEmployee(request, true);
        return ResponseEntity.ok(ApiResponse.success("Employee updated successfully", response));
    }

    // -----------------------------------------------------------------------
    // SPECIALIZED SECTION UPDATES
    // -----------------------------------------------------------------------

    @PutMapping("/{empNo}/basic")
    @PreAuthorize("hasAuthority('EMPLOYEE:UPDATE')")
    @Operation(summary = "Update basic info", description = "Update basic employee identity fields.")
    public ResponseEntity<ApiResponse<EmployeeResponse>> updateBasicInfo(
            @PathVariable String empNo, @Validated(ValidationGroups.FullSave.class) @RequestBody BasicInfoDTO request) {
        return ResponseEntity.ok(ApiResponse.success(employeeService.updateBasicInfo(empNo, request)));
    }

    @PutMapping("/{empNo}/job")
    @PreAuthorize("hasAuthority('EMPLOYEE:UPDATE')")
    @Operation(summary = "Update job info", description = "Update job-related details like joining date, department, etc.")
    public ResponseEntity<ApiResponse<EmployeeResponse>> updateJobInfo(
            @PathVariable String empNo, @Validated(ValidationGroups.FullSave.class) @RequestBody JobDetailDTO request) {
        return ResponseEntity.ok(ApiResponse.success(employeeService.updateJobInfo(empNo, request)));
    }

    @PutMapping("/{empNo}/benefits")
    @PreAuthorize("hasAuthority('EMPLOYEE:UPDATE')")
    @Operation(summary = "Update benefit info", description = "Update PF, ESI and other benefit details.")
    public ResponseEntity<ApiResponse<EmployeeResponse>> updateBenefitInfo(
            @PathVariable String empNo, @Validated(ValidationGroups.FullSave.class) @RequestBody BenefitDetailDTO request) {
        return ResponseEntity.ok(ApiResponse.success(employeeService.updateBenefitInfo(empNo, request)));
    }

    @PutMapping("/{empNo}/contact")
    @PreAuthorize("hasAuthority('EMPLOYEE:UPDATE')")
    @Operation(summary = "Update contact info", description = "Update email, mobile and address details.")
    public ResponseEntity<ApiResponse<EmployeeResponse>> updateContactInfo(
            @PathVariable String empNo, @Validated(ValidationGroups.FullSave.class) @RequestBody List<ContactDetailDTO> request) {
        return ResponseEntity.ok(ApiResponse.success(employeeService.updateContactInfo(empNo, request)));
    }

    @PutMapping("/{empNo}/fitness")
    @PreAuthorize("hasAuthority('EMPLOYEE:UPDATE')")
    @Operation(summary = "Update fitness info", description = "Update blood group, height, weight, etc.")
    public ResponseEntity<ApiResponse<EmployeeResponse>> updateFitnessInfo(
            @PathVariable String empNo, @Validated(ValidationGroups.FullSave.class) @RequestBody FitnessDetailDTO request) {
        return ResponseEntity.ok(ApiResponse.success(employeeService.updateFitnessInfo(empNo, request)));
    }

    @PutMapping("/{empNo}/bank")
    @PreAuthorize("hasAuthority('EMPLOYEE:UPDATE')")
    @Operation(summary = "Update bank info", description = "Update bank account list.")
    public ResponseEntity<ApiResponse<EmployeeResponse>> updateBankInfo(
            @PathVariable String empNo, @Validated(ValidationGroups.FullSave.class) @RequestBody List<BankDetailDTO> request) {
        return ResponseEntity.ok(ApiResponse.success(employeeService.updateBankInfo(empNo, request)));
    }

    @PutMapping("/{empNo}/kyc")
    @PreAuthorize("hasAuthority('EMPLOYEE:UPDATE')")
    @Operation(summary = "Update KYC info", description = "Update ID proof documents.")
    public ResponseEntity<ApiResponse<EmployeeResponse>> updateKycInfo(
            @PathVariable String empNo, @Validated(ValidationGroups.FullSave.class) @RequestBody List<KycDetailDTO> request) {
        return ResponseEntity.ok(ApiResponse.success(employeeService.updateKycInfo(empNo, request)));
    }

    @PutMapping("/{empNo}/education")
    @PreAuthorize("hasAuthority('EMPLOYEE:UPDATE')")
    @Operation(summary = "Update education info", description = "Update educational qualifications.")
    public ResponseEntity<ApiResponse<EmployeeResponse>> updateEducationInfo(
            @PathVariable String empNo, @Validated(ValidationGroups.FullSave.class) @RequestBody List<EducationDetailDTO> request) {
        return ResponseEntity.ok(ApiResponse.success(employeeService.updateEducationInfo(empNo, request)));
    }

    @PutMapping("/{empNo}/experience")
    @PreAuthorize("hasAuthority('EMPLOYEE:UPDATE')")
    @Operation(summary = "Update experience info", description = "Update work experience history.")
    public ResponseEntity<ApiResponse<EmployeeResponse>> updateExperienceInfo(
            @PathVariable String empNo, @Validated(ValidationGroups.FullSave.class) @RequestBody List<ExperienceDetailDTO> request) {
        return ResponseEntity.ok(ApiResponse.success(employeeService.updateExperienceInfo(empNo, request)));
    }

    @PutMapping("/{empNo}/family")
    @PreAuthorize("hasAuthority('EMPLOYEE:UPDATE')")
    @Operation(summary = "Update family info", description = "Update family member details.")
    public ResponseEntity<ApiResponse<EmployeeResponse>> updateFamilyInfo(
            @PathVariable String empNo, @Validated(ValidationGroups.FullSave.class) @RequestBody List<com.jeevantech.payroll.dto.request.employee.FamilyDetailDTO> request) {
        return ResponseEntity.ok(ApiResponse.success(employeeService.updateFamilyInfo(empNo, request)));
    }

    @PatchMapping("/{empNo}/photo")
    @PreAuthorize("hasAuthority('EMPLOYEE:UPDATE')")
    @Operation(summary = "Update employee profile photo", description = "Updates the employee profile photo.")
    public ResponseEntity<ApiResponse<Void>> updateEmployeePhoto(
            @PathVariable String empNo, @RequestBody java.util.Map<String, String> payload) {
        employeeService.updatePhoto(empNo, payload.get("photoUrl"));
        return ResponseEntity.ok(ApiResponse.success("Profile photo updated successfully", null));
    }

    @PatchMapping("/{empNo}/family-photo")
    @PreAuthorize("hasAuthority('EMPLOYEE:UPDATE')")
    @Operation(summary = "Update employee family photo", description = "Updates the employee family photo.")
    public ResponseEntity<ApiResponse<Void>> updateEmployeeFamilyPhoto(
            @PathVariable String empNo, @RequestBody java.util.Map<String, String> payload) {
        employeeService.updateFamilyPhoto(empNo, payload.get("familyPhotoUrl"));
        return ResponseEntity.ok(ApiResponse.success("Family photo updated successfully", null));
    }

    @PatchMapping("/{empNo}/status")
    @PreAuthorize("hasAuthority('EMPLOYEE:UPDATE')")
    @Operation(summary = "Update employee status", description = "Updates the employee's status (e.g., ACTIVE, INACTIVE).")
    public ResponseEntity<ApiResponse<Void>> updateEmployeeStatus(
            @PathVariable String empNo, @RequestBody java.util.Map<String, String> payload) {
        employeeService.updateStatus(empNo, payload.get("status"));
        return ResponseEntity.ok(ApiResponse.success("Employee status updated successfully", null));
    }

    // -----------------------------------------------------------------------
    // READ
    // -----------------------------------------------------------------------

    @GetMapping("/{empNo}")
    @PreAuthorize("hasAuthority('EMPLOYEE:VIEW_ALL') or hasAuthority('EMPLOYEE:VIEW_DETAIL') or (hasAuthority('EMPLOYEE:VIEW_OWN') and #empNo == authentication.principal.empNo) or @employeeScopeResolver.canView(#empNo)")
    @Operation(
        summary = "Get employee by ID",
        description = "Retrieve complete employee profile by employee number with resolved lookup values."
    )
    public ResponseEntity<ApiResponse<com.jeevantech.payroll.dto.response.view.ViewEmployeeResponse>> getEmployeeById(
            @Parameter(description = "Employee number", example = "EMP001") @PathVariable String empNo) {

        com.jeevantech.payroll.dto.response.view.ViewEmployeeResponse response =
                employeeService.getEmployeeView(empNo);
        return ResponseEntity.ok(ApiResponse.success(response));
    }

    @GetMapping
    @PreAuthorize("hasAnyAuthority('EMPLOYEE:VIEW_ALL', 'EMPLOYEE:VIEW_BRANCHWISE', 'EMPLOYEE:VIEW_DIVISIONWISE', 'EMPLOYEE:VIEW_DEPARTMENTWISE', 'EMPLOYEE:VIEW_OWN')")
    @Operation(summary = "Search employees", description = "Search and filter employees with pagination.")
    public ResponseEntity<ApiResponse<PagedResponse<EmployeeSummaryResponse>>> searchEmployees(
            @Parameter(description = "Search term for name or employee number")
            @RequestParam(required = false) String searchTerm,

            @Parameter(description = "Filter by department ID")
            @RequestParam(required = false) Integer departmentId,

            @Parameter(description = "Filter by designation ID")
            @RequestParam(required = false) Integer designationId,

            @Parameter(description = "Filter by branch ID")
            @RequestParam(required = false) Integer branchId,

            @Parameter(description = "Filter by division ID")
            @RequestParam(required = false) Integer divisionId,

            @Parameter(description = "Filter by category ID")
            @RequestParam(required = false) Integer categoryId,

            @Parameter(description = "Filter by gender")
            @RequestParam(required = false) String gender,

            @Parameter(description = "Filter by employee status")
            @RequestParam(defaultValue = "ACTIVE") String status,

            @Parameter(description = "Filter by country ID (geographic)")
            @RequestParam(required = false) Integer countryId,

            @Parameter(description = "Filter by state ID (geographic)")
            @RequestParam(required = false) Integer stateId,

            @Parameter(description = "Filter by district ID (geographic)")
            @RequestParam(required = false) Integer districtId,

            @Parameter(description = "Filter by accommodation type ID")
            @RequestParam(required = false) Integer accommodationId,

            @Parameter(description = "Filter by shift ID")
            @RequestParam(required = false) Integer shiftId,

            @Parameter(description = "Only return employees without an active shift assignment")
            @RequestParam(required = false) Boolean unassignedShiftOnly,

            @Parameter(description = "Only return employees without an active salary assignment")
            @RequestParam(required = false) Boolean unassignedSalaryOnly,

            @Parameter(description = "Only return employees with an active salary assignment")
            @RequestParam(required = false) Boolean assignedSalaryOnly,

            @Parameter(description = "Only return employees without an active grade assignment")
            @RequestParam(required = false) Boolean unassignedGradeOnly,

            @Parameter(description = "Only return employees not assigned to the given travel deduction rule ID")
            @RequestParam(required = false) Integer unassignedTravelDeductionRuleId,

            @Parameter(description = "Only return employees not assigned to any travel deduction rule")
            @RequestParam(required = false) Boolean unassignedTravelDeductionOnly,

            @Parameter(description = "Allowance/deduction variable ID; with excludeAssignedPayMonth, hides employees already assigned it")
            @RequestParam(required = false) Integer excludeAssignedVariableId,

            @Parameter(description = "Pay month (yyyy-MM) for excludeAssignedVariableId")
            @RequestParam(required = false) String excludeAssignedPayMonth,

            @Parameter(description = "Page number (0-based)")
            @RequestParam(defaultValue = "0") int page,

            @Parameter(description = "Page size")
            @RequestParam(defaultValue = "20") int size,

            @Parameter(description = "Sort field")
            @RequestParam(defaultValue = "empNo") String sortBy,

            @Parameter(description = "Sort direction (asc/desc)")
            @RequestParam(defaultValue = "asc") String sortDir) {

        Sort sort = sortDir.equalsIgnoreCase("desc")
                ? Sort.by(sortBy).descending()
                : Sort.by(sortBy).ascending();

        Pageable pageable = PageRequest.of(page, PaginationConfig.capSize(size), sort);
        EmployeeSearchCriteria criteria = EmployeeSearchCriteria.builder()
                .excludeAssignedVariableId(excludeAssignedVariableId)
                .excludeAssignedPayMonth(excludeAssignedPayMonth)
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
                .unassignedShiftOnly(unassignedShiftOnly)
                .unassignedSalaryOnly(unassignedSalaryOnly)
                .assignedSalaryOnly(assignedSalaryOnly)
                .unassignedGradeOnly(unassignedGradeOnly)
                .unassignedTravelDeductionRuleId(unassignedTravelDeductionRuleId)
                .unassignedTravelDeductionOnly(unassignedTravelDeductionOnly)
                .build();
        Page<EmployeeSummaryResponse> employees = employeeService.searchEmployees(criteria, pageable);

        return ResponseEntity.ok(ApiResponse.success(PagedResponse.from(employees)));
    }

    /**
     * Lightweight employee list for the Bulk Manual Attendance employee picker.
     *
     * <p>Uses a lean JPQL projection so that even a 1 000-employee result set
     * completes in a single DB round-trip — no photo URL generation, no
     * reporting-manager collection load, no contact-detail batch fetch.
     */
    @GetMapping("/bulk-select")
    @PreAuthorize("hasAnyAuthority('EMPLOYEE:VIEW_ALL', 'EMPLOYEE:VIEW_BRANCHWISE', 'EMPLOYEE:VIEW_DIVISIONWISE', 'EMPLOYEE:VIEW_DEPARTMENTWISE', 'EMPLOYEE:VIEW_OWN')")
    @Operation(
        summary = "Bulk-select employee picker (lightweight)",
        description = "Returns only the fields needed by the Bulk Manual Attendance picker " +
                      "(empNo, empName, department, designation, branchName, branchId). " +
                      "Runs a single JPQL projection query — no entity hydration, no MinIO calls."
    )
    public ResponseEntity<ApiResponse<PagedResponse<com.jeevantech.payroll.dto.response.employee.EmployeeSearchResponse>>>
            getEmployeesForBulkSelect(
                    @RequestParam(required = false) String searchTerm,
                    @RequestParam(required = false) Integer departmentId,
                    @RequestParam(required = false) Integer designationId,
                    @RequestParam(required = false) Integer branchId,
                    @RequestParam(required = false) Integer divisionId,
                    @RequestParam(required = false) Integer categoryId,
                    @RequestParam(required = false) Integer shiftId,
                    @RequestParam(defaultValue = "ACTIVE") String status,
                    @RequestParam(defaultValue = "0")   int page,
                    @RequestParam(defaultValue = "500") int size) {

        // Same cap as every other list; callers needing every employee page through or use /ids
        int effectiveSize = PaginationConfig.capSize(size);
        Pageable pageable = PageRequest.of(page, effectiveSize, Sort.by("empNo").ascending());

        EmployeeSearchCriteria criteria = EmployeeSearchCriteria.builder()
                .searchTerm(searchTerm)
                .departmentId(departmentId)
                .designationId(designationId)
                .branchId(branchId)
                .divisionId(divisionId)
                .categoryId(categoryId)
                .shiftId(shiftId)
                .status(status)
                .build();

        Page<com.jeevantech.payroll.dto.response.employee.EmployeeSearchResponse> result =
                employeeService.searchEmployeesForBulkSelect(criteria, pageable);

        return ResponseEntity.ok(ApiResponse.success(PagedResponse.from(result)));
    }

    @GetMapping("/ids")
    @PreAuthorize("hasAnyAuthority('EMPLOYEE:VIEW_ALL', 'EMPLOYEE:VIEW_BRANCHWISE', 'EMPLOYEE:VIEW_DIVISIONWISE', 'EMPLOYEE:VIEW_DEPARTMENTWISE', 'EMPLOYEE:VIEW_OWN')")
    @Operation(summary = "Get filtered employee IDs", description = "Get a flat list of employee numbers matching the filter criteria.")

    public ResponseEntity<ApiResponse<List<String>>> getFilteredEmployeeIds(
            @Parameter(description = "Search term for name or employee number")
            @RequestParam(required = false) String searchTerm,

            @Parameter(description = "Filter by department ID")
            @RequestParam(required = false) Integer departmentId,

            @Parameter(description = "Filter by designation ID")
            @RequestParam(required = false) Integer designationId,

            @Parameter(description = "Filter by branch ID")
            @RequestParam(required = false) Integer branchId,

            @Parameter(description = "Filter by division ID")
            @RequestParam(required = false) Integer divisionId,

            @Parameter(description = "Filter by category ID")
            @RequestParam(required = false) Integer categoryId,

            @Parameter(description = "Filter by gender")
            @RequestParam(required = false) String gender,

            @Parameter(description = "Filter by employee status")
            @RequestParam(defaultValue = "ACTIVE") String status,

            @Parameter(description = "Filter by country ID (geographic)")
            @RequestParam(required = false) Integer countryId,

            @Parameter(description = "Filter by state ID (geographic)")
            @RequestParam(required = false) Integer stateId,

            @Parameter(description = "Filter by district ID (geographic)")
            @RequestParam(required = false) Integer districtId,

            @Parameter(description = "Filter by accommodation type ID")
            @RequestParam(required = false) Integer accommodationId,

            @Parameter(description = "Filter by shift ID")
            @RequestParam(required = false) Integer shiftId,

            @Parameter(description = "Only return employees without an active shift assignment")
            @RequestParam(required = false) Boolean unassignedShiftOnly,

            @Parameter(description = "Only return employees without an active salary assignment")
            @RequestParam(required = false) Boolean unassignedSalaryOnly,

            @Parameter(description = "Only return employees with an active salary assignment")
            @RequestParam(required = false) Boolean assignedSalaryOnly,

            @Parameter(description = "Only return employees without an active grade assignment")
            @RequestParam(required = false) Boolean unassignedGradeOnly,

            @Parameter(description = "Only return employees not assigned to the given travel deduction rule ID")
            @RequestParam(required = false) Integer unassignedTravelDeductionRuleId,

            @Parameter(description = "Only return employees not assigned to any travel deduction rule")
            @RequestParam(required = false) Boolean unassignedTravelDeductionOnly) {

        EmployeeSearchCriteria criteria = EmployeeSearchCriteria.builder()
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
                .unassignedShiftOnly(unassignedShiftOnly)
                .unassignedSalaryOnly(unassignedSalaryOnly)
                .assignedSalaryOnly(assignedSalaryOnly)
                .unassignedGradeOnly(unassignedGradeOnly)
                .unassignedTravelDeductionRuleId(unassignedTravelDeductionRuleId)
                .unassignedTravelDeductionOnly(unassignedTravelDeductionOnly)
                .build();
        List<String> employeeIds = employeeService.searchEmployeeIds(criteria);

        return ResponseEntity.ok(ApiResponse.success(employeeIds));
    }

    // -----------------------------------------------------------------------
    // QUICK SEARCH — lightweight autocomplete/dropdown endpoint
    // -----------------------------------------------------------------------

    @GetMapping("/search")
    @PreAuthorize("hasAnyAuthority('EMPLOYEE:VIEW_ALL', 'EMPLOYEE:VIEW_OWN', 'EMPLOYEE:VIEW_BRANCHWISE', 'EMPLOYEE:VIEW_DIVISIONWISE', 'EMPLOYEE:VIEW_DEPARTMENTWISE')")
    @Operation(
        summary = "Quick employee search",
        description = "Lightweight search for autocomplete and dropdown lookups. " +
                      "Returns minimal fields (empNo, name, dept, designation). " +
                      "Search query requires minimum 3 characters. " +
                      "Supports optional department, designation, and branch filters. " +
                      "Default limit is 10, maximum is 50."
    )
    public ResponseEntity<ApiResponse<List<EmployeeSearchResponse>>> quickSearch(
            @Parameter(description = "Search query (name or employee number, minimum 3 characters)")
            @RequestParam(required = false) String query,

            @Parameter(description = "Filter by department ID (optional)")
            @RequestParam(required = false) Integer departmentId,

            @Parameter(description = "Filter by designation ID (optional)")
            @RequestParam(required = false) Integer designationId,

            @Parameter(description = "Filter by branch ID (optional)")
            @RequestParam(required = false) Integer branchId,

            @Parameter(description = "Filter by division ID (optional)")
            @RequestParam(required = false) Integer divisionId,

            @Parameter(description = "Filter by category ID (optional)")
            @RequestParam(required = false) Integer categoryId,

            @Parameter(description = "Filter by gender (optional)")
            @RequestParam(required = false) String gender,

            @Parameter(description = "Maximum number of results to return (default 10, max 50)")
            @RequestParam(defaultValue = "10") int limit) {

        int safeLimit = Math.min(limit, 50);
        List<EmployeeSearchResponse> results = employeeService.searchEmployeesQuick(query, departmentId, designationId, branchId, divisionId, categoryId, gender, safeLimit);
        return ResponseEntity.ok(ApiResponse.success(results));
    }

    @GetMapping("/search-managers")
    @PreAuthorize("hasAnyAuthority('EMPLOYEE:VIEW_ALL', 'EMPLOYEE:VIEW_OWN', 'EMPLOYEE:VIEW_BRANCHWISE', 'EMPLOYEE:VIEW_DIVISIONWISE', 'EMPLOYEE:VIEW_DEPARTMENTWISE')")
    @Operation(summary = "Quick search for eligible reporting managers (Staff category)")
    public ResponseEntity<ApiResponse<List<EmployeeSearchResponse>>> searchManagersQuick(
            @Parameter(description = "Search query (name or employee number)")
            @RequestParam(required = false) String query,
            @Parameter(description = "Maximum number of results to return")
            @RequestParam(defaultValue = "10") int limit) {

        int safeLimit = Math.min(limit, 50);
        List<EmployeeSearchResponse> results = employeeService.searchManagersQuick(query, safeLimit);
        return ResponseEntity.ok(ApiResponse.success(results));
    }

    @GetMapping("/check-uniqueness")
    @PreAuthorize("hasAnyAuthority('EMPLOYEE:CREATE', 'EMPLOYEE:UPDATE')")
    @Operation(
        summary = "Check uniqueness of employee fields",
        description = "Lightweight endpoint to verify if an employee number, email, or name+DOB already exists in the system. " +
                      "Returns 200 OK + Boolean status, making it suitable for clean frontend validation."
    )
    public ResponseEntity<ApiResponse<Map<String, Boolean>>> checkUniqueness(
            @Parameter(description = "Employee number to verify") @RequestParam(required = false) String empNo,
            @Parameter(description = "Email address to verify") @RequestParam(required = false) String email,
            @Parameter(description = "Mobile number to verify") @RequestParam(required = false) String mobile,
            @Parameter(description = "First name to check (used with lastName and dob)") @RequestParam(required = false) String firstName,
            @Parameter(description = "Middle name to check (optional)") @RequestParam(required = false) String middleName,
            @Parameter(description = "Last name to check (used with firstName and dob)") @RequestParam(required = false) String lastName,
            @Parameter(description = "Date of birth (YYYY-MM-DD) to check") @RequestParam(required = false) String dob,
            @Parameter(description = "Employee number to exclude from check (for updates)") @RequestParam(required = false) String excludeEmpNo) {

        Map<String, Boolean> result = employeeService.checkUniqueness(empNo, email, mobile, firstName, middleName, lastName, dob, excludeEmpNo);
        return ResponseEntity.ok(ApiResponse.success(result));
    }

    // -----------------------------------------------------------------------
    // MISC
    // -----------------------------------------------------------------------

    @PutMapping("/{empNo}/login-access")
    @PreAuthorize("hasAuthority('EMPLOYEE:LOGIN_ACCESS')")
    @Operation(summary = "Toggle user login access", description = "Enable or disable login access for an employee.")
    public ResponseEntity<ApiResponse<Void>> toggleUserAccess(
            @Parameter(description = "Employee number") @PathVariable String empNo,
            @Parameter(description = "Enable access?") @RequestParam boolean enable,
            @RequestBody(required = false) java.util.Map<String, String> body) {

        String password = null;
        if (body != null && body.containsKey("password")) {
            password = body.get("password");
        }

        employeeService.updateUserAccess(empNo, enable, password);
        String message = enable ? "User access enabled" : "User access disabled";
        return ResponseEntity.ok(ApiResponse.success(message, null));
    }

    @PutMapping("/{empNo}/two-factor")
    @PreAuthorize("hasAuthority('EMPLOYEE:TWO_FA_UPDATE')")
    @Operation(
        summary = "Toggle employee two-factor authentication",
        description = "Enable or disable the login OTP step for an employee's user account. " +
                      "The login endpoint sends an OTP only when auth_user.is_2fa_enabled is true; " +
                      "otherwise the password alone completes the login."
    )
    public ResponseEntity<ApiResponse<Void>> updateTwoFactor(
            @Parameter(description = "Employee number", example = "EMP001") @PathVariable String empNo,
            @Parameter(description = "Enable two-factor authentication?") @RequestParam boolean enable) {
        employeeService.updateUserTwoFactor(empNo, enable);
        String message = enable ? "Two-factor authentication enabled" : "Two-factor authentication disabled";
        return ResponseEntity.ok(ApiResponse.success(message, null));
    }

    @PostMapping("/{empNo}/unlock-otp")
    @PreAuthorize("hasAuthority('EMPLOYEE:UPDATE')")
    @Operation(
        summary = "Unlock employee OTP lockout",
        description = "Clear 12-hour OTP lockout and reset failed OTP attempts for an employee user account."
    )
    public ResponseEntity<ApiResponse<Void>> unlockEmployeeOtp(
            @Parameter(description = "Employee number", example = "EMP001") @PathVariable String empNo) {
        employeeService.unlockEmployeeOtp(empNo);
        return ResponseEntity.ok(ApiResponse.success("Employee OTP lockout cleared successfully", null));
    }

    @DeleteMapping("/{empNo}")
    @PreAuthorize("hasAuthority('EMPLOYEE:DELETE')")
    @Operation(summary = "Delete employee", description = "Soft delete employee by employee number.")
    public ResponseEntity<ApiResponse<Void>> deleteEmployee(
            @Parameter(description = "Employee number", example = "EMP001") @PathVariable String empNo) {

        employeeService.deleteEmployee(empNo);
        return ResponseEntity.ok(ApiResponse.success("Employee deleted successfully", null));
    }

    @GetMapping("/subordinates")
    @PreAuthorize("hasAnyAuthority('OVERTIME:APPROVE', 'ON_DUTY:APPROVE', 'SALARY_ASSIGNMENT:APPROVE', 'SALARY_INCREMENT:APPROVE')")
    @Operation(
        summary = "Get my subordinates",
        description = "Get all employees who directly report to the current logged-in manager/approver. " +
                      "Used in approval pages to show only employees under this manager's supervision. " +
                      "Uses JWT token to identify the current manager automatically."
    )
    public ResponseEntity<ApiResponse<List<EmployeeSearchResponse>>> getMySubordinates(
            @Parameter(hidden = true) Principal principal) {
        
        String username = principal.getName(); // Extract username/email from JWT token
        log.debug("Fetching subordinates for user: {}", username);
        List<EmployeeSearchResponse> subordinates = employeeService.getSubordinatesByPrincipalUsername(username);
        return ResponseEntity.ok(ApiResponse.success(subordinates));
    }

    @GetMapping("/{empNo}/reporting-manager")
    @PreAuthorize("hasAnyAuthority('EMPLOYEE:VIEW_OWN', 'EMPLOYEE:VIEW_ALL')")
    @Operation(summary = "Get reporting manager info", description = "Get reporting manager details for an employee")
    public ResponseEntity<ApiResponse<ApproverInfoResponse>> getReportingManager(
            @Parameter(description = "Employee Number") @PathVariable("empNo") String empNo) {
        ApproverInfoResponse approverInfo = permissionService.getApproverInfo(empNo);
        return ResponseEntity.ok(ApiResponse.success(approverInfo));
    }
}

