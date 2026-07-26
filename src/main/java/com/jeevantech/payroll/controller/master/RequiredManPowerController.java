package com.jeevantech.payroll.controller.master;

import com.jeevantech.payroll.dto.response.ApiResponse;
import com.jeevantech.payroll.dto.response.PagedResponse;
import com.jeevantech.payroll.dto.master.RequiredManPowerRequest;
import com.jeevantech.payroll.dto.master.RequiredManPowerResponse;
import com.jeevantech.payroll.service.master.RequiredManPowerService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/master/required-man-power")
@RequiredArgsConstructor
public class RequiredManPowerController {

    private final RequiredManPowerService service;

    @PostMapping
    @PreAuthorize("hasAuthority('PAYROLL_SETTINGS:CREATE') or hasAuthority('PAYROLL_SETTINGS:MANAGE')")
    public ResponseEntity<ApiResponse<RequiredManPowerResponse>> create(@Valid @RequestBody RequiredManPowerRequest request) {
        RequiredManPowerResponse response = service.create(request);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success("Required Man Power created successfully", response));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAuthority('PAYROLL_SETTINGS:UPDATE') or hasAuthority('PAYROLL_SETTINGS:MANAGE')")
    public ResponseEntity<ApiResponse<RequiredManPowerResponse>> update(
            @PathVariable Integer id,
            @Valid @RequestBody RequiredManPowerRequest request) {
        RequiredManPowerResponse response = service.update(id, request);
        return ResponseEntity.ok(ApiResponse.success("Required Man Power updated successfully", response));
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('PAYROLL_SETTINGS:VIEW') or hasAuthority('PAYROLL_SETTINGS:VIEW_ALL')")
    public ResponseEntity<ApiResponse<RequiredManPowerResponse>> getById(@PathVariable Integer id) {
        return ResponseEntity.ok(ApiResponse.success("Success", service.getById(id)));
    }

    @GetMapping("/search")
    @PreAuthorize("hasAuthority('PAYROLL_SETTINGS:VIEW') or hasAuthority('PAYROLL_SETTINGS:VIEW_ALL')")
    public ResponseEntity<ApiResponse<PagedResponse<RequiredManPowerResponse>>> search(
            @RequestParam(required = false) String search,
            @RequestParam(required = false) Boolean isActive,
            Pageable pageable) {
        PagedResponse<RequiredManPowerResponse> response = service.search(search, isActive, pageable);
        return ResponseEntity.ok(ApiResponse.success("Success", response));
    }
}
