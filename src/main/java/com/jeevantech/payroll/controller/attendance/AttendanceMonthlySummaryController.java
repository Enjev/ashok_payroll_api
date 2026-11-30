package com.jeevantech.payroll.controller.attendance;

import com.jeevantech.payroll.config.PaginationConfig;
import com.jeevantech.payroll.dto.response.ApiResponse;
import com.jeevantech.payroll.dto.response.PagedResponse;
import com.jeevantech.payroll.dto.response.tams.AttendanceMonthlySummaryResponse;
import com.jeevantech.payroll.entity.tams.EmpAttendMonthlySummary;
import com.jeevantech.payroll.dto.system.JobRunResponseDTO;
import com.jeevantech.payroll.entity.system.JobRun;
import com.jeevantech.payroll.repository.system.JobRunRepository;
import com.jeevantech.payroll.service.attendance.MonthlyAttendanceConsolidationService;
import com.jeevantech.payroll.service.attendance.MonthlyConsolidationRunner;
import com.jeevantech.payroll.service.system.JobRunService;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.time.YearMonth;
import java.util.List;
import java.util.stream.Collectors;

/**
 * REST API for the Monthly Attendance Consolidation lifecycle.
 *
 * <h3>Workflow</h3>
 * <pre>
 *   POST /consolidate/{year}/{month}        ← start async aggregation → DRAFT (202 + job run)
 *   GET  /consolidate/status/{year}/{month} ← poll the latest consolidation job
 *   POST /consolidate/{empNo}/{year}/{month} ← single-employee variant
 *   GET  /{year}/{month}                    ← review all summaries
 *   GET  /{empNo}/{year}/{month}            ← review one employee
 *   POST /finalize/{year}/{month}           ← bulk lock (DRAFT → FINALIZED)
 *   POST /finalize/{id}                     ← single lock
 *   POST /unfinalize/{id}                   ← revert (FINALIZED → DRAFT)
 * </pre>
 *
 * Reads require {@code MONTHLY_SUMMARY:VIEW_ALL}; consolidate needs {@code MONTHLY_SUMMARY:CREATE}; finalize and unfinalize need {@code MONTHLY_SUMMARY:UPDATE}.
 */
@RestController
@RequestMapping("/api/v1/attendance/monthly-summary")
@RequiredArgsConstructor
@SecurityRequirement(name = "Bearer Authentication")
@Tag(name = "Monthly Attendance Summary",
     description = "Consolidate, review, and finalize monthly attendance before payroll runs")
public class AttendanceMonthlySummaryController {

    private static final String CONSOLIDATION_JOB_TYPE = "ATTENDANCE_MONTHLY_CONSOLIDATION";

    private final MonthlyAttendanceConsolidationService consolidationService;
    private final MonthlyConsolidationRunner consolidationRunner;
    private final JobRunService jobRunService;
    private final JobRunRepository jobRunRepository;
    private final com.jeevantech.payroll.service.attendance.AttendanceFreshnessService freshnessService;

    // ══════════════════════════════════════════════════════════════════════
    //  CONSOLIDATION
    // ══════════════════════════════════════════════════════════════════════

    /**
     * Start aggregating daily attendance for ALL active employees into monthly summary rows.
     * Runs in the background (takes minutes for the whole mill): returns 202 with the job run
     * immediately; poll {@code GET /consolidate/status/{year}/{month}} for progress.
     * Safe to call multiple times — overwrites DRAFT rows, skips FINALIZED ones.
     */
    @PostMapping("/consolidate/{year}/{month}")
    @Operation(summary = "Start bulk monthly attendance consolidation (async)",
               description = "Starts a background job that aggregates daily records for all active employees into "
                           + "EmpAttendMonthlySummary rows (DRAFT). Returns the job run; poll the status endpoint. "
                           + "Safe to re-run; FINALIZED rows are skipped. Rejected if already running for the month.")
    @PreAuthorize("hasAuthority('MONTHLY_SUMMARY:CREATE')")
    public ResponseEntity<ApiResponse<JobRunResponseDTO>> consolidateAll(
            @Parameter(description = "Year (e.g. 2026)")  @PathVariable int year,
            @Parameter(description = "Month (1–12)")      @PathVariable int month,
            Authentication auth) {

        String period = YearMonth.of(year, month).toString();
        String requestedBy = auth != null ? auth.getName() : "SYSTEM";
        JobRun run = jobRunService.startJobRun(CONSOLIDATION_JOB_TYPE, period, "MANUAL", requestedBy);
        consolidationRunner.run(run.getId(), year, month);
        return ResponseEntity.accepted().body(ApiResponse.success(
                "Consolidation started for " + period, jobRunService.toResponseDTO(run)));
    }

    /**
     * Latest consolidation job for the month (data is null if none has ever run).
     */
    @GetMapping("/consolidate/status/{year}/{month}")
    @PreAuthorize("hasAuthority('MONTHLY_SUMMARY:CREATE')")
    @Operation(summary = "Status of the latest bulk consolidation for a month")
    public ResponseEntity<ApiResponse<JobRunResponseDTO>> consolidationStatus(
            @PathVariable int year, @PathVariable int month) {

        String period = YearMonth.of(year, month).toString();
        JobRunResponseDTO dto = jobRunRepository
                .findFirstByJobTypeAndPeriodOrderByStartedAtDesc(CONSOLIDATION_JOB_TYPE, period)
                .map(jobRunService::toResponseDTO)
                .orElse(null);
        return ResponseEntity.ok(ApiResponse.success("Consolidation status", dto));
    }

    /**
     * Aggregate daily attendance for a single employee.
     */
    @PostMapping("/consolidate/{empNo}/{year}/{month}")
    @PreAuthorize("hasAuthority('MONTHLY_SUMMARY:CREATE')")
    @Operation(summary = "Consolidate monthly attendance for one employee",
               description = "Re-aggregate daily records for a specific employee. "
                           + "Throws 400 if the record is already FINALIZED.")
    public ResponseEntity<ApiResponse<AttendanceMonthlySummaryResponse>> consolidateOne(
            @Parameter(description = "Employee number") @PathVariable String empNo,
            @Parameter(description = "Year")            @PathVariable int year,
            @Parameter(description = "Month (1–12)")    @PathVariable int month) {

        EmpAttendMonthlySummary summary = consolidationService.consolidateForEmployee(empNo, year, month);
        return ResponseEntity.ok(ApiResponse.success(
                "Consolidated attendance for " + empNo, consolidationService.toResponse(summary)));
    }

    // ══════════════════════════════════════════════════════════════════════
    //  READ
    // ══════════════════════════════════════════════════════════════════════

    /**
     * Return all monthly summaries for a given year/month.
     * Uses a JOIN FETCH query — no N+1 on employee or branch associations.
     */
    @GetMapping("/{year}/{month}")
    @PreAuthorize("hasAuthority('MONTHLY_SUMMARY:VIEW_ALL')")
    @Operation(summary = "Get all monthly summaries for a month",
               description = "Returns every employee's monthly attendance summary (all statuses). "
                           + "Uses JOIN FETCH to prevent N+1 queries.")
    public ResponseEntity<ApiResponse<?>> getAllForMonth(
            @Parameter(description = "Year")                  @PathVariable int year,
            @Parameter(description = "Month (1–12)")          @PathVariable int month,
            @Parameter(description = "Page number (0-based)") @RequestParam(required = false) Integer page,
            @Parameter(description = "Page size")             @RequestParam(required = false) Integer size,
            @RequestParam(required = false) String branch,
            @RequestParam(required = false) String division,
            @RequestParam(required = false) String department,
            @RequestParam(required = false) String designation,
            @RequestParam(required = false) String salaryCategory,
            @RequestParam(required = false) String accommodation,
            @RequestParam(required = false) String gender,
            @RequestParam(required = false) String search) {

        List<AttendanceMonthlySummaryResponse> responses = consolidationService.getAllForMonth(year, month)
                .stream()
                .map(consolidationService::toResponse)
                .collect(Collectors.toList());

        if (branch != null && !branch.isBlank()) {
            String b = branch.trim().toLowerCase();
            responses = responses.stream().filter(r ->
                    (r.getBranchId() != null && String.valueOf(r.getBranchId()).equals(b)) ||
                    (r.getBranchName() != null && r.getBranchName().trim().equalsIgnoreCase(b))
            ).collect(Collectors.toList());
        }
        if (division != null && !division.isBlank()) {
            String d = division.trim().toLowerCase();
            responses = responses.stream().filter(r ->
                    (r.getDivisionId() != null && String.valueOf(r.getDivisionId()).equals(d)) ||
                    (r.getDivisionName() != null && r.getDivisionName().trim().equalsIgnoreCase(d))
            ).collect(Collectors.toList());
        }
        if (department != null && !department.isBlank()) {
            String dp = department.trim().toLowerCase();
            responses = responses.stream().filter(r ->
                    (r.getDepartmentId() != null && String.valueOf(r.getDepartmentId()).equals(dp)) ||
                    (r.getDepartmentName() != null && r.getDepartmentName().trim().equalsIgnoreCase(dp))
            ).collect(Collectors.toList());
        }
        if (designation != null && !designation.isBlank()) {
            String ds = designation.trim().toLowerCase();
            responses = responses.stream().filter(r ->
                    (r.getDesignationId() != null && String.valueOf(r.getDesignationId()).equals(ds)) ||
                    (r.getDesignationName() != null && r.getDesignationName().trim().equalsIgnoreCase(ds))
            ).collect(Collectors.toList());
        }
        if (salaryCategory != null && !salaryCategory.isBlank()) {
            String sc = salaryCategory.trim().toLowerCase();
            responses = responses.stream().filter(r ->
                    (r.getSalaryCategoryId() != null && String.valueOf(r.getSalaryCategoryId()).equals(sc)) ||
                    (r.getSalaryCategoryName() != null && r.getSalaryCategoryName().trim().equalsIgnoreCase(sc))
            ).collect(Collectors.toList());
        }
        if (accommodation != null && !accommodation.isBlank()) {
            String ac = accommodation.trim().toLowerCase();
            responses = responses.stream().filter(r ->
                    (r.getAccommodationId() != null && String.valueOf(r.getAccommodationId()).equals(ac)) ||
                    (r.getAccommodationName() != null && r.getAccommodationName().trim().equalsIgnoreCase(ac))
            ).collect(Collectors.toList());
        }
        if (gender != null && !gender.isBlank()) {
            String g = gender.trim().toLowerCase();
            responses = responses.stream().filter(r ->
                    r.getGender() != null && r.getGender().trim().equalsIgnoreCase(g)
            ).collect(Collectors.toList());
        }
        if (search != null && !search.isBlank()) {
            String q = search.trim().toLowerCase();
            responses = responses.stream().filter(r ->
                    (r.getEmpNo() != null && r.getEmpNo().toLowerCase().contains(q)) ||
                    (r.getEmpName() != null && r.getEmpName().toLowerCase().contains(q))
            ).collect(Collectors.toList());
        }

        // The flag alone misses an edit that raced a consolidation; compare against the daily rows too.
        java.util.Set<String> staleNow = freshnessService.staleEmpNos(year, month);
        responses.forEach(r -> { if (staleNow.contains(r.getEmpNo())) r.setStale(true); });

        long finalized = responses.stream().filter(r -> "FINALIZED".equalsIgnoreCase(r.getStatus())).count();
        long draft = responses.size() - finalized;

        if (page != null || size != null) {
            int pageNum = page != null ? Math.max(0, page) : 0;
            int pageSize = size != null ? PaginationConfig.capSize(Math.max(1, size)) : 10;
            int total = responses.size();
            int start = Math.min(pageNum * pageSize, total);
            int end = Math.min(start + pageSize, total);
            List<AttendanceMonthlySummaryResponse> pagedContent = (start <= total)
                    ? responses.subList(start, end)
                    : List.of();
            Page<AttendanceMonthlySummaryResponse> paged = new PageImpl<>(pagedContent, PageRequest.of(pageNum, pageSize), total);
            PagedResponse<AttendanceMonthlySummaryResponse> pagedResp = PagedResponse.from(paged);
            pagedResp.setFinalizedCount(finalized);
            pagedResp.setDraftCount(draft);
            return ResponseEntity.ok(ApiResponse.success(
                    "Fetched " + total + " monthly summary record(s)", pagedResp));
        }

        return ResponseEntity.ok(ApiResponse.success(
                "Fetched " + responses.size() + " monthly summary record(s)", responses));
    }

    /**
     * Return the monthly summary for a single employee.
     */
    @GetMapping("/{empNo}/{year}/{month}")
    @PreAuthorize("hasAnyAuthority('MONTHLY_SUMMARY:VIEW_ALL', 'ATTENDANCE:VIEW_OWN')")
    @Operation(summary = "Get monthly summary for one employee")
    public ResponseEntity<ApiResponse<AttendanceMonthlySummaryResponse>> getOne(
            @Parameter(description = "Employee number") @PathVariable String empNo,
            @Parameter(description = "Year")            @PathVariable int year,
            @Parameter(description = "Month (1–12)")    @PathVariable int month) {

        EmpAttendMonthlySummary summary = consolidationService.getMonthlySummary(empNo, year, month);
        return ResponseEntity.ok(ApiResponse.success(consolidationService.toResponse(summary)));
    }

    // ══════════════════════════════════════════════════════════════════════
    //  FINALIZATION
    // ══════════════════════════════════════════════════════════════════════

    /**
     * Bulk-finalize all DRAFT monthly summaries for a month.
     *
     * <p>Employees with unresolved {@code requiresAction} daily records are <b>skipped</b>
     * and returned in the {@code data} payload so HR knows exactly who is blocking.
     * A 200 response with a non-empty {@code data} list means partial success.
     */
    @PostMapping("/finalize/{year}/{month}")
    @PreAuthorize("hasAuthority('MONTHLY_SUMMARY:UPDATE')")
    @Operation(summary = "Bulk finalize monthly attendance",
               description = "Lock all DRAFT monthly summaries for the given month. "
                           + "Employees with unresolved anomalies are skipped and listed in the response. "
                           + "A non-empty 'data' list indicates partial finalization.")
    public ResponseEntity<ApiResponse<List<String>>> finalizeAll(
            @Parameter(description = "Year")         @PathVariable int year,
            @Parameter(description = "Month (1–12)") @PathVariable int month,
            Authentication auth) {

        String requestedBy = auth != null ? auth.getName() : "SYSTEM";
        List<String> blocked = consolidationService.finalizeAllForMonth(year, month, requestedBy);

        String msg = blocked.isEmpty()
                ? "All monthly summaries finalized for " + year + "-" + month
                : blocked.size() + " employee(s) could not be finalized due to unresolved anomalies";
        return ResponseEntity.ok(ApiResponse.success(msg, blocked));
    }

    /**
     * Finalize a single employee's monthly summary by its DB id.
     * Blocks if there are unresolved anomalies.
     */
    @PostMapping("/finalize/{monthlySummaryId}")
    @PreAuthorize("hasAuthority('MONTHLY_SUMMARY:UPDATE')")
    @Operation(summary = "Finalize a single monthly summary",
               description = "Lock one employee's monthly attendance. Throws 400 if there are unresolved anomalies.")
    public ResponseEntity<ApiResponse<AttendanceMonthlySummaryResponse>> finalizeOne(
            @Parameter(description = "Monthly summary DB id") @PathVariable Long monthlySummaryId,
            Authentication auth) {

        String requestedBy = auth != null ? auth.getName() : "SYSTEM";
        EmpAttendMonthlySummary finalized = consolidationService.finalizeForEmployee(monthlySummaryId, requestedBy);
        return ResponseEntity.ok(ApiResponse.success(
                "Monthly summary finalized for emp=" + finalized.getEmployee().getEmpNo(),
                consolidationService.toResponse(finalized)));
    }

    // ══════════════════════════════════════════════════════════════════════
    //  UNFINALIZE
    // ══════════════════════════════════════════════════════════════════════

    /**
     * Revert a FINALIZED monthly summary back to DRAFT.
     * Allows HR to re-consolidate if a punch was corrected after finalization,
     * as long as no payroll run has been committed for that period.
     */
    @PostMapping("/unfinalize/{monthlySummaryId}")
    @PreAuthorize("hasAuthority('MONTHLY_SUMMARY:UPDATE')")
    @Operation(summary = "Revert a finalized monthly summary to DRAFT",
               description = "Reverts a FINALIZED monthly summary so it can be re-consolidated. "
                           + "Caller must verify no committed payroll run exists for this period.")
    public ResponseEntity<ApiResponse<AttendanceMonthlySummaryResponse>> unfinalizeOne(
            @Parameter(description = "Monthly summary DB id") @PathVariable Long monthlySummaryId,
            Authentication auth) {

        String requestedBy = auth != null ? auth.getName() : "SYSTEM";
        EmpAttendMonthlySummary reverted = consolidationService.unfinalizeForEmployee(monthlySummaryId, requestedBy);
        return ResponseEntity.ok(ApiResponse.success(
                "Monthly summary reverted to DRAFT for emp=" + reverted.getEmployee().getEmpNo(),
                consolidationService.toResponse(reverted)));
    }
}
