package com.jeevantech.payroll.controller.salary;

import com.jeevantech.payroll.dto.response.ApiResponse;
import com.jeevantech.payroll.service.salary.SalaryAdjustmentService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/salary/adjustments")
@RequiredArgsConstructor
@SecurityRequirement(name = "Bearer Authentication")
@Tag(name = "Salary Adjustments", description = "Incentives and deductions")
public class SalaryAdjustmentController {

    private final SalaryAdjustmentService adjustmentService;

    @GetMapping
    @PreAuthorize("hasAnyAuthority('SALARY_ASSIGNMENT:VIEW_ALL', 'SALARY_ASSIGNMENT:VIEW_OWN', 'SALARY_ASSIGNMENT:EDIT')")
    @Operation(summary = "List adjustments")
    public ResponseEntity<ApiResponse<Map<String, Object>>> list(
            @RequestParam(required = false) String empNo,
            @RequestParam(required = false) String payMonth,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        var p = adjustmentService.list(empNo, payMonth, PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "id")));
        Map<String, Object> body = new HashMap<>();
        body.put("content", p.getContent());
        body.put("totalElements", p.getTotalElements());
        return ResponseEntity.ok(ApiResponse.success(body));
    }

    @PostMapping
    @PreAuthorize("hasAuthority('SALARY_ASSIGNMENT:EDIT')")
    @Operation(summary = "Create adjustment")
    public ResponseEntity<ApiResponse<Map<String, Object>>> create(@RequestBody Map<String, Object> body) {
        return ResponseEntity.ok(ApiResponse.success("Created", adjustmentService.create(
                (String) body.get("empNo"),
                Integer.parseInt(body.get("variableId").toString()),
                new BigDecimal(body.get("amount").toString()),
                LocalDate.parse(body.get("effectiveDate").toString()),
                body.get("payMonth") != null ? body.get("payMonth").toString() : null,
                body.get("remarks") != null ? body.get("remarks").toString() : null)));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAuthority('SALARY_ASSIGNMENT:EDIT')")
    @Operation(summary = "Update adjustment")
    public ResponseEntity<ApiResponse<Map<String, Object>>> update(
            @PathVariable Long id, @RequestBody Map<String, Object> body) {
        return ResponseEntity.ok(ApiResponse.success("Updated", adjustmentService.update(
                id,
                new BigDecimal(body.get("amount").toString()),
                LocalDate.parse(body.get("effectiveDate").toString()),
                body.get("payMonth") != null ? body.get("payMonth").toString() : null,
                body.get("remarks") != null ? body.get("remarks").toString() : null)));
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAuthority('SALARY_ASSIGNMENT:DELETE')")
    @Operation(summary = "Soft-delete adjustment")
    public ResponseEntity<ApiResponse<Void>> delete(@PathVariable Long id) {
        adjustmentService.softDelete(id);
        return ResponseEntity.ok(ApiResponse.success("Deleted", null));
    }
}
