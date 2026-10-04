package com.jeevantech.payroll.controller.master;

import com.jeevantech.payroll.config.PaginationConfig;
import com.jeevantech.payroll.dto.response.ApiResponse;
import com.jeevantech.payroll.entity.master.MasterSalaryCalculationSetting;
import com.jeevantech.payroll.service.master.MasterSalaryCalculationSettingService;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.HashMap;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/master/salary-calculation-settings")
@RequiredArgsConstructor
public class MasterSalaryCalculationSettingController {

    private final MasterSalaryCalculationSettingService service;

    @GetMapping
    @PreAuthorize("hasAuthority('PAYROLL_SETTINGS:VIEW_ALL')")
    public ResponseEntity<ApiResponse<Map<String, Object>>> searchSettings(
            @RequestParam(required = false) String search,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size,
            @RequestParam(defaultValue = "id") String sortBy,
            @RequestParam(defaultValue = "desc") String sortDir) {

        Sort sort = sortDir.equalsIgnoreCase(Sort.Direction.ASC.name())
                ? Sort.by(sortBy).ascending()
                : Sort.by(sortBy).descending();
        // Cap page size to prevent unbounded queries (M6)
        int cappedSize = PaginationConfig.capSize(size);
        Pageable pageable = PageRequest.of(page, cappedSize, sort);

        Page<MasterSalaryCalculationSetting> result = service.searchSettings(search, pageable);

        Map<String, Object> response = new HashMap<>();
        response.put("content", result.getContent());
        response.put("totalElements", result.getTotalElements());
        response.put("totalPages", result.getTotalPages());
        response.put("currentPage", result.getNumber());
        response.put("pageSize", result.getSize());

        return ResponseEntity.ok(ApiResponse.success(response));
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('PAYROLL_SETTINGS:VIEW_ALL')")
    public ResponseEntity<ApiResponse<MasterSalaryCalculationSetting>> getSettingById(@PathVariable Integer id) {
        return ResponseEntity.ok(ApiResponse.success(service.getSettingById(id)));
    }

    @PostMapping
    @PreAuthorize("hasAuthority('PAYROLL_SETTINGS:CREATE')")
    public ResponseEntity<ApiResponse<MasterSalaryCalculationSetting>> createSetting(
            @jakarta.validation.Valid @RequestBody com.jeevantech.payroll.dto.request.master.MasterSalaryCalculationSettingRequest setting) {
        MasterSalaryCalculationSetting created = service.createSetting(setting);
        return ResponseEntity.ok(ApiResponse.success("Salary calculation setting created successfully", created));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAuthority('PAYROLL_SETTINGS:UPDATE')")
    public ResponseEntity<ApiResponse<MasterSalaryCalculationSetting>> updateSetting(
            @PathVariable Integer id,
            @jakarta.validation.Valid @RequestBody com.jeevantech.payroll.dto.request.master.MasterSalaryCalculationSettingRequest setting) {
        MasterSalaryCalculationSetting updated = service.updateSetting(id, setting);
        return ResponseEntity.ok(ApiResponse.success("Salary calculation setting updated successfully", updated));
    }
}
