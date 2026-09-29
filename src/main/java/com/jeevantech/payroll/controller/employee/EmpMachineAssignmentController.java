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
    public ResponseEntity<?> getUnassignedEmployees(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @RequestParam(required = false) Integer branchId,
            @RequestParam(required = false) Integer departmentId,
            @RequestParam(required = false) Integer designationId,
            @RequestParam(required = false) Integer shiftId) {
        if (date == null) {
            date = LocalDate.now();
        }
        try {
            return ResponseEntity.ok(service.getUnassignedEmployees(date, branchId, departmentId, designationId, shiftId));
        } catch (Exception e) {
            return ResponseEntity.status(500).body("Error: " + e.getMessage() + " | Cause: " + (e.getCause() != null ? e.getCause().getMessage() : "null"));
        }
    }

    @GetMapping("/unassigned/{empNo}")
    @PreAuthorize("hasAnyAuthority('WORK_MANAGEMENT:VIEW_ALL', 'WORK_MANAGEMENT:VIEW_OWN', 'ATTENDANCE:VIEW_ALL', 'EMPLOYEE:VIEW_ALL')")
    public ResponseEntity<?> getUnassignedEmployeeByEmpNo(
            @PathVariable String empNo,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        if (date == null) {
            date = LocalDate.now();
        }
        try {
            return ResponseEntity.ok(service.getUnassignedEmployeeByEmpNo(empNo, date));
        } catch (Exception e) {
            return ResponseEntity.status(500).body("Error: " + e.getMessage() + " | Cause: " + (e.getCause() != null ? e.getCause().getMessage() : "null"));
        }
    }

    @GetMapping("/pending-performance")
    @PreAuthorize("hasAnyAuthority('WORK_MANAGEMENT:VIEW_ALL', 'WORK_MANAGEMENT:VIEW_OWN', 'ATTENDANCE:VIEW_ALL', 'EMPLOYEE:VIEW_ALL')")
    public ResponseEntity<List<MachineAssignmentResponse>> getPendingPerformanceAssignments(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @RequestParam(required = false) Integer branchId,
            @RequestParam(required = false) Integer departmentId,
            @RequestParam(required = false) Integer designationId,
            @RequestParam(required = false) Integer shiftId) {
        if (date == null) {
            date = LocalDate.now();
        }
        return ResponseEntity.ok(service.getPendingPerformanceAssignments(date, branchId, departmentId, designationId, shiftId));
    }

    @GetMapping("/completed")
    @PreAuthorize("hasAnyAuthority('WORK_MANAGEMENT:VIEW_ALL', 'WORK_MANAGEMENT:VIEW_OWN', 'ATTENDANCE:VIEW_ALL', 'EMPLOYEE:VIEW_ALL')")
    public ResponseEntity<List<MachineAssignmentResponse>> getCompletedAssignments(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @RequestParam(required = false) Integer branchId,
            @RequestParam(required = false) Integer departmentId,
            @RequestParam(required = false) Integer designationId,
            @RequestParam(required = false) Integer shiftId) {
        if (date == null) {
            date = LocalDate.now();
        }
        return ResponseEntity.ok(service.getCompletedAssignments(date, branchId, departmentId, designationId, shiftId));
    }

    @GetMapping("/completed/range")
    @PreAuthorize("hasAnyAuthority('WORK_MANAGEMENT:VIEW_ALL', 'WORK_MANAGEMENT:VIEW_OWN', 'ATTENDANCE:VIEW_ALL', 'EMPLOYEE:VIEW_ALL')")
    public ResponseEntity<List<MachineAssignmentResponse>> getCompletedAssignmentsByRange(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate,
            @RequestParam(required = false) Integer branchId,
            @RequestParam(required = false) Integer departmentId,
            @RequestParam(required = false) Integer designationId,
            @RequestParam(required = false) Integer shiftId) {
        return ResponseEntity.ok(service.getCompletedAssignmentsByRange(startDate, endDate, branchId, departmentId, designationId, shiftId));
    }

    @PostMapping
    @PreAuthorize("hasAnyAuthority('MACHINE_ASSIGNMENT:CREATE', 'ATTENDANCE:ADMIN', 'EMPLOYEE:UPDATE')")
    public ResponseEntity<Map<String, Long>> assignMachine(@RequestBody MachineAssignmentRequest request) {
        EmpMachineAssignment saved = service.assignMachine(request);
        return ResponseEntity.status(HttpStatus.CREATED).body(Map.of("id", saved.getId()));
    }

    @PutMapping("/{id}/performance")
    @PreAuthorize("hasAnyAuthority('MACHINE_ASSIGNMENT:UPDATE', 'ATTENDANCE:ADMIN', 'EMPLOYEE:UPDATE')")
    public ResponseEntity<Void> updatePerformance(
            @PathVariable Long id,
            @RequestBody MachineAssignmentRequest request) {
        service.updatePerformance(id, request);
        return ResponseEntity.ok().build();
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAnyAuthority('MACHINE_ASSIGNMENT:DELETE', 'ATTENDANCE:ADMIN', 'EMPLOYEE:UPDATE')")
    public ResponseEntity<Void> deleteAssignment(@PathVariable Long id) {
        service.deleteAssignment(id);
        return ResponseEntity.ok().build();
    }

    @GetMapping("/available-machines")
    @PreAuthorize("hasAnyAuthority('WORK_MANAGEMENT:VIEW_ALL', 'WORK_MANAGEMENT:VIEW_OWN', 'ATTENDANCE:VIEW_ALL', 'EMPLOYEE:VIEW_ALL')")
    public ResponseEntity<List<com.jeevantech.payroll.entity.master.MasterMachine>> getAvailableMachines(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @RequestParam(required = false) Integer shiftId) {
        if (date == null) {
            date = LocalDate.now();
        }
        return ResponseEntity.ok(service.getAvailableMachines(date, shiftId));
    }
}
