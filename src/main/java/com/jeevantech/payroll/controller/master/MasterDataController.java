package com.jeevantech.payroll.controller.master;

import com.jeevantech.payroll.config.PaginationConfig;
import com.jeevantech.payroll.dto.request.master.*;
import com.jeevantech.payroll.dto.response.ApiResponse;
import com.jeevantech.payroll.dto.response.PagedResponse;
import com.jeevantech.payroll.dto.response.master.*;
import com.jeevantech.payroll.service.master.MasterDataService;
import com.jeevantech.payroll.service.master.BankService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/v1/master")
@RequiredArgsConstructor
@SecurityRequirement(name = "Bearer Authentication")
@Tag(name = "Master Data Management", description = "Master data management APIs")
public class MasterDataController {

    private final MasterDataService masterDataService;
    private final BankService bankService;

    // ===== Common Lookup Endpoints =====

    // Dropdown/reference source: any authenticated user (control pages use the
    // /search + byId endpoints below, which stay gated by PAYROLL_SETTINGS).
    @GetMapping("/common-lookup")
    @Operation(summary = "Get all common lookups", description = "Retrieve all common lookup values with optional category filter")
    public ResponseEntity<ApiResponse<List<CommonLookupResponse>>> getAllLookups(
            @Parameter(description = "Filter by category code") @RequestParam(name = "categoryCode", required = false) String categoryCode) {
        List<CommonLookupResponse> lookups = masterDataService.getAllLookups(categoryCode);
        return ResponseEntity.ok(ApiResponse.success(lookups));
    }

    // ===== Public Endpoints for Job Application Forms =====

    @GetMapping("/public/common-lookup")
    @Operation(summary = "Get public common lookups", description = "Retrieve specific common lookup values for public forms")
    public ResponseEntity<ApiResponse<List<CommonLookupResponse>>> getPublicLookups(
            @Parameter(description = "Filter by category code") @RequestParam(name = "categoryCode") String categoryCode) {
        if (!List.of("NATION", "LANG", "GENDER", "MARITAL").contains(categoryCode)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(ApiResponse.error("Access Denied"));
        }
        List<CommonLookupResponse> lookups = masterDataService.getAllLookups(categoryCode);
        return ResponseEntity.ok(ApiResponse.success(lookups));
    }

    @GetMapping("/public/geo-tree")
    @Operation(summary = "Get public geo tree data", description = "Retrieve specific geo tree hierarchy for public forms")
    public ResponseEntity<ApiResponse<List<GeoTreeResponse>>> getPublicGeoTree(
            @Parameter(description = "Filter by node type (e.g., STATE, DISTRICT)") @RequestParam(name = "nodeType", required = false) String nodeType,
            @Parameter(description = "Filter by parent node ID") @RequestParam(name = "parentId", required = false) Integer parentId) {
        if (nodeType != null && !List.of("STATE", "DISTRICT", "CITY").contains(nodeType)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(ApiResponse.error("Access Denied"));
        }
        List<GeoTreeResponse> nodes = masterDataService.getAllGeoNodes(nodeType, parentId);
        return ResponseEntity.ok(ApiResponse.success(nodes));
    }

    @GetMapping("/common-lookup/search")
    @PreAuthorize("hasAuthority('PAYROLL_SETTINGS:VIEW_ALL')")
    @Operation(summary = "Search Common Lookups", description = "Search any common lookup by category code with pagination")
    public ResponseEntity<ApiResponse<PagedResponse<CommonLookupResponse>>> searchLookups(
            @Parameter(description = "Category code") @RequestParam(name = "categoryCode") String categoryCode,
            @Parameter(description = "Search term") @RequestParam(name = "searchTerm", required = false) String searchTerm,
            @Parameter(description = "Page number (0-based)") @RequestParam(name = "page", defaultValue = "0") int page,
            @Parameter(description = "Page size") @RequestParam(name = "size", defaultValue = "10") int size,
            @Parameter(description = "Sort field") @RequestParam(name = "sortBy", defaultValue = "lookupValue") String sortBy,
            @Parameter(description = "Sort direction (asc/desc)") @RequestParam(name = "sortDir", defaultValue = "asc") String sortDir) {

        Sort sort = sortDir.equalsIgnoreCase("desc")
                ? Sort.by(sortBy).descending()
                : Sort.by(sortBy).ascending();

        Pageable pageable = PageRequest.of(page, PaginationConfig.capSize(size), sort);

        Page<CommonLookupResponse> lookups = masterDataService.searchLookupsByCategory(categoryCode, searchTerm,
                pageable);

        return ResponseEntity.ok(ApiResponse.success(PagedResponse.from(lookups)));
    }

    @GetMapping("/common-lookup/divisions")
    @Operation(summary = "Get all divisions", description = "Retrieve all division lookups")
    public ResponseEntity<ApiResponse<List<CommonLookupResponse>>> getAllDivisions() {
        List<CommonLookupResponse> lookups = masterDataService.getAllLookups("DIV");
        return ResponseEntity.ok(ApiResponse.success(lookups));
    }

    @GetMapping("/common-lookup/divisions/search")
    @PreAuthorize("hasAuthority('PAYROLL_SETTINGS:VIEW_ALL')")
    @Operation(summary = "Search Divisions", description = "Search divisions with pagination")
    public ResponseEntity<ApiResponse<PagedResponse<CommonLookupResponse>>> searchDivisions(
            @Parameter(description = "Search term for division name") @RequestParam(required = false) String searchTerm,
            @Parameter(description = "Page number (0-based)") @RequestParam(defaultValue = "0") int page,
            @Parameter(description = "Page size") @RequestParam(defaultValue = "20") int size,
            @Parameter(description = "Sort field") @RequestParam(defaultValue = "lookupValue") String sortBy,
            @Parameter(description = "Sort direction (asc/desc)") @RequestParam(defaultValue = "asc") String sortDir) {

        Sort sort = sortDir.equalsIgnoreCase("desc")
                ? Sort.by(sortBy).descending()
                : Sort.by(sortBy).ascending();

        Pageable pageable = PageRequest.of(page, PaginationConfig.capSize(size), sort);

        Page<CommonLookupResponse> divisions = masterDataService.searchLookupsByCategory("DIV", searchTerm,
                pageable);

        return ResponseEntity.ok(ApiResponse.success(PagedResponse.from(divisions)));
    }

    @GetMapping("/common-lookup/departments")
    @Operation(summary = "Get all departments", description = "Retrieve all department lookups")
    public ResponseEntity<ApiResponse<List<CommonLookupResponse>>> getAllDepartments() {
        List<CommonLookupResponse> lookups = masterDataService.getAllLookups("DEPT");
        return ResponseEntity.ok(ApiResponse.success(lookups));
    }

    @GetMapping("/common-lookup/departments/search")
    @PreAuthorize("hasAuthority('PAYROLL_SETTINGS:VIEW_ALL')")
    @Operation(summary = "Search Departments", description = "Search departments with pagination")
    public ResponseEntity<ApiResponse<PagedResponse<CommonLookupResponse>>> searchDepartments(
            @Parameter(description = "Search term for department name") @RequestParam(required = false) String searchTerm,
            @Parameter(description = "Page number (0-based)") @RequestParam(defaultValue = "0") int page,
            @Parameter(description = "Page size") @RequestParam(defaultValue = "20") int size,
            @Parameter(description = "Sort field") @RequestParam(defaultValue = "lookupValue") String sortBy,
            @Parameter(description = "Sort direction (asc/desc)") @RequestParam(defaultValue = "asc") String sortDir) {

        Sort sort = sortDir.equalsIgnoreCase("desc")
                ? Sort.by(sortBy).descending()
                : Sort.by(sortBy).ascending();

        Pageable pageable = PageRequest.of(page, PaginationConfig.capSize(size), sort);

        Page<CommonLookupResponse> departments = masterDataService.searchLookupsByCategory("DEPT", searchTerm,
                pageable);

        return ResponseEntity.ok(ApiResponse.success(PagedResponse.from(departments)));
    }

    @GetMapping("/common-lookup/blood-groups")
    @Operation(summary = "Get all blood groups", description = "Retrieve all blood group lookups")
    public ResponseEntity<ApiResponse<List<CommonLookupResponse>>> getAllBloodGroups() {
        List<CommonLookupResponse> lookups = masterDataService.getAllLookups("BLOOD");
        return ResponseEntity.ok(ApiResponse.success(lookups));
    }

    @GetMapping("/common-lookup/blood-groups/search")
    @PreAuthorize("hasAuthority('PAYROLL_SETTINGS:VIEW_ALL')")
    @Operation(summary = "Search Blood Groups", description = "Search blood groups with pagination")
    public ResponseEntity<ApiResponse<PagedResponse<CommonLookupResponse>>> searchBloodGroups(
            @Parameter(description = "Search term for blood group name") @RequestParam(required = false) String searchTerm,
            @Parameter(description = "Page number (0-based)") @RequestParam(defaultValue = "0") int page,
            @Parameter(description = "Page size") @RequestParam(defaultValue = "20") int size,
            @Parameter(description = "Sort field") @RequestParam(defaultValue = "lookupValue") String sortBy,
            @Parameter(description = "Sort direction (asc/desc)") @RequestParam(defaultValue = "asc") String sortDir) {

        Sort sort = sortDir.equalsIgnoreCase("desc")
                ? Sort.by(sortBy).descending()
                : Sort.by(sortBy).ascending();

        Pageable pageable = PageRequest.of(page, PaginationConfig.capSize(size), sort);

        Page<CommonLookupResponse> bloodGroups = masterDataService.searchLookupsByCategory("BLOOD", searchTerm,
                pageable);

        return ResponseEntity.ok(ApiResponse.success(PagedResponse.from(bloodGroups)));
    }

    @GetMapping("/common-lookup/categories")
    @Operation(summary = "Get all categories", description = "Retrieve all job category lookups")
    public ResponseEntity<ApiResponse<List<CommonLookupResponse>>> getAllCategories() {
        List<CommonLookupResponse> lookups = masterDataService.getAllLookups("CAT");
        return ResponseEntity.ok(ApiResponse.success(lookups));
    }

    @GetMapping("/common-lookup/categories/search")
    @PreAuthorize("hasAuthority('PAYROLL_SETTINGS:VIEW_ALL')")
    @Operation(summary = "Search Categories", description = "Search job categories with pagination")
    public ResponseEntity<ApiResponse<PagedResponse<CommonLookupResponse>>> searchCategories(
            @Parameter(description = "Search term for category name") @RequestParam(required = false) String searchTerm,
            @Parameter(description = "Page number (0-based)") @RequestParam(defaultValue = "0") int page,
            @Parameter(description = "Page size") @RequestParam(defaultValue = "20") int size,
            @Parameter(description = "Sort field") @RequestParam(defaultValue = "lookupValue") String sortBy,
            @Parameter(description = "Sort direction (asc/desc)") @RequestParam(defaultValue = "asc") String sortDir) {

        Sort sort = sortDir.equalsIgnoreCase("desc")
                ? Sort.by(sortBy).descending()
                : Sort.by(sortBy).ascending();

        Pageable pageable = PageRequest.of(page, PaginationConfig.capSize(size), sort);

        Page<CommonLookupResponse> categories = masterDataService.searchLookupsByCategory("CAT", searchTerm, pageable);

        return ResponseEntity.ok(ApiResponse.success(PagedResponse.from(categories)));
    }

    @GetMapping("/common-lookup/kyc-categories")
    @Operation(summary = "Get all KYC categories", description = "Retrieve all KYC category lookups")
    public ResponseEntity<ApiResponse<List<CommonLookupResponse>>> getAllKycCategories() {
        List<CommonLookupResponse> lookups = masterDataService.getAllLookups("KYC_TYPE");
        return ResponseEntity.ok(ApiResponse.success(lookups));
    }

    @GetMapping("/common-lookup/kyc-categories/search")
    @PreAuthorize("hasAuthority('PAYROLL_SETTINGS:VIEW_ALL')")
    @Operation(summary = "Search KYC Categories", description = "Search KYC categories with pagination")
    public ResponseEntity<ApiResponse<PagedResponse<CommonLookupResponse>>> searchKycCategories(
            @Parameter(description = "Search term for KYC category name") @RequestParam(required = false) String searchTerm,
            @Parameter(description = "Page number (0-based)") @RequestParam(defaultValue = "0") int page,
            @Parameter(description = "Page size") @RequestParam(defaultValue = "20") int size,
            @Parameter(description = "Sort field") @RequestParam(defaultValue = "lookupValue") String sortBy,
            @Parameter(description = "Sort direction (asc/desc)") @RequestParam(defaultValue = "asc") String sortDir) {

        Sort sort = sortDir.equalsIgnoreCase("desc")
                ? Sort.by(sortBy).descending()
                : Sort.by(sortBy).ascending();

        Pageable pageable = PageRequest.of(page, PaginationConfig.capSize(size), sort);

        Page<CommonLookupResponse> kycCategories = masterDataService.searchLookupsByCategory("KYC_TYPE", searchTerm,
                pageable);

        return ResponseEntity.ok(ApiResponse.success(PagedResponse.from(kycCategories)));
    }

    @GetMapping("/common-lookup/{lookupId}")
    @PreAuthorize("hasAuthority('PAYROLL_SETTINGS:VIEW_ALL')")
    @Operation(summary = "Get lookup by ID", description = "Retrieve a specific common lookup by ID")
    public ResponseEntity<ApiResponse<CommonLookupResponse>> getLookupById(
            @Parameter(description = "Lookup ID") @PathVariable(name = "lookupId") Integer lookupId) {
        CommonLookupResponse lookup = masterDataService.getLookupById(lookupId);
        return ResponseEntity.ok(ApiResponse.success(lookup));
    }

    @PostMapping("/common-lookup")
    @PreAuthorize("hasAuthority('PAYROLL_SETTINGS:CREATE')")
    @Operation(summary = "Create common lookup", description = "Create a new common lookup entry")
    public ResponseEntity<ApiResponse<CommonLookupResponse>> createLookup(
            @Valid @RequestBody CommonLookupRequest request) {
        CommonLookupResponse lookup = masterDataService.createOrUpdateLookup(request);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success("Lookup created successfully", lookup));
    }

    @PutMapping("/common-lookup/{lookupId}")
    @PreAuthorize("hasAuthority('PAYROLL_SETTINGS:UPDATE')")
    @Operation(summary = "Update common lookup", description = "Update an existing common lookup entry")
    public ResponseEntity<ApiResponse<CommonLookupResponse>> updateLookup(
            @Parameter(description = "Lookup ID") @PathVariable(name = "lookupId") Integer lookupId,
            @Valid @RequestBody CommonLookupRequest request) {
        request.setLookupId(lookupId);
        CommonLookupResponse lookup = masterDataService.createOrUpdateLookup(request);
        return ResponseEntity.ok(ApiResponse.success("Lookup updated successfully", lookup));
    }

    @DeleteMapping("/common-lookup/{lookupId}")
    @PreAuthorize("hasAuthority('PAYROLL_SETTINGS:DELETE')")
    @Operation(summary = "Delete common lookup", description = "Delete a common lookup entry")
    public ResponseEntity<ApiResponse<Void>> deleteLookup(
            @Parameter(description = "Lookup ID") @PathVariable(name = "lookupId") Integer lookupId) {
        masterDataService.deleteLookup(lookupId);
        return ResponseEntity.ok(ApiResponse.success("Lookup deleted successfully", null));
    }

    // ===== Geo Tree Endpoints =====

    @GetMapping("/geo-tree")
    @Operation(summary = "Get all geo nodes", description = "Retrieve all geographic nodes with optional type and parentId filters")
    public ResponseEntity<ApiResponse<List<GeoTreeResponse>>> getAllGeoNodes(
            @Parameter(description = "Filter by node type (COUNTRY, STATE, DISTRICT)") @RequestParam(required = false) String nodeType,
            @Parameter(description = "Filter by parent geo ID") @RequestParam(required = false) Integer parentId) {
        List<GeoTreeResponse> nodes = masterDataService.getAllGeoNodes(nodeType, parentId);
        return ResponseEntity.ok(ApiResponse.success(nodes));
    }

    @GetMapping("/geo-tree/{geoId}")
    @PreAuthorize("hasAuthority('PAYROLL_SETTINGS:VIEW_ALL')")
    @Operation(summary = "Get geo node by ID", description = "Retrieve a specific geographic node by ID")
    public ResponseEntity<ApiResponse<GeoTreeResponse>> getGeoNodeById(
            @Parameter(description = "Geo node ID") @PathVariable Integer geoId) {
        GeoTreeResponse node = masterDataService.getGeoNodeById(geoId);
        return ResponseEntity.ok(ApiResponse.success(node));
    }

    @PostMapping("/geo-tree")
    @PreAuthorize("hasAuthority('PAYROLL_SETTINGS:CREATE')")
    @Operation(summary = "Create geo node", description = "Create a new geographic node")
    public ResponseEntity<ApiResponse<GeoTreeResponse>> createGeoNode(
            @Valid @RequestBody GeoTreeRequest request) {
        GeoTreeResponse node = masterDataService.createOrUpdateGeoNode(request);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success("Geo node created successfully", node));
    }

    @PutMapping("/geo-tree/{geoId}")
    @PreAuthorize("hasAuthority('PAYROLL_SETTINGS:UPDATE')")
    @Operation(summary = "Update geo node", description = "Update an existing geographic node")
    public ResponseEntity<ApiResponse<GeoTreeResponse>> updateGeoNode(
            @Parameter(description = "Geo node ID") @PathVariable Integer geoId,
            @Valid @RequestBody GeoTreeRequest request) {
        request.setGeoId(geoId);
        GeoTreeResponse node = masterDataService.createOrUpdateGeoNode(request);
        return ResponseEntity.ok(ApiResponse.success("Geo node updated successfully", node));
    }

    @DeleteMapping("/geo-tree/{geoId}")
    @PreAuthorize("hasAuthority('PAYROLL_SETTINGS:DELETE')")
    @Operation(summary = "Delete geo node", description = "Delete a geographic node")
    public ResponseEntity<ApiResponse<Void>> deleteGeoNode(
            @Parameter(description = "Geo node ID") @PathVariable Integer geoId) {
        masterDataService.deleteGeoNode(geoId);
        return ResponseEntity.ok(ApiResponse.success("Geo node deleted successfully", null));
    }

    // ===== Educational Tree Endpoints ======

    @GetMapping("/edu-tree")
    @Operation(summary = "Get all edu nodes", description = "Retrieve all education nodes with optional type filter")
    public ResponseEntity<ApiResponse<List<EduTreeResponse>>> getAllEduNodes(
            @Parameter(description = "Filter by node type (UNIVERSITY, INSTITUTION)") @RequestParam(required = false) String nodeType) {
        List<EduTreeResponse> nodes = masterDataService.getAllEduNodes(nodeType);
        return ResponseEntity.ok(ApiResponse.success(nodes));
    }

    @GetMapping("/edu-tree/institutions")
    @Operation(summary = "Get all institutions", description = "Retrieve all educational institutions")
    public ResponseEntity<ApiResponse<List<EduTreeResponse>>> getAllInstitutions() {
        List<EduTreeResponse> nodes = masterDataService.getAllEduNodes("INSTITUTION");
        return ResponseEntity.ok(ApiResponse.success(nodes));
    }

    @GetMapping("/edu-tree/universities")
    @Operation(summary = "Get all universities", description = "Retrieve all universities")
    public ResponseEntity<ApiResponse<List<EduTreeResponse>>> getAllUniversities() {
        List<EduTreeResponse> nodes = masterDataService.getAllEduNodes("UNIVERSITY");
        return ResponseEntity.ok(ApiResponse.success(nodes));
    }

    @GetMapping("/edu-tree/universities/search")
    @PreAuthorize("hasAuthority('PAYROLL_SETTINGS:VIEW_ALL')")
    @Operation(summary = "Search Universities", description = "Search universities with pagination")
    public ResponseEntity<ApiResponse<PagedResponse<EduTreeResponse>>> searchUniversities(
            @Parameter(description = "Search term for university name") @RequestParam(required = false) String searchTerm,
            @Parameter(description = "Page number (0-based)") @RequestParam(defaultValue = "0") int page,
            @Parameter(description = "Page size") @RequestParam(defaultValue = "20") int size,
            @Parameter(description = "Sort field") @RequestParam(defaultValue = "nodeName") String sortBy,
            @Parameter(description = "Sort direction (asc/desc)") @RequestParam(defaultValue = "asc") String sortDir) {

        Sort sort = sortDir.equalsIgnoreCase("desc")
                ? Sort.by(sortBy).descending()
                : Sort.by(sortBy).ascending();

        Pageable pageable = PageRequest.of(page, PaginationConfig.capSize(size), sort);

        Page<EduTreeResponse> universities = masterDataService.searchUniversities(searchTerm, pageable);

        return ResponseEntity.ok(ApiResponse.success(PagedResponse.from(universities)));
    }

    @GetMapping("/edu-tree/{eduNodeId}")
    @PreAuthorize("hasAuthority('PAYROLL_SETTINGS:VIEW_ALL')")
    @Operation(summary = "Get edu node by ID", description = "Retrieve a specific education node by ID")
    public ResponseEntity<ApiResponse<EduTreeResponse>> getEduNodeById(
            @Parameter(description = "Edu node ID") @PathVariable Integer eduNodeId) {
        EduTreeResponse node = masterDataService.getEduNodeById(eduNodeId);
        return ResponseEntity.ok(ApiResponse.success(node));
    }

    @GetMapping("/universities/{universityId}/institutions")
    @Operation(summary = "Get institutions by university", description = "Retrieve all institutions belonging to a specific university")
    public ResponseEntity<ApiResponse<List<EduTreeResponse>>> getInstitutionsByUniversity(
            @Parameter(description = "University ID (edu_node_id)") @PathVariable Integer universityId) {
        List<EduTreeResponse> institutions = masterDataService.getInstitutionsByUniversity(universityId);
        return ResponseEntity.ok(ApiResponse.success(institutions));
    }

    @PostMapping("/edu-tree")
    @PreAuthorize("hasAuthority('PAYROLL_SETTINGS:CREATE')")
    @Operation(summary = "Create edu node", description = "Create a new education node")
    public ResponseEntity<ApiResponse<EduTreeResponse>> createEduNode(
            @Valid @RequestBody EduTreeRequest request) {
        EduTreeResponse node = masterDataService.createOrUpdateEduNode(request);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success("Edu node created successfully", node));
    }

    @PutMapping("/edu-tree/{eduNodeId}")
    @PreAuthorize("hasAuthority('PAYROLL_SETTINGS:UPDATE')")
    @Operation(summary = "Update edu node", description = "Update an existing education node")
    public ResponseEntity<ApiResponse<EduTreeResponse>> updateEduNode(
            @Parameter(description = "Edu node ID") @PathVariable Integer eduNodeId,
            @Valid @RequestBody EduTreeRequest request) {
        request.setEduNodeId(eduNodeId);
        EduTreeResponse node = masterDataService.createOrUpdateEduNode(request);
        return ResponseEntity.ok(ApiResponse.success("Edu node updated successfully", node));
    }

    @DeleteMapping("/edu-tree/{eduNodeId}")
    @PreAuthorize("hasAuthority('PAYROLL_SETTINGS:DELETE')")
    @Operation(summary = "Delete edu node", description = "Delete an education node")
    public ResponseEntity<ApiResponse<Void>> deleteEduNode(
            @Parameter(description = "Edu node ID") @PathVariable Integer eduNodeId) {
        masterDataService.deleteEduNode(eduNodeId);
        return ResponseEntity.ok(ApiResponse.success("Edu node deleted successfully", null));
    }

    // ===== Bank Endpoints =====

    @GetMapping("/bank")
    @Operation(summary = "Get all active banks", description = "Retrieve all active banks")
    public ResponseEntity<ApiResponse<List<BankResponse>>> getAllBanks() {
        List<BankResponse> banks = bankService.getAllActiveBanks();
        return ResponseEntity.ok(ApiResponse.success(banks));
    }

    @GetMapping("/bank/search")
    @PreAuthorize("hasAuthority('PAYROLL_SETTINGS:VIEW_ALL')")
    @Operation(summary = "Search Banks", description = "Search banks with pagination")
    public ResponseEntity<ApiResponse<PagedResponse<BankResponse>>> searchBanks(
            @Parameter(description = "Search term for bank name") @RequestParam(required = false) String searchTerm,
            @Parameter(description = "Page number (0-based)") @RequestParam(defaultValue = "0") int page,
            @Parameter(description = "Page size") @RequestParam(defaultValue = "20") int size,
            @Parameter(description = "Sort field") @RequestParam(defaultValue = "bankName") String sortBy,
            @Parameter(description = "Sort direction (asc/desc)") @RequestParam(defaultValue = "asc") String sortDir) {

        Sort sort = sortDir.equalsIgnoreCase("desc")
                ? Sort.by(sortBy).descending()
                : Sort.by(sortBy).ascending();

        Pageable pageable = PageRequest.of(page, PaginationConfig.capSize(size), sort);

        Page<BankResponse> banks = bankService.searchBanks(searchTerm, pageable);

        return ResponseEntity.ok(ApiResponse.success(PagedResponse.from(banks)));
    }

    @GetMapping("/bank/{bankId}")
    @PreAuthorize("hasAuthority('PAYROLL_SETTINGS:VIEW_ALL')")
    @Operation(summary = "Get bank by ID", description = "Retrieve a specific bank by ID")
    public ResponseEntity<ApiResponse<BankResponse>> getBankById(
            @Parameter(description = "Bank ID") @PathVariable Integer bankId) {
        BankResponse bank = bankService.getBankById(bankId);
        return ResponseEntity.ok(ApiResponse.success(bank));
    }

    @PostMapping("/bank")
    @PreAuthorize("hasAuthority('PAYROLL_SETTINGS:CREATE')")
    @Operation(summary = "Create bank", description = "Create a new bank")
    public ResponseEntity<ApiResponse<BankResponse>> createBank(
            @Valid @RequestBody BankRequest request) {
        BankResponse bank = bankService.createBank(request);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success("Bank created successfully", bank));
    }

    @PutMapping("/bank/{bankId}")
    @PreAuthorize("hasAuthority('PAYROLL_SETTINGS:UPDATE')")
    @Operation(summary = "Update bank", description = "Update an existing bank")
    public ResponseEntity<ApiResponse<BankResponse>> updateBank(
            @Parameter(description = "Bank ID") @PathVariable Integer bankId,
            @Valid @RequestBody BankRequest request) {
        BankResponse bank = bankService.updateBank(bankId, request);
        return ResponseEntity.ok(ApiResponse.success("Bank updated successfully", bank));
    }

    @DeleteMapping("/bank/{bankId}")
    @PreAuthorize("hasAuthority('PAYROLL_SETTINGS:DELETE')")
    @Operation(summary = "Delete bank", description = "Delete a bank (only if no branches exist)")
    public ResponseEntity<ApiResponse<Void>> deleteBank(
            @Parameter(description = "Bank ID") @PathVariable Integer bankId) {
        bankService.deleteBank(bankId);
        return ResponseEntity.ok(ApiResponse.success("Bank deleted successfully", null));
    }

    @GetMapping("/bank/{bankId}/branches")
    @PreAuthorize("hasAuthority('PAYROLL_SETTINGS:VIEW_ALL')")
    @Operation(summary = "Get Branches by Bank ID", description = "Get all branches for a specific bank")
    public ResponseEntity<ApiResponse<PagedResponse<BankBranchResponse>>> getBranchesByBankId(
            @Parameter(description = "Bank ID") @PathVariable Integer bankId,
            @Parameter(description = "Search term for branch name or IFSC") @RequestParam(required = false) String searchTerm,
            @Parameter(description = "Page number (0-based)") @RequestParam(defaultValue = "0") int page,
            @Parameter(description = "Page size") @RequestParam(defaultValue = "20") int size,
            @Parameter(description = "Sort field") @RequestParam(defaultValue = "branchName") String sortBy,
            @Parameter(description = "Sort direction (asc/desc)") @RequestParam(defaultValue = "asc") String sortDir) {

        Sort sort = sortDir.equalsIgnoreCase("desc")
                ? Sort.by(sortBy).descending()
                : Sort.by(sortBy).ascending();

        Pageable pageable = PageRequest.of(page, PaginationConfig.capSize(size), sort);

        Page<BankBranchResponse> branches = masterDataService.getBranchesByBankId(bankId, searchTerm, pageable);

        return ResponseEntity.ok(ApiResponse.success(PagedResponse.from(branches)));
    }

    // ===== Fin Registry Endpoints =====

    @GetMapping("/bank-branch")
    @Operation(summary = "Get all bank branches", description = "Retrieve all bank branch details")
    public ResponseEntity<ApiResponse<List<BankBranchResponse>>> getAllBankBranches() {
        List<BankBranchResponse> branches = masterDataService.getAllBankBranches();
        return ResponseEntity.ok(ApiResponse.success(branches));
    }

    @GetMapping("/fin-registry/search")
    @PreAuthorize("hasAuthority('PAYROLL_SETTINGS:VIEW_ALL')")
    @Operation(summary = "Search Branches", description = "Search branches with pagination")
    public ResponseEntity<ApiResponse<PagedResponse<BankBranchResponse>>> searchBranches(
            @Parameter(description = "Search term for branch name or IFSC code") @RequestParam(required = false) String searchTerm,
            @Parameter(description = "Page number (0-based)") @RequestParam(defaultValue = "0") int page,
            @Parameter(description = "Page size") @RequestParam(defaultValue = "20") int size,
            @Parameter(description = "Sort field") @RequestParam(defaultValue = "branchName") String sortBy,
            @Parameter(description = "Sort direction (asc/desc)") @RequestParam(defaultValue = "asc") String sortDir) {

        Sort sort = sortDir.equalsIgnoreCase("desc")
                ? Sort.by(sortBy).descending()
                : Sort.by(sortBy).ascending();

        Pageable pageable = PageRequest.of(page, PaginationConfig.capSize(size), sort);

        Page<BankBranchResponse> branches = masterDataService.searchBranches(searchTerm, pageable);

        return ResponseEntity.ok(ApiResponse.success(PagedResponse.from(branches)));
    }

    @GetMapping("/bank-branch/{branchId}")
    @PreAuthorize("hasAuthority('PAYROLL_SETTINGS:VIEW_ALL')")
    @Operation(summary = "Get bank branch by ID", description = "Retrieve bank branch details by ID")
    public ResponseEntity<ApiResponse<BankBranchResponse>> getBankBranchById(
            @Parameter(description = "Branch ID") @PathVariable Integer branchId) {
        BankBranchResponse branch = masterDataService.getBankBranchById(branchId);
        return ResponseEntity.ok(ApiResponse.success(branch));
    }

    @GetMapping("/bank-branch/ifsc/{ifscCode}")
    @Operation(summary = "Get bank branch by IFSC", description = "Retrieve bank branch details by IFSC code")
    public ResponseEntity<ApiResponse<BankBranchResponse>> getBankBranchByIfsc(
            @Parameter(description = "IFSC code") @PathVariable String ifscCode) {
        BankBranchResponse branch = masterDataService.getBankBranchByIfsc(ifscCode);
        return ResponseEntity.ok(ApiResponse.success(branch));
    }

    @PostMapping("/bank-branch")
    @PreAuthorize("hasAuthority('PAYROLL_SETTINGS:CREATE')")
    @Operation(summary = "Create bank branch", description = "Create a new bank branch entry")
    public ResponseEntity<ApiResponse<BankBranchResponse>> createBankBranch(
            @Valid @RequestBody BankBranchRequest request) {
        BankBranchResponse branch = masterDataService.createOrUpdateBankBranch(request);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success("Bank branch created successfully", branch));
    }

    @PutMapping("/bank-branch/{branchId}")
    @PreAuthorize("hasAuthority('PAYROLL_SETTINGS:UPDATE')")
    @Operation(summary = "Update bank branch", description = "Update an existing bank branch entry")
    public ResponseEntity<ApiResponse<BankBranchResponse>> updateBankBranch(
            @Parameter(description = "Branch ID") @PathVariable Integer branchId,
            @Valid @RequestBody BankBranchRequest request) {
        request.setBranchId(branchId);
        BankBranchResponse branch = masterDataService.createOrUpdateBankBranch(request);
        return ResponseEntity.ok(ApiResponse.success("Bank branch updated successfully", branch));
    }

    @DeleteMapping("/bank-branch/{branchId}")
    @PreAuthorize("hasAuthority('PAYROLL_SETTINGS:DELETE')")
    @Operation(summary = "Delete bank branch", description = "Delete a bank branch entry")
    public ResponseEntity<ApiResponse<Void>> deleteBankBranch(
            @Parameter(description = "Branch ID") @PathVariable Integer branchId) {
        masterDataService.deleteBankBranch(branchId);
        return ResponseEntity.ok(ApiResponse.success("Bank branch deleted successfully", null));
    }

    @GetMapping("/fin-registry/bank-names")
    @Operation(summary = "Get distinct bank names", description = "Retrieve all distinct bank names from fin registry")
    public ResponseEntity<ApiResponse<List<String>>> getDistinctBankNames() {
        List<String> bankNames = masterDataService.getDistinctBankNames();
        return ResponseEntity.ok(ApiResponse.success(bankNames));
    }
}
