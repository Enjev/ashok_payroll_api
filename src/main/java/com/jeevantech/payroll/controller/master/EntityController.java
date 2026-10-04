package com.jeevantech.payroll.controller.master;

import com.jeevantech.payroll.config.PaginationConfig;
import com.jeevantech.payroll.dto.request.auth.EntityOperationRequest;
import com.jeevantech.payroll.dto.request.auth.EntityRequest;
import com.jeevantech.payroll.dto.request.auth.OperationRequest;
import com.jeevantech.payroll.dto.response.ApiResponse;
import com.jeevantech.payroll.dto.response.auth.EntityOperationResponse;
import com.jeevantech.payroll.dto.response.auth.EntityResponse;
import com.jeevantech.payroll.dto.response.auth.OperationResponse;
import com.jeevantech.payroll.service.master.EntityService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
@SecurityRequirement(name = "Bearer Authentication")
@Tag(name = "Entity Management", description = "Entity, operation, and entity-operation mapping management APIs")
public class EntityController {

    private final EntityService entityService;

    // ===== Entity Management =====

    @GetMapping("/entities")
    @PreAuthorize("hasAuthority('WEBSITE_SETTINGS:VIEW_ALL')")
    @Operation(summary = "Get all entities", description = "Retrieve all entities")
    public ResponseEntity<ApiResponse<List<EntityResponse>>> getAllEntities() {
        List<EntityResponse> entities = entityService.getAllEntities();
        return ResponseEntity.ok(ApiResponse.success(entities));
    }

    @GetMapping("/entities/{entityId}")
    @PreAuthorize("hasAuthority('WEBSITE_SETTINGS:VIEW_ALL')")
    @Operation(summary = "Get entity by ID", description = "Retrieve a specific entity by ID")
    public ResponseEntity<ApiResponse<EntityResponse>> getEntityById(
            @Parameter(description = "Entity ID") @PathVariable Integer entityId) {
        EntityResponse entity = entityService.getEntityById(entityId);
        return ResponseEntity.ok(ApiResponse.success(entity));
    }

    @PostMapping("/entities")
    @PreAuthorize("hasAuthority('WEBSITE_SETTINGS:CREATE')")
    @Operation(summary = "Create entity", description = "Create a new entity")
    public ResponseEntity<ApiResponse<EntityResponse>> createEntity(
            @Valid @RequestBody EntityRequest request) {
        EntityResponse entity = entityService.createOrUpdateEntity(request);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success("Entity created successfully", entity));
    }

    @PutMapping("/entities/{entityId}")
    @PreAuthorize("hasAuthority('WEBSITE_SETTINGS:UPDATE')")
    @Operation(summary = "Update entity", description = "Update an existing entity")
    public ResponseEntity<ApiResponse<EntityResponse>> updateEntity(
            @Parameter(description = "Entity ID") @PathVariable Integer entityId,
            @Valid @RequestBody EntityRequest request) {
        request.setEntityId(entityId);
        EntityResponse entity = entityService.createOrUpdateEntity(request);
        return ResponseEntity.ok(ApiResponse.success("Entity updated successfully", entity));
    }

    @DeleteMapping("/entities/{entityId}")
    @PreAuthorize("hasAuthority('WEBSITE_SETTINGS:DELETE')")
    @Operation(summary = "Delete entity", description = "Delete an entity")
    public ResponseEntity<ApiResponse<Void>> deleteEntity(
            @Parameter(description = "Entity ID") @PathVariable Integer entityId) {
        entityService.deleteEntity(entityId);
        return ResponseEntity.ok(ApiResponse.success("Entity deleted successfully", null));
    }

    @GetMapping("/entities/search")
    @PreAuthorize("hasAuthority('WEBSITE_SETTINGS:VIEW_ALL')")
    @Operation(summary = "Search Entities", description = "Search entities with pagination")
    public ResponseEntity<ApiResponse<Map<String, Object>>> searchEntities(
            @Parameter(description = "Search term for entity code or name") @RequestParam(required = false) String searchTerm,
            @Parameter(description = "Page number (0-based)") @RequestParam(defaultValue = "0") int page,
            @Parameter(description = "Page size") @RequestParam(defaultValue = "20") int size,
            @Parameter(description = "Sort field") @RequestParam(defaultValue = "entityCode") String sortBy,
            @Parameter(description = "Sort direction (asc/desc)") @RequestParam(defaultValue = "asc") String sortDir) {

        org.springframework.data.domain.Sort sort = sortDir.equalsIgnoreCase("desc")
                ? org.springframework.data.domain.Sort.by(sortBy).descending()
                : org.springframework.data.domain.Sort.by(sortBy).ascending();

        org.springframework.data.domain.Pageable pageable = org.springframework.data.domain.PageRequest.of(page, PaginationConfig.capSize(size), sort);

        Page<EntityResponse> entities = entityService.searchEntities(searchTerm, pageable);

        Map<String, Object> response = new HashMap<>();
        response.put("content", entities.getContent());
        response.put("totalElements", entities.getTotalElements());
        response.put("totalPages", entities.getTotalPages());
        response.put("currentPage", entities.getNumber());
        response.put("pageSize", entities.getSize());

        return ResponseEntity.ok(ApiResponse.success(response));
    }

    // ===== Operation Management =====

    @GetMapping("/operations")
    @PreAuthorize("hasAuthority('WEBSITE_SETTINGS:VIEW_ALL')")
    @Operation(summary = "Get all operations", description = "Retrieve all operations")
    public ResponseEntity<ApiResponse<List<OperationResponse>>> getAllOperations() {
        List<OperationResponse> operations = entityService.getAllOperations();
        return ResponseEntity.ok(ApiResponse.success(operations));
    }

    @GetMapping("/operations/{operationId}")
    @PreAuthorize("hasAuthority('WEBSITE_SETTINGS:VIEW_ALL')")
    @Operation(summary = "Get operation by ID", description = "Retrieve a specific operation by ID")
    public ResponseEntity<ApiResponse<OperationResponse>> getOperationById(
            @Parameter(description = "Operation ID") @PathVariable Integer operationId) {
        OperationResponse operation = entityService.getOperationById(operationId);
        return ResponseEntity.ok(ApiResponse.success(operation));
    }

    @PostMapping("/operations")
    @PreAuthorize("hasAuthority('WEBSITE_SETTINGS:CREATE')")
    @Operation(summary = "Create operation", description = "Create a new operation")
    public ResponseEntity<ApiResponse<OperationResponse>> createOperation(
            @Valid @RequestBody OperationRequest request) {
        OperationResponse operation = entityService.createOrUpdateOperation(request);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success("Operation created successfully", operation));
    }

    @PutMapping("/operations/{operationId}")
    @PreAuthorize("hasAuthority('WEBSITE_SETTINGS:UPDATE')")
    @Operation(summary = "Update operation", description = "Update an existing operation")
    public ResponseEntity<ApiResponse<OperationResponse>> updateOperation(
            @Parameter(description = "Operation ID") @PathVariable Integer operationId,
            @Valid @RequestBody OperationRequest request) {
        request.setOperationId(operationId);
        OperationResponse operation = entityService.createOrUpdateOperation(request);
        return ResponseEntity.ok(ApiResponse.success("Operation updated successfully", operation));
    }

    @DeleteMapping("/operations/{operationId}")
    @PreAuthorize("hasAuthority('WEBSITE_SETTINGS:DELETE')")
    @Operation(summary = "Delete operation", description = "Delete an operation")
    public ResponseEntity<ApiResponse<Void>> deleteOperation(
            @Parameter(description = "Operation ID") @PathVariable Integer operationId) {
        entityService.deleteOperation(operationId);
        return ResponseEntity.ok(ApiResponse.success("Operation deleted successfully", null));
    }

    @GetMapping("/operations/search")
    @PreAuthorize("hasAuthority('WEBSITE_SETTINGS:VIEW_ALL')")
    @Operation(summary = "Search Operations", description = "Search operations with pagination")
    public ResponseEntity<ApiResponse<Map<String, Object>>> searchOperations(
            @Parameter(description = "Search term for operation name") @RequestParam(required = false) String searchTerm,
            @Parameter(description = "Page number (0-based)") @RequestParam(defaultValue = "0") int page,
            @Parameter(description = "Page size") @RequestParam(defaultValue = "20") int size,
            @Parameter(description = "Sort field") @RequestParam(defaultValue = "operationName") String sortBy,
            @Parameter(description = "Sort direction (asc/desc)") @RequestParam(defaultValue = "asc") String sortDir) {

        org.springframework.data.domain.Sort sort = sortDir.equalsIgnoreCase("desc")
                ? org.springframework.data.domain.Sort.by(sortBy).descending()
                : org.springframework.data.domain.Sort.by(sortBy).ascending();

        org.springframework.data.domain.Pageable pageable = org.springframework.data.domain.PageRequest.of(page, PaginationConfig.capSize(size), sort);

        Page<OperationResponse> operations = entityService.searchOperations(searchTerm, pageable);

        Map<String, Object> response = new HashMap<>();
        response.put("content", operations.getContent());
        response.put("totalElements", operations.getTotalElements());
        response.put("totalPages", operations.getTotalPages());
        response.put("currentPage", operations.getNumber());
        response.put("pageSize", operations.getSize());

        return ResponseEntity.ok(ApiResponse.success(response));
    }

    // ===== Entity-Operation Management =====

    @GetMapping("/entity-operations")
    @PreAuthorize("hasAuthority('WEBSITE_SETTINGS:VIEW_ALL')")
    @Operation(summary = "Get all entity-operations", description = "Retrieve all entity-operation mappings")
    public ResponseEntity<ApiResponse<List<EntityOperationResponse>>> getAllEntityOperations() {
        List<EntityOperationResponse> result = entityService.getAllEntityOperations();
        return ResponseEntity.ok(ApiResponse.success(result));
    }

    @GetMapping("/entity-operations/{id}")
    @PreAuthorize("hasAuthority('WEBSITE_SETTINGS:VIEW_ALL')")
    @Operation(summary = "Get entity-operation by ID", description = "Retrieve a specific entity-operation mapping by ID")
    public ResponseEntity<ApiResponse<EntityOperationResponse>> getEntityOperationById(
            @Parameter(description = "EntityOperation ID") @PathVariable Integer id) {
        EntityOperationResponse result = entityService.getEntityOperationById(id);
        return ResponseEntity.ok(ApiResponse.success(result));
    }

    @PostMapping("/entity-operations")
    @PreAuthorize("hasAuthority('WEBSITE_SETTINGS:CREATE')")
    @Operation(summary = "Create entity-operation", description = "Create a new entity-operation mapping")
    public ResponseEntity<ApiResponse<EntityOperationResponse>> createEntityOperation(
            @Valid @RequestBody EntityOperationRequest request) {
        EntityOperationResponse result = entityService.createOrUpdateEntityOperation(request);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success("Entity-operation created successfully", result));
    }

    @PutMapping("/entity-operations/{id}")
    @PreAuthorize("hasAuthority('WEBSITE_SETTINGS:UPDATE')")
    @Operation(summary = "Update entity-operation", description = "Update an existing entity-operation mapping")
    public ResponseEntity<ApiResponse<EntityOperationResponse>> updateEntityOperation(
            @Parameter(description = "EntityOperation ID") @PathVariable Integer id,
            @Valid @RequestBody EntityOperationRequest request) {
        request.setEntityOperationId(id);
        EntityOperationResponse result = entityService.createOrUpdateEntityOperation(request);
        return ResponseEntity.ok(ApiResponse.success("Entity-operation updated successfully", result));
    }

    @DeleteMapping("/entity-operations/{id}")
    @PreAuthorize("hasAuthority('WEBSITE_SETTINGS:DELETE')")
    @Operation(summary = "Delete entity-operation", description = "Delete an entity-operation mapping")
    public ResponseEntity<ApiResponse<Void>> deleteEntityOperation(
            @Parameter(description = "EntityOperation ID") @PathVariable Integer id) {
        entityService.deleteEntityOperation(id);
        return ResponseEntity.ok(ApiResponse.success("Entity-operation deleted successfully", null));
    }

    @GetMapping("/entity-operations/search")
    @PreAuthorize("hasAuthority('WEBSITE_SETTINGS:VIEW_ALL')")
    @Operation(summary = "Search Entity Operations", description = "Search entity-operation mappings with pagination")
    public ResponseEntity<ApiResponse<Map<String, Object>>> searchEntityOperations(
            @Parameter(description = "Search term for entity or operation name") @RequestParam(required = false) String searchTerm,
            @Parameter(description = "Page number (0-based)") @RequestParam(defaultValue = "0") int page,
            @Parameter(description = "Page size") @RequestParam(defaultValue = "20") int size,
            @Parameter(description = "Sort field") @RequestParam(defaultValue = "entityOperationId") String sortBy,
            @Parameter(description = "Sort direction (asc/desc)") @RequestParam(defaultValue = "asc") String sortDir) {

        org.springframework.data.domain.Sort sort = sortDir.equalsIgnoreCase("desc")
                ? org.springframework.data.domain.Sort.by(sortBy).descending()
                : org.springframework.data.domain.Sort.by(sortBy).ascending();

        org.springframework.data.domain.Pageable pageable = org.springframework.data.domain.PageRequest.of(page, PaginationConfig.capSize(size), sort);

        Page<EntityOperationResponse> entityOperations = entityService.searchEntityOperations(searchTerm, pageable);

        Map<String, Object> response = new HashMap<>();
        response.put("content", entityOperations.getContent());
        response.put("totalElements", entityOperations.getTotalElements());
        response.put("totalPages", entityOperations.getTotalPages());
        response.put("currentPage", entityOperations.getNumber());
        response.put("pageSize", entityOperations.getSize());

        return ResponseEntity.ok(ApiResponse.success(response));
    }
}
