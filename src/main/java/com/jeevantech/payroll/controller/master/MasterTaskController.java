package com.jeevantech.payroll.controller.master;

import com.jeevantech.payroll.config.PaginationConfig;
import com.jeevantech.payroll.dto.request.master.TaskRequest;
import com.jeevantech.payroll.dto.response.ApiResponse;
import com.jeevantech.payroll.dto.response.PagedResponse;
import com.jeevantech.payroll.dto.response.master.TaskResponse;
import com.jeevantech.payroll.service.master.MasterTaskService;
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
@RequestMapping("/api/v1/master/task")
@RequiredArgsConstructor
@SecurityRequirement(name = "Bearer Authentication")
@Tag(name = "Master Task", description = "Task type master management APIs")
public class MasterTaskController {

    private final MasterTaskService service;

    @PostMapping
    @PreAuthorize("hasAuthority('TASK_MASTER:CREATE')")
    @Operation(summary = "Create Task")
    public ResponseEntity<ApiResponse<TaskResponse>> createTask(@Valid @RequestBody TaskRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success("Task created successfully", service.createTask(request)));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAuthority('TASK_MASTER:UPDATE')")
    @Operation(summary = "Update Task")
    public ResponseEntity<ApiResponse<TaskResponse>> updateTask(@PathVariable Integer id, @Valid @RequestBody TaskRequest request) {
        return ResponseEntity.ok(ApiResponse.success("Task updated successfully", service.updateTask(id, request)));
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('TASK_MASTER:VIEW_ALL')")
    @Operation(summary = "Get Task by ID")
    public ResponseEntity<ApiResponse<TaskResponse>> getTaskById(@PathVariable Integer id) {
        return ResponseEntity.ok(ApiResponse.success(service.getTaskById(id)));
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAuthority('TASK_MASTER:DELETE')")
    @Operation(summary = "Delete Task")
    public ResponseEntity<ApiResponse<Void>> deleteTask(@PathVariable Integer id) {
        service.deleteTask(id);
        return ResponseEntity.ok(ApiResponse.success("Task deleted successfully", null));
    }

    @GetMapping("/search")
    @PreAuthorize("hasAuthority('TASK_MASTER:VIEW_ALL')")
    @Operation(summary = "Search Tasks")
    public ResponseEntity<ApiResponse<PagedResponse<TaskResponse>>> searchTasks(
            @RequestParam(required = false) String search,
            @RequestParam(required = false) Long divisionId,
            @RequestParam(required = false) Long departmentId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size,
            @RequestParam(defaultValue = "taskName") String sortBy,
            @RequestParam(defaultValue = "asc") String sortDir) {
        Sort sort = sortDir.equalsIgnoreCase("desc") ? Sort.by(sortBy).descending() : Sort.by(sortBy).ascending();
        Pageable pageable = PageRequest.of(page, PaginationConfig.capSize(size), sort);
        Page<TaskResponse> results = service.searchTasks(search, divisionId, departmentId, pageable);
        return ResponseEntity.ok(ApiResponse.success(PagedResponse.from(results)));
    }

    // Dropdown/reference source: any authenticated user.
    @GetMapping("/active")
    @Operation(summary = "Get all active Tasks")
    public ResponseEntity<ApiResponse<List<TaskResponse>>> getActiveTasks() {
        return ResponseEntity.ok(ApiResponse.success(service.getActiveTasks()));
    }
}
