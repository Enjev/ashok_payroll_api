package com.jeevantech.payroll.controller.master;

import com.jeevantech.payroll.config.PaginationConfig;
import com.jeevantech.payroll.dto.request.master.MachineRequest;
import com.jeevantech.payroll.dto.response.ApiResponse;
import com.jeevantech.payroll.dto.response.PagedResponse;
import com.jeevantech.payroll.dto.response.master.MachineResponse;
import com.jeevantech.payroll.service.master.MasterMachineService;
import io.swagger.v3.oas.annotations.Operation;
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
@RequestMapping("/api/v1/master/machine")
@RequiredArgsConstructor
@SecurityRequirement(name = "Bearer Authentication")
@Tag(name = "Master Machine", description = "Master Machine management APIs")
public class MasterMachineController {

    private final MasterMachineService service;

    @PostMapping
    @PreAuthorize("hasAuthority('PAYROLL_SETTINGS:CREATE')")
    @Operation(summary = "Create Machine")
    public ResponseEntity<ApiResponse<MachineResponse>> createMachine(@Valid @RequestBody MachineRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success("Machine created successfully", service.createMachine(request)));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAuthority('PAYROLL_SETTINGS:UPDATE')")
    @Operation(summary = "Update Machine")
    public ResponseEntity<ApiResponse<MachineResponse>> updateMachine(@PathVariable Integer id, @Valid @RequestBody MachineRequest request) {
        return ResponseEntity.ok(ApiResponse.success("Machine updated successfully", service.updateMachine(id, request)));
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('PAYROLL_SETTINGS:VIEW_ALL')")
    @Operation(summary = "Get Machine by ID")
    public ResponseEntity<ApiResponse<MachineResponse>> getMachineById(@PathVariable Integer id) {
        return ResponseEntity.ok(ApiResponse.success(service.getMachineById(id)));
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAuthority('PAYROLL_SETTINGS:DELETE')")
    @Operation(summary = "Delete Machine")
    public ResponseEntity<ApiResponse<Void>> deleteMachine(@PathVariable Integer id) {
        service.deleteMachine(id);
        return ResponseEntity.ok(ApiResponse.success("Machine deleted successfully", null));
    }

    @GetMapping("/search")
    @PreAuthorize("hasAuthority('PAYROLL_SETTINGS:VIEW_ALL')")
    @Operation(summary = "Search Machines")
    public ResponseEntity<ApiResponse<PagedResponse<MachineResponse>>> searchMachines(
            @RequestParam(required = false) String search,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size,
            @RequestParam(defaultValue = "machineName") String sortBy,
            @RequestParam(defaultValue = "asc") String sortDir) {
        Sort sort = sortDir.equalsIgnoreCase("desc") ? Sort.by(sortBy).descending() : Sort.by(sortBy).ascending();
        Pageable pageable = PageRequest.of(page, PaginationConfig.capSize(size), sort);
        Page<MachineResponse> results = service.searchMachines(search, pageable);
        return ResponseEntity.ok(ApiResponse.success(PagedResponse.from(results)));
    }

    // Dropdown/reference source: any authenticated user.
    @GetMapping("/active")
    @Operation(summary = "Get all active Machines")
    public ResponseEntity<ApiResponse<List<MachineResponse>>> getActiveMachines() {
        return ResponseEntity.ok(ApiResponse.success(service.getActiveMachines()));
    }
}
