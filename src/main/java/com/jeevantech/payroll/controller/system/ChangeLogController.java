package com.jeevantech.payroll.controller.system;

import com.jeevantech.payroll.dto.response.ApiResponse;
import com.jeevantech.payroll.service.system.ChangeLogService;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.List;

/** Change history: for the company's main admin and full support. A role, so it cannot be granted piecemeal. */
@RestController
@RequestMapping("/api/v1/change-log")
@RequiredArgsConstructor
@PreAuthorize("hasRole('SUPER_ADMIN')")
@SecurityRequirement(name = "Bearer Authentication")
@Tag(name = "Change History", description = "Who changed what, and when")
public class ChangeLogController {

    private final ChangeLogService changeLogService;

    @GetMapping
    public ResponseEntity<ApiResponse<ChangeLogService.Page>> search(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) String username,
            @RequestParam(required = false) String userType,
            @RequestParam(required = false) String action,
            @RequestParam(required = false) String table,
            @RequestParam(required = false) String recordKey,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "50") int size) {
        ChangeLogService.Filter filter = new ChangeLogService.Filter(from, to, username, userType, action, table, recordKey);
        return ResponseEntity.ok(ApiResponse.success(
                changeLogService.search(filter, Math.max(page, 0), Math.min(Math.max(size, 1), 200))));
    }

    @GetMapping("/tables")
    public ResponseEntity<ApiResponse<List<String>>> tables() {
        return ResponseEntity.ok(ApiResponse.success(changeLogService.tables()));
    }
}
