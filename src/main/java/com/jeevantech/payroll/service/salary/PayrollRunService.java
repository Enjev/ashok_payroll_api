package com.jeevantech.payroll.service.salary;

import com.jeevantech.payroll.dto.request.salary.PayrollRunRequest;
import com.jeevantech.payroll.dto.response.salary.PayrollRunEntryResponse;
import com.jeevantech.payroll.dto.response.salary.PayrollRunResponse;
import com.jeevantech.payroll.entity.auth.AuthUser;
import com.jeevantech.payroll.entity.employee.EmpMaster;
import com.jeevantech.payroll.entity.salary.EmpPayslip;
import com.jeevantech.payroll.entity.salary.EmpPayslipLine;
import com.jeevantech.payroll.entity.salary.PayrollRun;
import com.jeevantech.payroll.entity.salary.PayrollRunEntry;
import com.jeevantech.payroll.entity.salary.PayrollRunAction;
import com.jeevantech.payroll.entity.salary.PayrollRunAudit;
import com.jeevantech.payroll.entity.salary.PayrollRunEntryLine;
import com.jeevantech.payroll.exception.DuplicateResourceException;
import com.jeevantech.payroll.exception.PayrollRunStateException;
import com.jeevantech.payroll.exception.ResourceNotFoundException;
import com.jeevantech.payroll.repository.auth.AuthUserRepository;
import com.jeevantech.payroll.repository.employee.EmpMasterRepository;
import com.jeevantech.payroll.exception.ValidationException;
import com.jeevantech.payroll.repository.salary.EmpPayslipRepository;
import com.jeevantech.payroll.repository.salary.PayrollRunAuditRepository;
import com.jeevantech.payroll.repository.salary.PayrollRunEntryRepository;
import com.jeevantech.payroll.repository.salary.PayrollRunRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * <h1>Payroll run lifecycle — create, compute, approve, publish, recall</h1>
 *
 * <p>All arithmetic lives in {@code service.salary.engine}; this class owns the <em>lifecycle</em>.
 * Read {@code service/salary/engine/package-info.java} for the formula.</p>
 *
 * <h2>The attempt model — nothing is ever deleted</h2>
 * <p>A month may be run many times. Each run is an <b>attempt</b>, and exactly one attempt per
 * {@code (payMonth, runType)} may be ACTIVE at a time (payroll is run in batches), but an employee
 * may be in only one live run — checked in {@code createRun}, with {@code uq_payslip_emp_month_active}
 * as the database backstop. Recalling a published run <b>deactivates</b> its payslips instead of deleting
 * them, so the figures people were actually paid stay inspectable and an attempt-to-attempt
 * comparison remains possible.</p>
 *
 * <h2>The bug this replaced</h2>
 * <p>{@code createRun} used to look up the existing run with
 * {@code findByPayMonthAndRunType} returning {@link Optional} on a key that is not unique. After one
 * revert plus one rerun there were two rows for the month, so the next attempt threw
 * {@code IncorrectResultSizeDataAccessException} and surfaced as HTTP 500 — permanently. <b>A month
 * could be rerun exactly once</b>, after which payroll for it was unrecoverable through the API.</p>
 *
 * <h2>The attendance finalization gate</h2>
 * <p>A production run refuses to compute unless every employee's monthly attendance is
 * {@code FINALIZED}. Previously that gate was thrown correctly by the consolidation service and then
 * caught and swallowed, silently switching the whole run onto DRAFT records. See
 * {@link SalaryCalculationService#buildContext(List, String, YearMonth, boolean)}.</p>
 *
 * <h2>Deliberately not wired</h2>
 * <p>TDS, loan repayments, POI and IT declarations are not automated. Per the business they are
 * entered manually into the deduction bucket for now; {@code TODO(B10)} marks each site.
 * <b>Overtime is out of payroll scope entirely</b> — it is a separate manual cash flow, so the
 * engine neither computes nor pays it.</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PayrollRunService {

    private final PayrollRunRepository payrollRunRepository;
    private final PayrollRunEntryRepository payrollRunEntryRepository;
    private final EmpMasterRepository empMasterRepository;
    private final AuthUserRepository authUserRepository;
    private final SalaryCalculationService salaryCalculationService;
    private final EmpPayslipRepository payslipRepository;
    private final com.jeevantech.payroll.repository.tams.EmpElEncashmentRepository elEncashmentRepository;
    private final PayrollRunAuditRepository auditRepository;
    private final SalaryLoanService loanService;
    private final com.jeevantech.payroll.service.process.PayrollPrerequisiteGuard prerequisiteGuard;
    private final org.springframework.transaction.support.TransactionTemplate transactionTemplate;

    /**
     * How long after publishing a run may still be recalled without a privileged override.
     * Configurable — it used to be a hard-coded 24 hours with no way past it, so once expired the
     * only remedy was manual SQL against live payroll data.
     */
    @org.springframework.beans.factory.annotation.Value("${payroll.run.revert-window-hours:24}")
    private int revertWindowHours = 24;

    // ─────────────────────────────────────────────────────────────────────────
    // Prevent duplicate active runs
    // ─────────────────────────────────────────────────────────────────────────
    @Transactional
    public PayrollRunResponse createRun(PayrollRunRequest request, String currentUserEmpNo) {
        // A month is processed in batches: several runs may be active at once, but an employee may
        // be in only one of them. Reject the request if any selected employee is already in a live run.
        List<Object[]> clashes = payrollRunRepository.findLiveRunMembership(
                request.getPayMonth(), request.getEmpIds());
        if (!clashes.isEmpty()) {
            String sample = clashes.stream().limit(5)
                    .map(c -> c[0] + " (run #" + c[1] + ", " + c[2] + ")")
                    .collect(java.util.stream.Collectors.joining(", "));
            throw new DuplicateResourceException(
                    clashes.size() + " selected employee(s) are already in an active payroll run for "
                    + request.getPayMonth() + ": " + sample + (clashes.size() > 5 ? ", ..." : "")
                    + ". Deselect them, or discard/recall that run first.");
        }

        // A rerun is a NEW attempt. Nothing from previous attempts is deleted.
        Integer maxAttempt = payrollRunRepository.findMaxAttemptNo(request.getPayMonth(), request.getRunType());
        int attemptNo = (maxAttempt == null ? 0 : maxAttempt) + 1;

        AuthUser user = authUserRepository.findByUsername(currentUserEmpNo)
                .orElseThrow(() -> new ResourceNotFoundException("AuthUser", "username", currentUserEmpNo));
        EmpMaster triggeredBy = user.getEmployee();

        PayrollRun run = PayrollRun.builder()
                .payMonth(request.getPayMonth())
                .runType(request.getRunType())
                .status("DRAFT")
                .remarks(request.getRemarks())
                .triggeredBy(triggeredBy)
                .triggeredBySupport(user.supportSignature())
                .triggeredAt(LocalDateTime.now())
                .attemptNo(attemptNo)
                .isActive(true)
                .build();

        PayrollRun saved = payrollRunRepository.save(run);
        audit(saved, PayrollRunAction.CREATE, null, "DRAFT", triggeredBy, null, null);
        return mapToRunResponse(saved);
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Async compute with FAILED terminal state + norms validation
    // ─────────────────────────────────────────────────────────────────────────
    @Async("payrollRunExecutor")
    @Transactional
    public void computeRunAsync(Long runId, List<String> empIds, String payMonth) {
        final long startedAt = System.currentTimeMillis();
        log.info("Starting async compute for PayrollRun ID: {} ({} employee(s))", runId,
                 empIds == null ? 0 : empIds.size());

        PayrollRun run;
        try {
            run = payrollRunRepository.findById(runId)
                    .orElseThrow(() -> new ResourceNotFoundException("PayrollRun", "id", runId));
        } catch (Exception e) {
            log.error("PayrollRun #{} not found during async compute — cannot mark FAILED: {}", runId, e.getMessage());
            return;
        }

        try {
            YearMonth yearMonth = YearMonth.parse(payMonth);

            // ── Pre-fetch everything. productionMode = true, so the attendance finalization gate
            //    is ENFORCED: if any employee is not FINALIZED this throws ValidationException and
            //    the run fails loudly rather than silently computing on DRAFT attendance.
            SalaryCalculationService.SalaryCalculationContext ctx =
                    salaryCalculationService.buildContext(empIds, payMonth, yearMonth, true);

            // ── Fail fast on missing statutory norms. A silent zero-entry run is
            //    indistinguishable from a successful empty run and is always a misconfiguration.
            if (ctx.pfNorms == null || ctx.esiNorms == null) {
                String missing = (ctx.pfNorms == null ? "PF " : "") + (ctx.esiNorms == null ? "ESI" : "");
                failRun(run, "Required benefit norms not found for [" + missing.trim()
                        + "] effective on or before " + yearMonth.atDay(1)
                        + ". Configure active norms in Payroll Settings > Benefits Norms "
                        + "(with a correct 'effective from' date) before running payroll.");
                return;
            }

            List<PayrollRunEntry> entriesToSave = new ArrayList<>();
            List<String> failedEmpNos = new ArrayList<>();

            for (String empNo : empIds) {
                // Bulk-loaded in buildContext — this used to be a findById per employee.
                EmpMaster emp = ctx.employeeByEmpNo.get(empNo);
                if (emp == null) {
                    ctx.skippedWithReason.put(empNo, "Employee not found");
                    continue;
                }
                // Server-side ACTIVE guard: never pay a terminated employee because a cached
                // frontend list still contained them.
                if (!"ACTIVE".equals(emp.getStatus())) {
                    ctx.skippedWithReason.put(empNo, "Status is '" + emp.getStatus() + "', not ACTIVE");
                    continue;
                }
                try {
                    PayrollRunEntry entry = salaryCalculationService
                            .computeForEmployee(emp, payMonth, yearMonth, run, ctx);
                    if (entry != null) entriesToSave.add(entry);
                    // A null return is a skip with a recorded reason, never a silent drop.
                } catch (Exception e) {
                    log.error("PayrollRun #{}: failed to compute salary for employee {}", runId, empNo, e);
                    failedEmpNos.add(empNo + " (" + e.getMessage() + ")");
                }
            }

            // Nothing computed is not a successful run — it is a misconfiguration, and leaving it
            // COMPUTED would let someone approve and publish an empty month.
            if (entriesToSave.isEmpty()) {
                StringBuilder why = new StringBuilder(
                        "No employee could be paid in this run. Skipped " + ctx.skippedWithReason.size()
                        + ", failed " + failedEmpNos.size() + ".");
                ctx.skippedWithReason.forEach((k, v) -> why.append("\n  ").append(k).append(" — ").append(v));
                failRun(run, why.toString());
                return;
            }

            payrollRunEntryRepository.saveAll(entriesToSave);
            run.setStatus("COMPUTED");

            // ── Run totals, so Finance can reconcile without re-summing the entries ──
            BigDecimal sumGross = sum(entriesToSave, PayrollRunEntry::getGrossEarnings);
            BigDecimal sumDed   = sum(entriesToSave, PayrollRunEntry::getTotalDeductions);
            BigDecimal sumNet   = sum(entriesToSave, PayrollRunEntry::getNetPay);

            StringBuilder summary = new StringBuilder();
            summary.append("Computed: ").append(entriesToSave.size())
                   .append(" | Skipped: ").append(ctx.skippedWithReason.size())
                   .append(" | Failed: ").append(failedEmpNos.size());
            if (!ctx.skippedWithReason.isEmpty()) {
                summary.append("\nSkipped employees:");
                ctx.skippedWithReason.forEach((k, v) -> summary.append("\n  ").append(k).append(" — ").append(v));
            }
            if (!failedEmpNos.isEmpty()) {
                summary.append("\nFailed employees: ").append(String.join(", ", failedEmpNos));
            }
            run.setRemarks((run.getRemarks() != null ? run.getRemarks() + "\n" : "") + summary);
            payrollRunRepository.save(run);

            PayrollRunAudit a = baseAudit(run, PayrollRunAction.COMPUTE, "DRAFT", "COMPUTED",
                                          run.getTriggeredBy(), null);
            a.setEmployeeCount(entriesToSave.size());
            a.setSkippedCount(ctx.skippedWithReason.size());
            a.setFailedCount(failedEmpNos.size());
            a.setSumGross(sumGross);
            a.setSumDeductions(sumDed);
            a.setSumNet(sumNet);
            a.setScope(empIds == null ? "ALL" : String.valueOf(empIds.size()) + " employee(s)");
            a.setPfNormsEffectiveFrom(ctx.pfNorms.effectiveFrom());
            a.setEsiNormsEffectiveFrom(ctx.esiNorms.effectiveFrom());
            // Should always be false for a production run — recorded in data so a violation is
            // visible rather than only appearing in a log line nobody reads.
            a.setUsedDraftAttendance(ctx.isPreviewMode);
            a.setDurationMs(System.currentTimeMillis() - startedAt);
            auditRepository.save(a);

            log.info("Finished async compute for PayrollRun ID: {} — {}", runId, summary);

        } catch (ValidationException ve) {
            // The attendance finalization gate, or another business-rule violation. This is the
            // expected failure when HR has not finalized the month — the message names the
            // employees, so it is actionable rather than mysterious.
            log.warn("PayrollRun #{} blocked: {}", runId, ve.getMessage());
            failRun(run, ve.getMessage());
        } catch (Exception e) {
            log.error("PayrollRun #{} failed during async compute: {}", runId, e.getMessage(), e);
            failRun(run, "An unexpected error occurred during calculation. Please contact support.");
        }
    }

    /**
     * Mark a run FAILED with an actionable reason, and audit it.
     *
     * <p>A run must never be left in DRAFT after a failure: the frontend polls for a terminal state,
     * and a run stuck in DRAFT both spins the UI forever and blocks creating a replacement attempt.</p>
     */
    private void failRun(PayrollRun run, String reason) {
        try {
            String previous = run.getStatus();
            run.setStatus("FAILED");
            run.setIsActive(false);   // free the month so a corrected attempt can be created
            run.setRemarks((run.getRemarks() != null ? run.getRemarks() + "\n" : "") + "ERROR: " + reason);
            payrollRunRepository.save(run);

            PayrollRunAudit a = baseAudit(run, PayrollRunAction.FAIL, previous, "FAILED",
                                          run.getTriggeredBy(), reason);
            auditRepository.save(a);
        } catch (Exception saveEx) {
            log.error("Could not persist FAILED status for PayrollRun #{}: {}", run.getId(), saveEx.getMessage());
        }
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Approve run and enforce 2-person integrity check
    // ─────────────────────────────────────────────────────────────────────────
    @Transactional
    public PayrollRunResponse approveRun(Long runId, String approverEmpNo) {
        PayrollRun run = payrollRunRepository.findById(runId)
                .orElseThrow(() -> new ResourceNotFoundException("PayrollRun", "id", runId));

        if (!"COMPUTED".equals(run.getStatus())) {
            throw new PayrollRunStateException(runId, run.getStatus(), "COMPUTED");
        }

        AuthUser user = authUserRepository.findByUsername(approverEmpNo)
                .orElseThrow(() -> new ResourceNotFoundException("AuthUser", "username", approverEmpNo));
        EmpMaster approver = user.getEmployee();

        // 2-person integrity check: the run creator cannot also approve it. The login name covers a
        // creator with no employee number; the employee number covers a login renamed since.
        boolean sameEmployee = run.getTriggeredBy() != null && approver != null
                && run.getTriggeredBy().getEmpNo().equals(approver.getEmpNo());
        if (sameEmployee || user.getUsername() != null && user.getUsername().equals(run.getCreatedBy())) {
            throw new PayrollRunStateException(
                    "The person who created PayrollRun #" + runId
                    + " cannot also approve it (2-person integrity check).");
        }

        run.setStatus("APPROVED");
        run.setApprovedBy(approver);
        run.setApprovedBySupport(user.supportSignature());
        run.setApprovedAt(LocalDateTime.now());

        PayrollRun saved = payrollRunRepository.save(run);
        auditRepository.save(baseAudit(saved, PayrollRunAction.APPROVE, "COMPUTED", "APPROVED", approver, null));
        return mapToRunResponse(saved);
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Unapprove — withdraw approval back to COMPUTED. Reason mandatory.
    // ─────────────────────────────────────────────────────────────────────────

    /**
     * Return an APPROVED run to COMPUTED so it can be corrected or discarded.
     *
     * <p>Previously there was no path out of APPROVED except publishing: an approved-in-error run
     * could be neither fixed nor replaced, because it also blocked creating a new run for the month.</p>
     */
    @Transactional
    public PayrollRunResponse unapproveRun(Long runId, String actorUsername, String reason) {
        PayrollRun run = payrollRunRepository.findById(runId)
                .orElseThrow(() -> new ResourceNotFoundException("PayrollRun", "id", runId));
        if (!"APPROVED".equals(run.getStatus())) {
            throw new PayrollRunStateException(runId, run.getStatus(), "APPROVED");
        }
        requireReason(reason, "unapprove");
        EmpMaster actor = resolveActor(actorUsername);

        run.setStatus("COMPUTED");
        run.setApprovedBy(null);
        run.setApprovedBySupport(null);
        run.setApprovedAt(null);
        PayrollRun saved = payrollRunRepository.save(run);

        auditRepository.save(baseAudit(saved, PayrollRunAction.UNAPPROVE, "APPROVED", "COMPUTED", actor, reason));
        log.info("PayrollRun #{} unapproved by {} — {}", runId, actorUsername, reason);
        return mapToRunResponse(saved);
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Discard — abandon a DRAFT or COMPUTED run. Reason mandatory.
    // ─────────────────────────────────────────────────────────────────────────

    /**
     * Abandon a run that has not been published, freeing the month for a new attempt.
     *
     * <p>Entries are <b>deactivated, not deleted</b>, so what the abandoned attempt would have paid
     * stays inspectable. Previously there was no way to discard a bad COMPUTED run at all — it was
     * stuck, and it blocked its own replacement.</p>
     */
    @Transactional
    public PayrollRunResponse discardRun(Long runId, String actorUsername, String reason) {
        PayrollRun run = payrollRunRepository.findById(runId)
                .orElseThrow(() -> new ResourceNotFoundException("PayrollRun", "id", runId));
        if (!"DRAFT".equals(run.getStatus()) && !"COMPUTED".equals(run.getStatus())) {
            throw new PayrollRunStateException(
                    "PayrollRun #" + runId + " is " + run.getStatus()
                    + ". Only DRAFT or COMPUTED runs can be discarded; a PUBLISHED run must be recalled.");
        }
        requireReason(reason, "discard");
        EmpMaster actor = resolveActor(actorUsername);
        String previous = run.getStatus();

        List<PayrollRunEntry> entries = payrollRunEntryRepository.findByPayrollRun_Id(runId);
        entries.forEach(e -> e.setIsActive(false));
        payrollRunEntryRepository.saveAll(entries);

        run.setStatus("DISCARDED");
        run.setIsActive(false);
        PayrollRun saved = payrollRunRepository.save(run);

        PayrollRunAudit a = baseAudit(saved, PayrollRunAction.DISCARD, previous, "DISCARDED", actor, reason);
        a.setEmployeeCount(entries.size());
        auditRepository.save(a);

        log.info("PayrollRun #{} discarded by {} ({} entries deactivated) — {}",
                 runId, actorUsername, entries.size(), reason);
        return mapToRunResponse(saved);
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Publish run (with duplicate-payslip guard)
    // ─────────────────────────────────────────────────────────────────────────
    /**
     * Step 1 of publishing, synchronous and quick: claim the run by moving APPROVED → PUBLISHING.
     * Committed before the controller starts {@link #publishRunAsync}, so a second click or a second
     * user is rejected here by the state check instead of publishing the same run twice.
     */
    @Transactional
    public PayrollRunResponse startPublish(Long runId) {
        PayrollRun run = payrollRunRepository.findById(runId)
                .orElseThrow(() -> new ResourceNotFoundException("PayrollRun", "id", runId));

        if (!"APPROVED".equals(run.getStatus())) {
            throw new PayrollRunStateException(runId, run.getStatus(), "APPROVED");
        }
        run.setStatus("PUBLISHING");
        return mapToRunResponse(payrollRunRepository.save(run));
    }

    /**
     * Step 2: generate the payslips in the background. Ends in PUBLISHED, or back in APPROVED with
     * the reason appended to the remarks so the run can be published again — it is never left in
     * PUBLISHING, which the UI would poll forever.
     */
    @Async("payrollRunExecutor")
    public void publishRunAsync(Long runId, String publisherEmpNo) {
        try {
            transactionTemplate.executeWithoutResult(tx -> executePublish(runId, publisherEmpNo));
        } catch (Exception e) {
            log.error("PayrollRun #{} publish failed: {}", runId, e.getMessage(), e);
            try {
                transactionTemplate.executeWithoutResult(tx -> payrollRunRepository.findById(runId).ifPresent(run -> {
                    run.setStatus("APPROVED");
                    run.setRemarks((run.getRemarks() != null ? run.getRemarks() + "\n" : "")
                            + "PUBLISH FAILED: " + e.getMessage());
                    payrollRunRepository.save(run);
                }));
            } catch (Exception resetEx) {
                log.error("Could not return PayrollRun #{} to APPROVED after a failed publish: {}",
                        runId, resetEx.getMessage());
            }
        }
    }

    private PayrollRunResponse executePublish(Long runId, String publisherEmpNo) {
        PayrollRun run = payrollRunRepository.findById(runId)
                .orElseThrow(() -> new ResourceNotFoundException("PayrollRun", "id", runId));

        if (!"PUBLISHING".equals(run.getStatus())) {
            throw new PayrollRunStateException(runId, run.getStatus(), "PUBLISHING");
        }

        AuthUser user = authUserRepository.findByUsername(publisherEmpNo)
                .orElseThrow(() -> new ResourceNotFoundException("AuthUser", "username", publisherEmpNo));
        EmpMaster publisher = user.getEmployee();

        List<PayrollRunEntry> entries = payrollRunEntryRepository.findByPayrollRun_Id(runId);

        // ONE query for the whole run. This used to be an existence check per employee inside the
        // loop below — 5,000 extra round trips on a 5,000-employee publish. Only ACTIVE payslips
        // count: a recalled run's payslips are retained but deactivated and must not block
        // republishing the month.
        Set<String> alreadyPaid = new HashSet<>(payslipRepository.findActiveEmpNosByPayMonth(run.getPayMonth()));

        List<EmpPayslip> payslipsToSave = new ArrayList<>();
        LocalDateTime now = LocalDateTime.now();

        // F17: run-level accumulators for Finance reconciliation
        java.math.BigDecimal sumGross       = java.math.BigDecimal.ZERO;
        java.math.BigDecimal sumDeductions  = java.math.BigDecimal.ZERO;
        java.math.BigDecimal sumNet         = java.math.BigDecimal.ZERO;
        int needsReviewCount = 0;

        for (PayrollRunEntry entry : entries) {
            // The partial unique index uq_payslip_emp_month_active is the second line of defence.
            if (alreadyPaid.contains(entry.getEmployee().getEmpNo())) {
                log.warn("Skipping duplicate payslip for employee {} in month {} — an ACTIVE payslip already exists.",
                        entry.getEmployee().getEmpNo(), run.getPayMonth());
                continue;
            }

            // F13: Net pay floor — negative net pay must not auto-publish.
            // Flag it NEEDS_REVIEW so HR can sign off before any disbursement.
            boolean isNegativeNet = entry.getNetPay() != null
                    && entry.getNetPay().compareTo(java.math.BigDecimal.ZERO) < 0;
            String payslipStatus = isNegativeNet ? "NEEDS_REVIEW" : "PUBLISHED";
            if (isNegativeNet) {
                log.warn("PayrollRun #{}: employee {} has negative net pay {} — flagging as NEEDS_REVIEW",
                        runId, entry.getEmployee().getEmpNo(), entry.getNetPay());
                needsReviewCount++;
            }

            EmpPayslip payslip = EmpPayslip.builder()
                    .employee(entry.getEmployee())
                    .payrollRun(run)          // link to the originating run
                    .payMonth(run.getPayMonth())
                    .workingDays(entry.getWorkingDays())
                    .lopDays(entry.getLopDays())
                    .paidDays(entry.getPaidDays())
                    .grossEarnings(entry.getGrossEarnings())
                    .totalDeductions(entry.getTotalDeductions())
                    .netPay(entry.getNetPay())
                    .tdsDeducted(entry.getTdsDeducted())
                    .pfEmployee(entry.getPfEmployee())
                    .pfEmployer(entry.getPfEmployer())
                    .esiEmployee(entry.getEsiEmployee())
                    .esiEmployer(entry.getEsiEmployer())
                    // ── input provenance: a payslip is an immutable snapshot and must be able to
                    //    explain itself without joining back to a run that may since have been
                    //    superseded by a later attempt.
                    .workedDays(entry.getWorkedDays())
                    .weekOffDays(entry.getWeekOffDays())
                    .holidayDays(entry.getHolidayDays())
                    .holidayWorkedDays(entry.getHolidayWorkedDays())
                    .paidLeaveDays(entry.getPaidLeaveDays())
                    .absentDays(entry.getAbsentDays())
                    .denominatorDays(entry.getDenominatorDays())
                    .paidWeight(entry.getPaidWeight())
                    .prorationFactor(entry.getProrationFactor())
                    .pfBase(entry.getPfBase())
                    .esiBase(entry.getEsiBase())
                    .pfEps(entry.getPfEps())
                    .pfEpf(entry.getPfEpf())
                    .pfEdli(entry.getPfEdli())
                    .pfAdmin(entry.getPfAdmin())
                    .salaryType(entry.getSalaryType())
                    .calculationType(entry.getCalculationType())
                    .computationNotes(entry.getComputationNotes())
                    .elEncashedDays(entry.getElEncashedDays())
                    .elBalanceDays(entry.getElBalanceDays())
                    .elEligible(entry.getElEligible())
                    .isActive(true)
                    .status(payslipStatus)
                    .generatedAt(run.getTriggeredAt())
                    .publishedBy(publisher)
                    .publishedAt(now)
                    .build();

            for (PayrollRunEntryLine line : entry.getLines()) {
                payslip.getLines().add(EmpPayslipLine.builder()
                        .payslip(payslip)
                        .variableName(line.getVariableName())
                        .lineType(line.getLineType())
                        .amount(line.getAmount())
                        .build());
            }
            payslipsToSave.add(payslip);

            // Accumulate run-level totals (include NEEDS_REVIEW entries so Finance
            // sees the full picture — they just know some need sign-off)
            if (entry.getGrossEarnings() != null)  sumGross      = sumGross.add(entry.getGrossEarnings());
            if (entry.getTotalDeductions() != null) sumDeductions = sumDeductions.add(entry.getTotalDeductions());
            if (entry.getNetPay() != null)          sumNet        = sumNet.add(entry.getNetPay());
        }

        payslipRepository.saveAll(payslipsToSave);

        // Loan instalments for this month came out of these payslips, so mark them paid and link
        // them to this run (so a recall can restore exactly these).
        int loanInstalments = loanService.markInstalmentsPaid(
                payslipsToSave.stream().map(p -> p.getEmployee().getEmpNo()).collect(java.util.stream.Collectors.toList()),
                run.getPayMonth(), runId, java.time.LocalDate.now());
        if (loanInstalments > 0) {
            log.info("PayrollRun #{}: {} loan instalment(s) marked paid.", runId, loanInstalments);
        }

        // EL grants for this month were paid on these payslips: mark them PAID and link them to the
        // entry, so a recall can put back exactly these.
        Map<String, Long> entryIdByEmp = entries.stream()
                .collect(Collectors.toMap(e -> e.getEmployee().getEmpNo(), PayrollRunEntry::getId, (a, b) -> a));
        List<com.jeevantech.payroll.entity.tams.EmpElEncashment> paidGrants = elEncashmentRepository
                .findByMonthStatusAndEmployees(run.getPayMonth(),
                        com.jeevantech.payroll.entity.tams.EmpElEncashment.PENDING,
                        payslipsToSave.stream().map(p -> p.getEmployee().getEmpNo()).collect(Collectors.toList()));
        for (com.jeevantech.payroll.entity.tams.EmpElEncashment g : paidGrants) {
            g.setStatus(com.jeevantech.payroll.entity.tams.EmpElEncashment.PAID);
            g.setPayrollRunEntryId(entryIdByEmp.get(g.getEmployee().getEmpNo()));
        }
        elEncashmentRepository.saveAll(paidGrants);
        if (!paidGrants.isEmpty()) {
            log.info("PayrollRun #{}: {} EL grant(s) marked paid.", runId, paidGrants.size());
        }

        // F17: Persist run-level totals in remarks for Finance reconciliation
        String runSummary = String.format(
                "Published: %d payslips | NeedsReview: %d | Gross: %s | Deductions: %s | Net: %s",
                payslipsToSave.size(), needsReviewCount,
                sumGross.setScale(2, java.math.RoundingMode.HALF_UP),
                sumDeductions.setScale(2, java.math.RoundingMode.HALF_UP),
                sumNet.setScale(2, java.math.RoundingMode.HALF_UP));
        log.info("PayrollRun #{} publish complete — {}", runId, runSummary);

        run.setStatus("PUBLISHED");
        run.setPublishedBy(publisher);
        run.setPublishedBySupport(user.supportSignature());
        run.setPublishedAt(now);
        run.setRemarks((run.getRemarks() != null ? run.getRemarks() + "\n" : "") + runSummary);
        PayrollRun saved = payrollRunRepository.save(run);

        PayrollRunAudit a = baseAudit(saved, PayrollRunAction.PUBLISH, "APPROVED", "PUBLISHED", publisher, null);
        a.setEmployeeCount(payslipsToSave.size());
        a.setSumGross(sumGross);
        a.setSumDeductions(sumDeductions);
        a.setSumNet(sumNet);
        auditRepository.save(a);

        return mapToRunResponse(saved);
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Revert run (scoped to the specific run's entries only)
    // ─────────────────────────────────────────────────────────────────────────
    @Transactional
    public PayrollRunResponse revertRun(Long runId, String reverterEmpNo) {
        return revertRun(runId, reverterEmpNo, null, false);
    }

    /**
     * Recall a published run: <b>deactivate</b> its payslips and free the month for a new attempt.
     *
     * <p><b>Nothing is deleted.</b> The previous implementation called
     * {@code payslipRepository.deleteAll(...)}, which destroyed the record of what employees were
     * actually paid. Payslips are now marked {@code is_active = false} and retained, so the figures
     * stay inspectable and an attempt-to-attempt comparison remains possible. The partial unique
     * index {@code uq_payslip_emp_month_active} is what makes keeping them alongside a new
     * attempt's payslips possible at all — the old {@code UNIQUE(emp_no, pay_month)} constraint
     * would have blocked the replacement.</p>
     *
     * @param reason   mandatory — an irreversible action without a recorded justification is not
     *                 auditable
     * @param override bypass the revert window. Intended for a privileged role, and fully audited.
     *                 Previously the window was a hard 24 hours with no override at all, so past
     *                 that point the only remedy was manual SQL against live payroll data.
     */
    @Transactional
    public PayrollRunResponse revertRun(Long runId, String reverterEmpNo, String reason, boolean override) {
        PayrollRun run = payrollRunRepository.findById(runId)
                .orElseThrow(() -> new ResourceNotFoundException("PayrollRun", "id", runId));

        // State first: "this run is DRAFT, only PUBLISHED runs can be recalled" is a far more
        // useful message than "a reason is mandatory" when the caller has the wrong run.
        if (!"PUBLISHED".equals(run.getStatus())) {
            throw new PayrollRunStateException(runId, run.getStatus(), "PUBLISHED");
        }
        requireReason(reason, "recall");

        // Money already paid cannot be taken back by recalculating, so no override applies here.
        int paid = prerequisiteGuard.paidEmployeesInRun(runId);
        if (paid > 0) {
            throw new PayrollRunStateException("PayrollRun #" + runId + " cannot be recalled: salary is already "
                    + "marked paid for " + paid + " employee(s). Apply any salary change from a later month.");
        }

        boolean windowExpired = run.getPublishedAt() != null
                && run.getPublishedAt().plusHours(revertWindowHours).isBefore(LocalDateTime.now());
        if (windowExpired && !override) {
            throw new PayrollRunStateException(
                    "The recall window of " + revertWindowHours + " hour(s) after publish has expired for "
                    + "PayrollRun #" + runId + ". A privileged override with a recorded reason is required.");
        }

        EmpMaster reverter = resolveActor(reverterEmpNo);

        // Deactivate — scoped to THIS run's payslips, never the whole month's.
        List<EmpPayslip> payslips = payslipRepository.findByPayrollRun(run);
        payslips.forEach(ps -> ps.setIsActive(false));
        payslipRepository.saveAll(payslips);

        List<PayrollRunEntry> entries = payrollRunEntryRepository.findByPayrollRun_Id(runId);
        entries.forEach(e -> e.setIsActive(false));
        payrollRunEntryRepository.saveAll(entries);

        // Put back the EL grants this run had paid: they return to PENDING and can be paid by the
        // next attempt (or cancelled), exactly as loan instalments are restored below.
        List<Long> entryIds = entries.stream().map(PayrollRunEntry::getId).collect(Collectors.toList());
        if (!entryIds.isEmpty()) {
            List<com.jeevantech.payroll.entity.tams.EmpElEncashment> grants = elEncashmentRepository.findByRunEntryIds(entryIds);
            for (com.jeevantech.payroll.entity.tams.EmpElEncashment g : grants) {
                g.setStatus(com.jeevantech.payroll.entity.tams.EmpElEncashment.PENDING);
                g.setPayrollRunEntryId(null);
            }
            elEncashmentRepository.saveAll(grants);
        }

        // Put back the loan instalments this run had marked as paid.
        int restoredInstalments = loanService.restoreInstalments(runId);
        if (restoredInstalments > 0) {
            log.info("PayrollRun #{}: {} loan instalment(s) restored to pending.", runId, restoredInstalments);
        }

        run.setStatus("REVERTED");
        run.setIsActive(false);        // frees the month, so the next attempt can be created
        run.setRevertedBy(reverter);
        run.setRevertedBySupport(authUserRepository.findByUsername(reverterEmpNo)
                .map(AuthUser::supportSignature).orElse(null));
        run.setRevertedAt(LocalDateTime.now());
        PayrollRun saved = payrollRunRepository.save(run);

        PayrollRunAudit a = baseAudit(saved, PayrollRunAction.RECALL, "PUBLISHED", "REVERTED", reverter,
                reason + (windowExpired ? " [WINDOW OVERRIDE]" : ""));
        a.setEmployeeCount(payslips.size());
        auditRepository.save(a);

        log.info("PayrollRun #{} recalled by {}: {} payslip(s) and {} entry(ies) deactivated (not deleted){} — {}",
                 runId, reverterEmpNo, payslips.size(), entries.size(),
                 windowExpired ? " [window override]" : "", reason);
        return mapToRunResponse(saved);
    }

    private static class RunSummary {
        List<Integer> branchIds = Collections.emptyList();
        List<Integer> categoryIds = Collections.emptyList();
        Integer employeeCount = 0;
        List<Integer> divisionIds = Collections.emptyList();
        List<Integer> departmentIds = Collections.emptyList();
        List<Integer> designationIds = Collections.emptyList();
        String employeeSearch = "";
    }

    private Map<Long, RunSummary> getRunSummaryMap() {
        Map<Long, RunSummary> map = new HashMap<>();
        try {
            List<Object[]> rows = payrollRunEntryRepository.findRunBranchAndCategorySummary();
            for (Object[] row : rows) {
                if (row == null || row[0] == null) continue;
                Long runId = ((Number) row[0]).longValue();
                RunSummary summary = new RunSummary();
                if (row[1] != null && !((String) row[1]).isBlank()) {
                    summary.branchIds = Arrays.stream(((String) row[1]).split(","))
                            .map(String::trim)
                            .filter(s -> !s.isEmpty())
                            .map(Integer::parseInt)
                            .collect(Collectors.toList());
                }
                if (row[2] != null && !((String) row[2]).isBlank()) {
                    summary.categoryIds = Arrays.stream(((String) row[2]).split(","))
                            .map(String::trim)
                            .filter(s -> !s.isEmpty())
                            .map(Integer::parseInt)
                            .collect(Collectors.toList());
                }
                summary.employeeCount = row[3] != null ? ((Number) row[3]).intValue() : 0;
                if (row.length > 4 && row[4] != null && !((String) row[4]).isBlank()) {
                    summary.divisionIds = Arrays.stream(((String) row[4]).split(","))
                            .map(String::trim)
                            .filter(s -> !s.isEmpty())
                            .map(Integer::parseInt)
                            .collect(Collectors.toList());
                }
                if (row.length > 5 && row[5] != null && !((String) row[5]).isBlank()) {
                    summary.departmentIds = Arrays.stream(((String) row[5]).split(","))
                            .map(String::trim)
                            .filter(s -> !s.isEmpty())
                            .map(Integer::parseInt)
                            .collect(Collectors.toList());
                }
                if (row.length > 6 && row[6] != null && !((String) row[6]).isBlank()) {
                    summary.designationIds = Arrays.stream(((String) row[6]).split(","))
                            .map(String::trim)
                            .filter(s -> !s.isEmpty())
                            .map(Integer::parseInt)
                            .collect(Collectors.toList());
                }
                if (row.length > 7 && row[7] != null && !((String) row[7]).isBlank()) {
                    summary.employeeSearch = (String) row[7];
                }
                map.put(runId, summary);
            }
        } catch (Exception e) {
            log.error("Failed to fetch run branch/category summary", e);
        }
        return map;
    }

    public List<PayrollRunResponse> getAllRuns() {
        Map<Long, RunSummary> summaryMap = getRunSummaryMap();
        return payrollRunRepository.findAll().stream()
                .map(run -> {
                    PayrollRunResponse resp = mapToRunResponse(run);
                    RunSummary s = summaryMap.get(run.getId());
                    if (s != null) {
                        resp.setBranchIds(s.branchIds);
                        resp.setCategoryIds(s.categoryIds);
                        resp.setEmployeeCount(s.employeeCount);
                        resp.setDivisionIds(s.divisionIds);
                        resp.setDepartmentIds(s.departmentIds);
                        resp.setDesignationIds(s.designationIds);
                        resp.setEmployeeSearch(s.employeeSearch);
                    }
                    return resp;
                })
                .collect(Collectors.toList());
    }

    public PayrollRunResponse getRun(Long id) {
        PayrollRun run = payrollRunRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("PayrollRun", "id", id));
        PayrollRunResponse resp = mapToRunResponse(run);
        RunSummary s = getRunSummaryMap().get(id);
        if (s != null) {
            resp.setBranchIds(s.branchIds);
            resp.setCategoryIds(s.categoryIds);
            resp.setEmployeeCount(s.employeeCount);
            resp.setDivisionIds(s.divisionIds);
            resp.setDepartmentIds(s.departmentIds);
            resp.setDesignationIds(s.designationIds);
            resp.setEmployeeSearch(s.employeeSearch);
        }
        return resp;
    }

    public List<PayrollRunEntryResponse> getRunEntries(Long runId) {
        return payrollRunEntryRepository.findByPayrollRun_Id(runId).stream().map(entry ->
            PayrollRunEntryResponse.builder()
                .id(entry.getId())
                .runId(entry.getPayrollRun().getId())
                .empNo(entry.getEmployee().getEmpNo())
                .empName(entry.getEmployee().getFirstName() + " " + (entry.getEmployee().getLastName() != null ? entry.getEmployee().getLastName() : ""))
                .department(entry.getEmployee().getJobDetail() != null && entry.getEmployee().getJobDetail().getDepartment() != null ? entry.getEmployee().getJobDetail().getDepartment().getLookupValue() : "N/A")
                .workingDays(entry.getWorkingDays())
                .lopDays(entry.getLopDays())
                .paidDays(entry.getPaidDays())
                .grossEarnings(entry.getGrossEarnings())
                .totalDeductions(entry.getTotalDeductions())
                .netPay(entry.getNetPay())
                .pfEmployee(entry.getPfEmployee())
                .pfEmployer(entry.getPfEmployer())
                .esiEmployee(entry.getEsiEmployee())
                .esiEmployer(entry.getEsiEmployer())
                .status(entry.getStatus())
                .lines(entry.getLines().stream().map(l -> PayrollRunEntryResponse.LineItem.builder()
                        .variableName(l.getVariableName())
                        .lineType(l.getLineType())
                        .amount(l.getAmount())
                        .build()).collect(Collectors.toList()))
                .build()
        ).collect(Collectors.toList());
    }

    // ═════════════════════════════════════════════════════════════════════════
    //  Audit helpers
    // ═════════════════════════════════════════════════════════════════════════

    /**
     * A pre-populated audit row for one transition. Callers fill in the counts and totals that only
     * they know, then save.
     */
    private PayrollRunAudit baseAudit(PayrollRun run, PayrollRunAction action,
                                      String fromStatus, String toStatus,
                                      EmpMaster actor, String reason) {
        return PayrollRunAudit.builder()
                .runId(run.getId())
                .attemptNo(run.getAttemptNo())
                .payMonth(run.getPayMonth())
                .action(action.name())
                .fromStatus(fromStatus)
                .toStatus(toStatus)
                .actorEmpNo(actor != null ? actor.getEmpNo() : null)
                .actorUsername(com.jeevantech.payroll.audit.ActorContext.current().usernameOrSystem())
                .actionAt(LocalDateTime.now())
                .reason(reason)
                .engineVersion(SalaryCalculationService.ENGINE_VERSION)
                .usedDraftAttendance(false)
                .build();
    }

    private void audit(PayrollRun run, PayrollRunAction action, String from, String to,
                       EmpMaster actor, String reason, Integer employeeCount) {
        PayrollRunAudit a = baseAudit(run, action, from, to, actor, reason);
        a.setEmployeeCount(employeeCount);
        auditRepository.save(a);
    }

    /** The full audit trail for one run, oldest first. */
    @Transactional(readOnly = true)
    public List<PayrollRunAudit> getRunAudit(Long runId) {
        return auditRepository.findByRunIdOrderByActionAtAsc(runId);
    }

    /** Every attempt for a month, newest first — the run history behind the UI's attempt list. */
    @Transactional(readOnly = true)
    public List<PayrollRunResponse> getAttempts(String payMonth, String runType) {
        Map<Long, RunSummary> summaryMap = getRunSummaryMap();
        return payrollRunRepository.findAttempts(payMonth, runType).stream()
                .map(run -> {
                    PayrollRunResponse resp = mapToRunResponse(run);
                    RunSummary s = summaryMap.get(run.getId());
                    if (s != null) {
                        resp.setBranchIds(s.branchIds);
                        resp.setCategoryIds(s.categoryIds);
                        resp.setEmployeeCount(s.employeeCount);
                        resp.setDivisionIds(s.divisionIds);
                        resp.setDepartmentIds(s.departmentIds);
                        resp.setDesignationIds(s.designationIds);
                        resp.setEmployeeSearch(s.employeeSearch);
                    }
                    return resp;
                })
                .collect(Collectors.toList());
    }

    /**
     * A recall, discard or unapprove without a recorded reason is not auditable, so it is refused.
     */
    private void requireReason(String reason, String action) {
        if (reason == null || reason.isBlank()) {
            throw new com.jeevantech.payroll.exception.ValidationException(
                    "A reason is mandatory to " + action + " a payroll run. This is recorded in the "
                    + "audit trail and shown to whoever reviews the month.");
        }
    }

    private EmpMaster resolveActor(String username) {
        AuthUser user = authUserRepository.findByUsername(username)
                .orElseThrow(() -> new ResourceNotFoundException("AuthUser", "username", username));
        return user.getEmployee();
    }

    private static BigDecimal sum(List<PayrollRunEntry> entries,
                                  java.util.function.Function<PayrollRunEntry, BigDecimal> f) {
        return entries.stream()
                .map(f)
                .filter(java.util.Objects::nonNull)
                .reduce(BigDecimal.ZERO, BigDecimal::add)
                .setScale(2, RoundingMode.HALF_UP);
    }

    private PayrollRunResponse mapToRunResponse(PayrollRun run) {
        return PayrollRunResponse.builder()
                .id(run.getId())
                .payMonth(run.getPayMonth())
                .runType(run.getRunType())
                .status(run.getStatus())
                .remarks(run.getRemarks())
                .triggeredBy(run.getTriggeredBy() != null ? run.getTriggeredBy().getEmpNo() : null)
                .triggeredByName(run.getTriggeredBy() != null ? run.getTriggeredBy().getEmpName() : run.getTriggeredBySupport())
                .triggeredAt(run.getTriggeredAt())
                .approvedBy(run.getApprovedBy() != null ? run.getApprovedBy().getEmpNo() : null)
                .approvedByName(run.getApprovedBy() != null ? run.getApprovedBy().getEmpName() : run.getApprovedBySupport())
                .approvedAt(run.getApprovedAt())
                .publishedBy(run.getPublishedBy() != null ? run.getPublishedBy().getEmpNo() : null)
                .publishedByName(run.getPublishedBy() != null ? run.getPublishedBy().getEmpName() : run.getPublishedBySupport())
                .publishedAt(run.getPublishedAt())
                .revertedBy(run.getRevertedBy() != null ? run.getRevertedBy().getEmpNo() : null)
                .revertedByName(run.getRevertedBy() != null ? run.getRevertedBy().getEmpName() : run.getRevertedBySupport())
                .revertedAt(run.getRevertedAt())
                .attemptNo(run.getAttemptNo())
                .isActive(run.getIsActive())
                .build();
    }

    /**
     * Employees who already have a live payslip for the month.
     *
     * <p>Only ACTIVE payslips count. A recalled run's payslips are retained but deactivated, so
     * without the active filter a reverted month would still report everyone as processed and the
     * UI would show them as paid.</p>
     */
    public List<String> getProcessedEmployees(String payMonth) {
        return payslipRepository.findActiveByPayMonth(payMonth)
                .stream()
                .map(p -> p.getEmployee().getEmpNo())
                .toList();
    }

    /** empNo to {runId, status} for employees in an unpublished run, so the UI can lock and label them. */
    public java.util.Map<String, java.util.Map<String, Object>> getEmployeesInOpenRuns(String payMonth) {
        java.util.Map<String, java.util.Map<String, Object>> result = new java.util.LinkedHashMap<>();
        for (Object[] row : payrollRunRepository.findUnpublishedRunMembership(payMonth)) {
            result.put((String) row[0], java.util.Map.of("runId", row[1], "status", row[2]));
        }
        return result;
    }
}
