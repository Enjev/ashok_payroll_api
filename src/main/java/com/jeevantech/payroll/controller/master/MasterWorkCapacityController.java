package com.jeevantech.payroll.controller.master;

import com.jeevantech.payroll.config.PaginationConfig;
import com.jeevantech.payroll.dto.master.MasterWorkCapacityDto;
import com.jeevantech.payroll.service.master.MasterWorkCapacityService;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import jakarta.validation.Valid;
import java.util.List;

@RestController
@RequestMapping("/api/v1/master/work-capacity")
@RequiredArgsConstructor
public class MasterWorkCapacityController {

    private final MasterWorkCapacityService service;

    @PostMapping
    @PreAuthorize("hasAuthority('PAYROLL_SETTINGS:CREATE')")
    public ResponseEntity<MasterWorkCapacityDto> createWorkCapacity(@Valid @RequestBody MasterWorkCapacityDto dto) {
        return new ResponseEntity<>(service.createWorkCapacity(dto), HttpStatus.CREATED);
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAuthority('PAYROLL_SETTINGS:UPDATE')")
    public ResponseEntity<MasterWorkCapacityDto> updateWorkCapacity(
            @PathVariable Integer id, 
            @Valid @RequestBody MasterWorkCapacityDto dto) {
        return ResponseEntity.ok(service.updateWorkCapacity(id, dto));
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('PAYROLL_SETTINGS:VIEW_ALL')")
    public ResponseEntity<MasterWorkCapacityDto> getWorkCapacityById(@PathVariable Integer id) {
        return ResponseEntity.ok(service.getWorkCapacityById(id));
    }

    @GetMapping("/search")
    @PreAuthorize("hasAuthority('PAYROLL_SETTINGS:VIEW_ALL')")
    public ResponseEntity<Page<MasterWorkCapacityDto>> searchWorkCapacity(
            @RequestParam(required = false) String search,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size) {
        return ResponseEntity.ok(service.searchWorkCapacity(search, page, PaginationConfig.capSize(size)));
    }

    // Dropdown/reference source: any authenticated user.
    @GetMapping("/active")
    public ResponseEntity<List<MasterWorkCapacityDto>> getAllActiveWorkCapacities() {
        return ResponseEntity.ok(service.getAllActiveWorkCapacities());
    }
}
