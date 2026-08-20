package com.jeevantech.payroll.service.attendance;

import com.jeevantech.payroll.dto.response.tams.AttendanceMonthlySummaryResponse;
import com.jeevantech.payroll.entity.employee.EmpJobDetail;
import com.jeevantech.payroll.entity.employee.EmpMaster;
import com.jeevantech.payroll.entity.master.MasterBranch;
import com.jeevantech.payroll.entity.salary.PayrollRun;
import com.jeevantech.payroll.entity.tams.EmpAttendDailySummary;
import com.jeevantech.payroll.entity.tams.EmpAttendMonthlySummary;
import com.jeevantech.payroll.exception.ResourceNotFoundException;
import com.jeevantech.payroll.exception.ValidationException;
import com.jeevantech.payroll.repository.employee.EmpMasterRepository;
import com.jeevantech.payroll.repository.salary.PayrollRunRepository;
import com.jeevantech.payroll.repository.tams.EmpAttendDailySummaryRepository;
import com.jeevantech.payroll.repository.tams.EmpAttendMonthlySummaryRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationContext;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * Manages the lifecycle of {@code EmpAttendMonthlySummary}:
 * <ol>
 *   <li><b>Consolidate</b> — aggregate daily records into a single monthly row (DRAFT).</li>
 *   <li><b>Finalize</b>    — lock the DRAFT row so the payroll engine can consume it.</li>
 *   <li><b>Unfinalize</b>  — revert to DRAFT if payroll has not yet started.</li>
 *   <li><b>Payroll read</b>— provide a single-query bulk getter used by {@code SalaryCalculationService}.</li>
 * </ol>
 *
 * <h3>N+1 prevention</h3>
 * All read methods that iterate multiple employees delegate to the repository's
 * {@code JOIN FETCH} queries, which load employee + branch in a single round-trip.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class MonthlyAttendanceConsolidationService {

    private final EmpAttendDailySummaryRepository  dailySummaryRepository;
    private final EmpAttendMonthlySummaryRepository monthlySummaryRepository;
    private final EmpMasterRepository              empMasterRepository;
    private final PayrollRunRepository             payrollRunRepository;
    private final ApplicationContext               applicationContext;

    // ══════════════════════════════════════════════════════════════════════
    //  CONSOLIDATION
    // ══════════════════════════════════════════════════════════════════════

    /**
     * Aggregate daily attendance for one employee into an {@code EmpAttendMonthlySummary}.
     * Idempotent — safe to call repeatedly; always overwrites the existing DRAFT row.
     *
     * @throws ValidationException if the record is already FINALIZED (must unfinalize first).
     */
    @Transactional
    public EmpAttendMonthlySummary consolidateForEmployee(String empNo, int year, int month) {
        EmpMaster employee = empMasterRepository.findByEmpNoWithJobDetail(empNo)
                .orElseThrow(() -> new ResourceNotFoundException("Employee", "empNo", empNo));

        EmpJobDetail job = employee.getJobDetail();
        if (job == null || job.getBranch() == null) {
            throw new ValidationException("Employee [" + empNo + "] has no job detail or branch assigned.");
        }
        MasterBranch branch = job.getBranch();

        // Guard: do not overwrite a FINALIZED record without explicit unfinalize.
        Optional<EmpAttendMonthlySummary> existing =
                monthlySummaryRepository.findByEmployee_EmpNoAndSummaryYearAndSummaryMonth(empNo, year, month);
        if (existing.isPresent() && "FINALIZED".equals(existing.get().getStatus())) {
            throw new ValidationException(
                    "Monthly attendance for [" + empNo + "] " + year + "-" + month +
                    " is already FINALIZED. Unfinalize before re-consolidating.");
        }

        List<EmpAttendDailySummary> rows = dailySummaryRepository.findByEmployeeAndMonth(empNo, year, month);

        // ── Aggregate ────────────────────────────────────────────────────
        int daysInMonth = YearMonth.of(year, month).lengthOfMonth();
        BigDecimal present    = BigDecimal.ZERO;
        BigDecimal absent     = BigDecimal.ZERO;
        BigDecimal leave      = BigDecimal.ZERO;
        BigDecimal onDuty     = BigDecimal.ZERO;
        BigDecimal lop        = BigDecimal.ZERO;
        BigDecimal totalHours = BigDecimal.ZERO;
        int holidays   = 0;
        int weekOffs   = 0;
        int halfDays   = 0;

        for (EmpAttendDailySummary s : rows) {
            String st = s.getStatus() != null ? s.getStatus() : "ABSENT";
            if (s.getTotalWorkHours() != null) totalHours = totalHours.add(s.getTotalWorkHours());

            switch (st) {
                case "PRESENT"           -> present = present.add(BigDecimal.ONE);
                case "ON_DUTY"           -> { present = present.add(BigDecimal.ONE); onDuty = onDuty.add(BigDecimal.ONE); }
                case "ABSENT"            -> { absent  = absent.add(BigDecimal.ONE);  lop = lop.add(BigDecimal.ONE); }
                case "ANOMALY"           -> { absent  = absent.add(BigDecimal.ONE);  lop = lop.add(BigDecimal.ONE); }
                case "LEAVE"             -> leave = leave.add(BigDecimal.ONE);
                case "HOLIDAY"           -> holidays++;
                case "WEEK_OFF"          -> weekOffs++;
                case "HALF_DAY"          -> { halfDays++; present = present.add(new BigDecimal("0.5")); absent = absent.add(new BigDecimal("0.5")); lop = lop.add(new BigDecimal("0.5")); }
                case "HALF_DAY_LEAVE"    -> { halfDays++; leave   = leave.add(new BigDecimal("0.5")); present = present.add(new BigDecimal("0.5")); }
                case "HALF_DAY_ON_DUTY"  -> { halfDays++; present = present.add(new BigDecimal("0.5")); onDuty  = onDuty.add(new BigDecimal("0.5")); }
                case "HALF_DAY_PERMISSION" -> { halfDays++; present = present.add(new BigDecimal("0.5")); absent = absent.add(new BigDecimal("0.5")); lop = lop.add(new BigDecimal("0.5")); }
                default -> log.debug("consolidateForEmployee: unknown status '{}' for emp={} on {}", st, empNo, s.getAttendDate());
            }
        }

        int totalWorkingDays = Math.max(daysInMonth - holidays - weekOffs, 0);

        // ── Upsert ───────────────────────────────────────────────────────
        EmpAttendMonthlySummary entity = existing.orElseGet(() -> EmpAttendMonthlySummary.builder()
                .employee(employee)
                .branch(branch)
                .summaryYear(year)
                .summaryMonth(month)
                .build());

        entity.setBranch(branch);
        entity.setTotalWorkingDays(totalWorkingDays);
        entity.setPresentDays(present.setScale(2, RoundingMode.HALF_UP));
        entity.setAbsentDays(absent.setScale(2, RoundingMode.HALF_UP));
        entity.setLeaveDays(leave.setScale(2, RoundingMode.HALF_UP));
        entity.setHolidayDays(holidays);
        entity.setWeekOffDays(weekOffs);
        entity.setOnDutyDays(onDuty.setScale(2, RoundingMode.HALF_UP));
        entity.setHalfDayCount(halfDays);
        entity.setTotalWorkHours(totalHours.setScale(2, RoundingMode.HALF_UP));
        entity.setLopDays(lop.setScale(2, RoundingMode.HALF_UP));
        if (entity.getStatus() == null) entity.setStatus("DRAFT");

        EmpAttendMonthlySummary saved = monthlySummaryRepository.save(entity);
        log.info("Consolidated monthly attendance for emp={} {}-{}: workingDays={}, lop={}, status={}",
                empNo, year, month, totalWorkingDays, lop, saved.getStatus());
        return saved;
    }

    /**
     * Consolidate ALL active employees for a month in batches of 200.
     * Skips already-FINALIZED records (they must be explicitly unfinalised first).
     *
     * @return number of employees successfully consolidated.
     */
    @Transactional
    public int consolidateAllActiveForMonth(int year, int month) {
        int success = 0;
        int failed  = 0;
        int skipped = 0;
        int page    = 0;

        MonthlyAttendanceConsolidationService proxy =
                applicationContext.getBean(MonthlyAttendanceConsolidationService.class);

        Page<EmpMaster> empPage;
        do {
            empPage = empMasterRepository.findByStatus("ACTIVE", PageRequest.of(page++, 200));
            for (EmpMaster e : empPage.getContent()) {
                try {
                    proxy.consolidateForEmployee(e.getEmpNo(), year, month);
                    success++;
                } catch (ValidationException ex) {
                    // FINALIZED guard — expected, skip silently.
                    skipped++;
                    log.debug("Skipped consolidation for emp={}: {}", e.getEmpNo(), ex.getMessage());
                } catch (Exception ex) {
                    failed++;
                    log.warn("Failed to consolidate emp={} for {}-{}: {}", e.getEmpNo(), year, month, ex.getMessage());
                }
            }
        } while (empPage.hasNext());

        log.info("Bulk consolidation {}-{}: success={}, skipped(finalized)={}, failed={}",
                year, month, success, skipped, failed);
        return success;
    }

    // ══════════════════════════════════════════════════════════════════════
    //  FINALIZATION
    // ══════════════════════════════════════════════════════════════════════

    /**
     * Finalize a single employee's monthly summary.
     * Blocks if there are unresolved {@code requiresAction} daily records.
     *
     * @param monthlySummaryId DB id of the monthly summary row.
     * @param requestedBy      username of the HR/admin performing the action.
     * @throws ValidationException if the record is already FINALIZED or has unresolved anomalies.
     */
    @Transactional
    public EmpAttendMonthlySummary finalizeForEmployee(Long monthlySummaryId, String requestedBy) {
        EmpAttendMonthlySummary m = findByIdOrThrow(monthlySummaryId);

        if ("FINALIZED".equals(m.getStatus())) {
            throw new ValidationException("Monthly summary [" + monthlySummaryId + "] is already FINALIZED.");
        }

        long unresolvedCount = monthlySummaryRepository.countUnresolvedActionsForEmployee(
                m.getEmployee().getEmpNo(), m.getSummaryYear(), m.getSummaryMonth());
        if (unresolvedCount > 0) {
            throw new ValidationException(
                    "Cannot finalize: employee [" + m.getEmployee().getEmpNo() + "] has " +
                    unresolvedCount + " unresolved attendance anomaly(s) for " +
                    m.getSummaryYear() + "-" + m.getSummaryMonth() + ". Resolve them first.");
        }

        m.setStatus("FINALIZED");
        m.setFinalizedBy(requestedBy);
        m.setFinalizedAt(LocalDateTime.now());
        EmpAttendMonthlySummary saved = monthlySummaryRepository.save(m);
        log.info("Finalized monthly summary id={} for emp={} by {}",
                monthlySummaryId, m.getEmployee().getEmpNo(), requestedBy);
        return saved;
    }

    /**
     * Bulk-finalize all DRAFT monthly summaries for a given month.
     * Employees with unresolved anomalies are skipped and listed in the return value.
     *
     * @return list of empNos that could NOT be finalized due to pending anomalies.
     */
    @Transactional
    public List<String> finalizeAllForMonth(int year, int month, String requestedBy) {
        // 1. Find empNos that are blocking (unresolved requires-action daily records).
        List<String> blocking = monthlySummaryRepository.findEmpNosWithUnresolvedActions(year, month);

        // 2. Finalize everything else in one pass.
        List<EmpAttendMonthlySummary> drafts = monthlySummaryRepository.findByYearAndMonth(year, month)
                .stream()
                .filter(m -> "DRAFT".equals(m.getStatus()))
                .filter(m -> !blocking.contains(m.getEmployee().getEmpNo()))
                .collect(Collectors.toList());

        LocalDateTime now = LocalDateTime.now();
        for (EmpAttendMonthlySummary m : drafts) {
            m.setStatus("FINALIZED");
            m.setFinalizedBy(requestedBy);
            m.setFinalizedAt(now);
        }
        monthlySummaryRepository.saveAll(drafts);

        log.info("Bulk finalize {}-{}: finalized={}, blocked={}, by={}",
                year, month, drafts.size(), blocking.size(), requestedBy);
        return blocking; // caller reports these to the UI
    }

    /**
     * Revert a FINALIZED summary back to DRAFT.
     * Blocked if a valid payroll run (anything other than REVERTED or FAILED) exists for this month.
     */
    @Transactional
    public EmpAttendMonthlySummary unfinalizeForEmployee(Long monthlySummaryId, String requestedBy) {
        EmpAttendMonthlySummary m = findByIdOrThrow(monthlySummaryId);
        if (!"FINALIZED".equals(m.getStatus())) {
            throw new ValidationException("Monthly summary [" + monthlySummaryId + "] is not FINALIZED; nothing to revert.");
        }
        
        // ── Strict Payroll-Lock Guard ──
        String payMonth = String.format("%04d-%02d", m.getSummaryYear(), m.getSummaryMonth());
        List<PayrollRun> runs = payrollRunRepository.findByPayMonth(payMonth);
        
        boolean hasValidRun = runs.stream()
                .anyMatch(r -> !"REVERTED".equals(r.getStatus()) && !"FAILED".equals(r.getStatus()));
                
        if (hasValidRun) {
            throw new ValidationException(
                    "Cannot unfinalize attendance for " + payMonth + ". A valid Payroll Run already exists. " +
                    "Revert the payroll run first before modifying attendance."
            );
        }

        m.setStatus("DRAFT");
        m.setFinalizedBy(null);
        m.setFinalizedAt(null);
        EmpAttendMonthlySummary saved = monthlySummaryRepository.save(m);
        log.info("Unfinalised monthly summary id={} for emp={} by {}",
                monthlySummaryId, m.getEmployee().getEmpNo(), requestedBy);
        return saved;
    }

    // ══════════════════════════════════════════════════════════════════════
    //  READ — for payroll engine (the canonical gate)
    // ══════════════════════════════════════════════════════════════════════

    /**
     * Load finalized monthly attendance summaries for a batch of employees in one DB round-trip.
     *
     * <p>This is the <b>only</b> method the salary calculation engine should call.
     * It uses a {@code JOIN FETCH} query to avoid N+1 on employee/branch.
     *
     * @param empNos   employee numbers to look up.
     * @param year     pay year.
     * @param month    pay month.
     * @return map keyed by empNo for O(1) lookup inside the salary loop.
     * @throws ValidationException listing all employees whose attendance is not yet FINALIZED.
     */
    @Transactional(readOnly = true)
    public Map<String, EmpAttendMonthlySummary> getMonthlyAttendanceSummaryForPayroll(
            List<String> empNos, int year, int month) {

        List<EmpAttendMonthlySummary> finalized =
                monthlySummaryRepository.findFinalizedByEmployeeEmpNoInAndYearAndMonth(empNos, year, month);

        Map<String, EmpAttendMonthlySummary> byEmpNo = finalized.stream()
                .collect(Collectors.toMap(m -> m.getEmployee().getEmpNo(), m -> m));

        // Gate check — collect all missing or not-finalized employees.
        List<String> notReady = empNos.stream()
                .filter(e -> !byEmpNo.containsKey(e))
                .collect(Collectors.toList());

        if (!notReady.isEmpty()) {
            throw new ValidationException(
                    "Attendance not finalized for " + notReady.size() + " employee(s): " + notReady +
                    ". Run consolidation and finalize before processing payroll.");
        }
        return byEmpNo;
    }

    // ══════════════════════════════════════════════════════════════════════
    //  READ — human-facing queries
    // ══════════════════════════════════════════════════════════════════════

    @Transactional(readOnly = true)
    public EmpAttendMonthlySummary getMonthlySummary(String empNo, int year, int month) {
        return monthlySummaryRepository
                .findByEmployee_EmpNoAndSummaryYearAndSummaryMonth(empNo, year, month)
                .orElseThrow(() -> new ResourceNotFoundException("MonthlyAttendance",
                        "empNo-year-month", empNo + "-" + year + "-" + month));
    }

    /**
     * Returns all monthly summaries for a month (all statuses).
     * Uses JOIN FETCH to avoid N+1.
     */
    @Transactional(readOnly = true)
    public List<EmpAttendMonthlySummary> getAllForMonth(int year, int month) {
        return monthlySummaryRepository.findByYearAndMonth(year, month);
    }

    // ══════════════════════════════════════════════════════════════════════
    //  MAPPING
    // ══════════════════════════════════════════════════════════════════════

    public AttendanceMonthlySummaryResponse toResponse(EmpAttendMonthlySummary m) {
        return toResponse(m, null);
    }

    public AttendanceMonthlySummaryResponse toResponse(EmpAttendMonthlySummary m, Integer unresolvedCount) {
        return AttendanceMonthlySummaryResponse.builder()
                .monthlySummaryId(m.getMonthlySummaryId())
                .empNo(m.getEmployee().getEmpNo())
                .empName(m.getEmployee().getEmpName())
                .branchId(m.getBranch().getBranchId())
                .branchName(m.getBranch().getBranchName())
                .summaryYear(m.getSummaryYear())
                .summaryMonth(m.getSummaryMonth())
                .totalWorkingDays(m.getTotalWorkingDays())
                .presentDays(m.getPresentDays())
                .absentDays(m.getAbsentDays())
                .leaveDays(m.getLeaveDays())
                .holidayDays(m.getHolidayDays())
                .weekOffDays(m.getWeekOffDays())
                .onDutyDays(m.getOnDutyDays())
                .halfDayCount(m.getHalfDayCount())
                .totalWorkHours(m.getTotalWorkHours())
                .lopDays(m.getLopDays())
                .status(m.getStatus())
                .finalizedBy(m.getFinalizedBy())
                .finalizedAt(m.getFinalizedAt())
                .unresolvedActionCount(unresolvedCount)
                .createdDateTime(m.getCreatedDateTime())
                .updatedDateTime(m.getUpdatedDateTime())
                .build();
    }

    // ══════════════════════════════════════════════════════════════════════
    //  HELPERS
    // ══════════════════════════════════════════════════════════════════════

    private EmpAttendMonthlySummary findByIdOrThrow(Long id) {
        return monthlySummaryRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("MonthlyAttendanceSummary", "id", id));
    }

    private String currentUser() {
        try {
            return SecurityContextHolder.getContext().getAuthentication().getName();
        } catch (Exception e) {
            return "SYSTEM";
        }
    }
}
