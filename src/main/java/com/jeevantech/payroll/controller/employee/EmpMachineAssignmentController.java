package com.jeevantech.payroll.controller.employee;

import com.jeevantech.payroll.dto.request.employee.MachineAssignmentRequest;
import com.jeevantech.payroll.dto.response.employee.MachineAssignmentResponse;
import com.jeevantech.payroll.entity.employee.EmpMachineAssignment;
import com.jeevantech.payroll.service.employee.EmpMachineAssignmentService;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.springframework.security.access.prepost.PreAuthorize;

@RestController
@RequestMapping("/api/v1/employee/machine-assignment")
@RequiredArgsConstructor
public class EmpMachineAssignmentController {

    private final EmpMachineAssignmentService service;


    @GetMapping("/unassigned")
    @PreAuthorize("hasAnyAuthority('WORK_MANAGEMENT:VIEW_ALL', 'WORK_MANAGEMENT:VIEW_OWN', 'ATTENDANCE:VIEW_ALL', 'EMPLOYEE:VIEW_ALL')")
    public ResponseEntity<com.jeevantech.payroll.dto.response.ApiResponse> getUnassignedEmployees(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @RequestParam(required = false) Integer branchId,
            @RequestParam(required = false) Integer departmentId,
            @RequestParam(required = false) Integer designationId,
            @RequestParam(required = false) Integer shiftId) {
        if (date == null) {
            date = LocalDate.now();
        }
        try {
            return ResponseEntity.ok(com.jeevantech.payroll.dto.response.ApiResponse.success(service.getUnassignedEmployees(date, branchId, departmentId, designationId, shiftId)));
        } catch (Exception e) {
            return ResponseEntity.status(500).body(com.jeevantech.payroll.dto.response.ApiResponse.error("Error: " + e.getMessage()));
        }
    }

    @GetMapping("/unassigned/{empNo}")
    @PreAuthorize("hasAnyAuthority('WORK_MANAGEMENT:VIEW_ALL', 'WORK_MANAGEMENT:VIEW_OWN', 'ATTENDANCE:VIEW_ALL', 'EMPLOYEE:VIEW_ALL')")
    public ResponseEntity<com.jeevantech.payroll.dto.response.ApiResponse> getUnassignedEmployeeByEmpNo(
            @PathVariable String empNo,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        if (date == null) {
            date = LocalDate.now();
        }
        try {
            return ResponseEntity.ok(com.jeevantech.payroll.dto.response.ApiResponse.success(service.getUnassignedEmployeeByEmpNo(empNo, date)));
        } catch (Exception e) {
            return ResponseEntity.status(500).body(com.jeevantech.payroll.dto.response.ApiResponse.error("Error: " + e.getMessage()));
        }
    }

    @GetMapping("/pending-performance")
    @PreAuthorize("hasAnyAuthority('WORK_MANAGEMENT:VIEW_ALL', 'WORK_MANAGEMENT:VIEW_OWN', 'ATTENDANCE:VIEW_ALL', 'EMPLOYEE:VIEW_ALL')")
    public ResponseEntity<com.jeevantech.payroll.dto.response.ApiResponse> getPendingPerformanceAssignments(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @RequestParam(required = false) Integer branchId,
            @RequestParam(required = false) Integer departmentId,
            @RequestParam(required = false) Integer designationId,
            @RequestParam(required = false) Integer shiftId) {
        if (date == null) {
            date = LocalDate.now();
        }
        return ResponseEntity.ok(com.jeevantech.payroll.dto.response.ApiResponse.success(service.getPendingPerformanceAssignments(date, branchId, departmentId, designationId, shiftId)));
    }

    @GetMapping("/completed")
    @PreAuthorize("hasAnyAuthority('WORK_MANAGEMENT:VIEW_ALL', 'WORK_MANAGEMENT:VIEW_OWN', 'ATTENDANCE:VIEW_ALL', 'EMPLOYEE:VIEW_ALL')")
    public ResponseEntity<com.jeevantech.payroll.dto.response.ApiResponse> getCompletedAssignments(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @RequestParam(required = false) Integer branchId,
            @RequestParam(required = false) Integer departmentId,
            @RequestParam(required = false) Integer designationId,
            @RequestParam(required = false) Integer shiftId) {
        if (date == null) {
            date = LocalDate.now();
        }
        return ResponseEntity.ok(com.jeevantech.payroll.dto.response.ApiResponse.success(service.getCompletedAssignments(date, branchId, departmentId, designationId, shiftId)));
    }

    @GetMapping("/completed/range")
    @PreAuthorize("hasAnyAuthority('WORK_MANAGEMENT:VIEW_ALL', 'WORK_MANAGEMENT:VIEW_OWN', 'ATTENDANCE:VIEW_ALL', 'EMPLOYEE:VIEW_ALL')")
    public ResponseEntity<com.jeevantech.payroll.dto.response.ApiResponse> getCompletedAssignmentsByRange(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate,
            @RequestParam(required = false) Integer branchId,
            @RequestParam(required = false) Integer departmentId,
            @RequestParam(required = false) Integer designationId,
            @RequestParam(required = false) Integer shiftId) {
        return ResponseEntity.ok(com.jeevantech.payroll.dto.response.ApiResponse.success(service.getCompletedAssignmentsByRange(startDate, endDate, branchId, departmentId, designationId, shiftId)));
    }

    @PostMapping
    @PreAuthorize("hasAnyAuthority('MACHINE_ASSIGNMENT:CREATE', 'EMPLOYEE:UPDATE')")
    public ResponseEntity<com.jeevantech.payroll.dto.response.ApiResponse> assignMachine(@RequestBody MachineAssignmentRequest request) {
        EmpMachineAssignment saved = service.assignMachine(request);
        return ResponseEntity.status(HttpStatus.CREATED).body(com.jeevantech.payroll.dto.response.ApiResponse.success("Machine assigned successfully", Map.of("id", saved.getId())));
    }

    @PutMapping("/{id}/performance")
    @PreAuthorize("hasAnyAuthority('MACHINE_ASSIGNMENT:UPDATE', 'EMPLOYEE:UPDATE')")
    public ResponseEntity<com.jeevantech.payroll.dto.response.ApiResponse> updatePerformance(
            @PathVariable Long id,
            @RequestBody MachineAssignmentRequest request) {
        service.updatePerformance(id, request);
        return ResponseEntity.ok(com.jeevantech.payroll.dto.response.ApiResponse.success("Success"));
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAnyAuthority('MACHINE_ASSIGNMENT:DELETE', 'EMPLOYEE:UPDATE')")
    public ResponseEntity<com.jeevantech.payroll.dto.response.ApiResponse> deleteAssignment(@PathVariable Long id) {
        service.deleteAssignment(id);
        return ResponseEntity.ok(com.jeevantech.payroll.dto.response.ApiResponse.success("Success"));
    }

    @GetMapping("/available-machines")
    @PreAuthorize("hasAnyAuthority('WORK_MANAGEMENT:VIEW_ALL', 'WORK_MANAGEMENT:VIEW_OWN', 'ATTENDANCE:VIEW_ALL', 'EMPLOYEE:VIEW_ALL')")
    public ResponseEntity<com.jeevantech.payroll.dto.response.ApiResponse> getAvailableMachines(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @RequestParam(required = false) Integer shiftId) {
        if (date == null) {
            date = LocalDate.now();
        }
        return ResponseEntity.ok(com.jeevantech.payroll.dto.response.ApiResponse.success(service.getAvailableMachines(date, shiftId)));
    }
}
