package com.jeevantech.payroll.controller.master;

import com.jeevantech.payroll.config.PaginationConfig;
import com.jeevantech.payroll.dto.master.AttendanceRewardDTO;
import com.jeevantech.payroll.dto.response.ApiResponse;
import com.jeevantech.payroll.service.master.AttendanceRewardService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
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
@RequestMapping("/api/v1/master/attendance-reward")
@RequiredArgsConstructor
@Tag(name = "Attendance Reward Master", description = "APIs for managing Attendance Rewards")
public class AttendanceRewardController {

    private final AttendanceRewardService service;

    @PostMapping
    @Operation(summary = "Create Attendance Reward")
    @PreAuthorize("hasAuthority('PAYROLL_SETTINGS:CREATE')")
    public ResponseEntity<ApiResponse<AttendanceRewardDTO>> create(@Valid @RequestBody AttendanceRewardDTO request) {
        AttendanceRewardDTO response = service.createAttendanceReward(request);
        return ResponseEntity.ok(ApiResponse.success("Attendance reward created successfully", response));
    }

    @PutMapping("/{id}")
    @Operation(summary = "Update Attendance Reward")
    @PreAuthorize("hasAuthority('PAYROLL_SETTINGS:UPDATE')")
    public ResponseEntity<ApiResponse<AttendanceRewardDTO>> update(
            @PathVariable(name = "id") Integer id,
            @Valid @RequestBody AttendanceRewardDTO request) {
        AttendanceRewardDTO response = service.updateAttendanceReward(id, request);
        return ResponseEntity.ok(ApiResponse.success("Attendance reward updated successfully", response));
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get Attendance Reward by ID")
    @PreAuthorize("hasAuthority('PAYROLL_SETTINGS:VIEW_ALL')")
    public ResponseEntity<ApiResponse<AttendanceRewardDTO>> getById(@PathVariable(name = "id") Integer id) {
        AttendanceRewardDTO response = service.getAttendanceRewardById(id);
        return ResponseEntity.ok(ApiResponse.success("Attendance reward fetched successfully", response));
    }

    @GetMapping("/search")
    @Operation(summary = "Search Attendance Rewards", description = "Search and filter attendance rewards with pagination")
    @PreAuthorize("hasAuthority('PAYROLL_SETTINGS:VIEW_ALL')")
    public ResponseEntity<ApiResponse<Map<String, Object>>> search(
            @Parameter(description = "Search term") @RequestParam(name = "searchTerm", required = false) String searchTerm,
            @Parameter(description = "Salary Category ID") @RequestParam(name = "categoryId", required = false) Integer categoryId,
            @Parameter(description = "Page number (0-based)") @RequestParam(name = "page", defaultValue = "0") int page,
            @Parameter(description = "Page size") @RequestParam(name = "size", defaultValue = "20") int size,
            @Parameter(description = "Sort field") @RequestParam(name = "sortBy", defaultValue = "id") String sortBy,
            @Parameter(description = "Sort direction (asc/desc)") @RequestParam(name = "sortDir", defaultValue = "asc") String sortDir) {

        Sort sort = sortDir.equalsIgnoreCase("desc")
                ? Sort.by(sortBy).descending()
                : Sort.by(sortBy).ascending();

        // Cap page size to prevent unbounded queries (M6)
        int cappedSize = PaginationConfig.capSize(size);
        Pageable pageable = PageRequest.of(page, cappedSize, sort);
        Page<AttendanceRewardDTO> rewards = service.searchAttendanceRewards(searchTerm, categoryId, pageable);

        Map<String, Object> response = new HashMap<>();
        response.put("content", rewards.getContent());
        response.put("totalElements", rewards.getTotalElements());
        response.put("totalPages", rewards.getTotalPages());
        response.put("currentPage", rewards.getNumber());
        response.put("pageSize", rewards.getSize());

        return ResponseEntity.ok(ApiResponse.success(response));
    }

    @DeleteMapping("/{id}")
    @Operation(summary = "Delete Attendance Reward")
    @PreAuthorize("hasAuthority('PAYROLL_SETTINGS:DELETE')")
    public ResponseEntity<ApiResponse<Void>> delete(@PathVariable(name = "id") Integer id) {
        service.deleteAttendanceReward(id);
        return ResponseEntity.ok(ApiResponse.success("Attendance reward deleted successfully", null));
    }
}
