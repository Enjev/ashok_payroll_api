package com.jeevantech.payroll.controller.employee;

import com.jeevantech.payroll.dto.request.employee.TaskAssignmentRequest;
import com.jeevantech.payroll.dto.request.employee.TaskCompletionRequest;
import com.jeevantech.payroll.dto.request.employee.TaskMembersAddRequest;
import com.jeevantech.payroll.dto.request.employee.TaskMembersReleaseRequest;
import com.jeevantech.payroll.dto.response.ApiResponse;
import com.jeevantech.payroll.dto.response.employee.TaskAssignmentResponse;
import com.jeevantech.payroll.dto.response.employee.TaskEmployeeOptionResponse;
import com.jeevantech.payroll.entity.employee.EmpTaskAssignment;
import com.jeevantech.payroll.service.employee.EmpTaskAssignmentService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/employee/task-assignment")
@RequiredArgsConstructor
@SecurityRequirement(name = "Bearer Authentication")
@Tag(name = "Task Assignment", description = "Task team assignment APIs (Work Management)")
public class EmpTaskAssignmentController {

    private static final String VIEW =
            "hasAnyAuthority('TASK_MANAGEMENT:VIEW_ALL', 'TASK_MANAGEMENT:VIEW_OWN')";

    private final EmpTaskAssignmentService service;

    @GetMapping("/available-employees")
    @PreAuthorize(VIEW)
    @Operation(summary = "In-punch employees with no machine job and no task team on the date")
    public ResponseEntity<ApiResponse<List<TaskEmployeeOptionResponse>>> getAvailableEmployees(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @RequestParam(required = false) Integer branchId,
            @RequestParam(required = false) Integer divisionId,
            @RequestParam(required = false) Integer departmentId,
            @RequestParam(required = false) Integer designationId) {
        LocalDate d = date != null ? date : LocalDate.now();
        return ResponseEntity.ok(ApiResponse.success(
                service.getAvailableEmployees(d, branchId, divisionId, departmentId, designationId)));
    }

    @GetMapping
    @PreAuthorize(VIEW)
    @Operation(summary = "Task assignments for a date")
    public ResponseEntity<ApiResponse<List<TaskAssignmentResponse>>> getAssignments(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @RequestParam(required = false) Long divisionId,
            @RequestParam(required = false) Long departmentId,
            @RequestParam(required = false) String status) {
        LocalDate d = date != null ? date : LocalDate.now();
        return ResponseEntity.ok(ApiResponse.success(service.getAssignments(d, divisionId, departmentId, status)));
    }

    @GetMapping("/{id}")
    @PreAuthorize(VIEW)
    @Operation(summary = "Task assignment detail")
    public ResponseEntity<ApiResponse<TaskAssignmentResponse>> getAssignment(@PathVariable Long id) {
        return ResponseEntity.ok(ApiResponse.success(service.getAssignment(id)));
    }

    @PostMapping
    @PreAuthorize("hasAuthority('TASK_ASSIGNMENT:CREATE')")
    @Operation(summary = "Create a task assignment")
    public ResponseEntity<ApiResponse<Map<String, Long>>> create(@Valid @RequestBody TaskAssignmentRequest request) {
        EmpTaskAssignment saved = service.create(request);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success("Task assigned successfully", Map.of("id", saved.getId())));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAuthority('TASK_ASSIGNMENT:UPDATE')")
    @Operation(summary = "Update a task assignment")
    public ResponseEntity<ApiResponse<Map<String, Long>>> update(@PathVariable Long id,
                                                                 @Valid @RequestBody TaskAssignmentRequest request) {
        EmpTaskAssignment saved = service.update(id, request);
        return ResponseEntity.ok(ApiResponse.success("Task assignment updated successfully", Map.of("id", saved.getId())));
    }

    @PostMapping("/{id}/members")
    @PreAuthorize("hasAuthority('TASK_ASSIGNMENT:UPDATE')")
    @Operation(summary = "Add people to a running task")
    public ResponseEntity<ApiResponse<Map<String, Long>>> addMembers(@PathVariable Long id,
                                                                     @Valid @RequestBody TaskMembersAddRequest request) {
        EmpTaskAssignment saved = service.addMembers(id, request);
        return ResponseEntity.ok(ApiResponse.success("Members added successfully", Map.of("id", saved.getId())));
    }

    @PostMapping("/{id}/members/release")
    @PreAuthorize("hasAuthority('TASK_ASSIGNMENT:UPDATE')")
    @Operation(summary = "Release people from a running task, optionally moving them to another task. "
            + "Releasing the last active member needs confirmClose=true (409 LAST_MEMBER_CONFIRM_REQUIRED otherwise).")
    public ResponseEntity<ApiResponse<Map<String, Long>>> releaseMembers(@PathVariable Long id,
                                                                         @Valid @RequestBody TaskMembersReleaseRequest request) {
        EmpTaskAssignment saved = service.releaseMembers(id, request);
        return ResponseEntity.ok(ApiResponse.success("Members released successfully", Map.of("id", saved.getId())));
    }

    @PutMapping("/{id}/complete")
    @PreAuthorize("hasAuthority('TASK_ASSIGNMENT:UPDATE')")
    @Operation(summary = "Complete a started task team (or change how a completed one was recorded)")
    public ResponseEntity<ApiResponse<Map<String, Long>>> complete(@PathVariable Long id,
                                                                   @Valid @RequestBody TaskCompletionRequest request) {
        EmpTaskAssignment saved = service.complete(id, request);
        return ResponseEntity.ok(ApiResponse.success("Task completed successfully", Map.of("id", saved.getId())));
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAuthority('TASK_ASSIGNMENT:DELETE')")
    @Operation(summary = "Delete a started task team, or reopen a completed one")
    public ResponseEntity<ApiResponse<Void>> delete(@PathVariable Long id) {
        List<String> notRestored = service.delete(id);
        if (!notRestored.isEmpty()) {
            return ResponseEntity.ok(ApiResponse.success("Task reopened, but " + String.join(", ", notRestored)
                    + " now work on another task and stay released. Add them back once they are free.", null));
        }
        return ResponseEntity.ok(ApiResponse.success("Task assignment deleted successfully", null));
    }
}
