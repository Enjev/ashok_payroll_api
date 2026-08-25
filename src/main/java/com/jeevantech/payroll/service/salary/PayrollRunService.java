package com.jeevantech.payroll.service.salary;

import com.jeevantech.payroll.dto.request.salary.PayrollRunRequest;
import com.jeevantech.payroll.dto.response.salary.PayrollRunEntryResponse;
import com.jeevantech.payroll.dto.response.salary.PayrollRunResponse;
import com.jeevantech.payroll.entity.auth.AuthUser;
import com.jeevantech.payroll.entity.employee.EmpMaster;
import com.jeevantech.payroll.entity.master.BenefitsNorms;
import com.jeevantech.payroll.entity.salary.EmpPayslip;
import com.jeevantech.payroll.entity.salary.EmpPayslipLine;
import com.jeevantech.payroll.entity.salary.PayrollRun;
import com.jeevantech.payroll.entity.salary.PayrollRunEntry;
import com.jeevantech.payroll.entity.salary.PayrollRunEntryLine;
import com.jeevantech.payroll.exception.DuplicateResourceException;
import com.jeevantech.payroll.exception.PayrollRunStateException;
import com.jeevantech.payroll.exception.ResourceNotFoundException;
import com.jeevantech.payroll.repository.auth.AuthUserRepository;
import com.jeevantech.payroll.repository.employee.EmpMasterRepository;
import com.jeevantech.payroll.repository.master.BenefitsNormsRepository;
import com.jeevantech.payroll.repository.salary.EmpPayslipRepository;
import com.jeevantech.payroll.repository.salary.PayrollRunEntryRepository;
import com.jeevantech.payroll.repository.salary.PayrollRunRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 *
 * NOTE ON CLIENT REQUIREMENTS:
 * TDS, Loan repayments (EmpLoan), POI (Proof of Investment), and IT Declarations (EmpItDeclaration)
 * are NOT wired to the payroll run execution. All salary computations are driven exclusively by
 * active salary assignments, attendance summaries, OT, rate multipliers, attendance rewards,
 * benefit norms (PF/ESI), and one-off allowance/deduction entries.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PayrollRunService {

    private final PayrollRunRepository payrollRunRepository;
    private final PayrollRunEntryRepository payrollRunEntryRepository;
    private final EmpMasterRepository empMasterRepository;
    private final AuthUserRepository authUserRepository;
    private final BenefitsNormsRepository benefitsNormsRepository;
    private final SalaryCalculationService salaryCalculationService;
    private final EmpPayslipRepository payslipRepository;

    // ─────────────────────────────────────────────────────────────────────────
    // Prevent duplicate active runs
    // ─────────────────────────────────────────────────────────────────────────
    @Transactional
    public PayrollRunResponse createRun(PayrollRunRequest request, String currentUserEmpNo) {
        // Prevent duplicate active runs for the same (pay_month, run_type)
        Optional<PayrollRun> existing = payrollRunRepository.findByPayMonthAndRunType(
                request.getPayMonth(), request.getRunType());
        if (existing.isPresent() && !"REVERTED".equals(existing.get().getStatus())) {
            throw new DuplicateResourceException(
                    "A payroll run for month '" + request.getPayMonth()
                    + "' and type '" + request.getRunType()
                    + "' already exists with status: " + existing.get().getStatus()
                    + ". Revert or complete the existing run first.");
        }

        AuthUser user = authUserRepository.findByUsername(currentUserEmpNo)
                .orElseThrow(() -> new ResourceNotFoundException("AuthUser", "username", currentUserEmpNo));
        EmpMaster triggeredBy = user.getEmployee();

        PayrollRun run = PayrollRun.builder()
                .payMonth(request.getPayMonth())
                .runType(request.getRunType())
                .status("DRAFT")
                .remarks(request.getRemarks())
                .triggeredBy(triggeredBy)
                .triggeredAt(LocalDateTime.now())
                .build();

        return mapToRunResponse(payrollRunRepository.save(run));
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Async compute with FAILED terminal state + norms validation
    // ─────────────────────────────────────────────────────────────────────────
    @Async("payrollRunExecutor")
    @Transactional
    public void computeRunAsync(Long runId, List<String> empIds, String payMonth) {
        log.info("Starting async compute for PayrollRun ID: {}", runId);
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
            List<BenefitsNorms> allNorms = benefitsNormsRepository.findAllActive();
            BenefitsNorms pfNorms  = allNorms.stream()
                    .filter(n -> "PF".equalsIgnoreCase(n.getBenefitName())).findFirst().orElse(null);
            BenefitsNorms esiNorms = allNorms.stream()
                    .filter(n -> "ESI".equalsIgnoreCase(n.getBenefitName())).findFirst().orElse(null);

            // Fail fast if required norms are absent — a silent zero-entry run is
            // indistinguishable from a successful empty run and is always a misconfiguration.
            if (pfNorms == null || esiNorms == null) {
                String missing = (pfNorms == null ? "PF" : "") + (esiNorms == null ? " ESI" : "");
                String errorMsg = "Payroll computation aborted: required benefit norms not found for ["
                        + missing.trim() + "]. Configure active norms in Payroll Settings before running payroll.";
                log.error("PayrollRun #{} failed — {}", runId, errorMsg);
                run.setStatus("FAILED");
                run.setRemarks((run.getRemarks() != null ? run.getRemarks() + "\n" : "") + "ERROR: " + errorMsg);
                payrollRunRepository.save(run);
                return;
            }

            // Pre-fetch all data to prevent N+1 queries
            SalaryCalculationService.SalaryCalculationContext ctx = salaryCalculationService.buildContext(empIds, payMonth, yearMonth);

            List<PayrollRunEntry> entriesToSave = new ArrayList<>();
            // Track per-employee outcomes for transparency in remarks
            List<String> skippedEmpNos = new ArrayList<>();
            List<String> failedEmpNos  = new ArrayList<>();

            for (String empNo : empIds) {
                Optional<EmpMaster> empOpt = empMasterRepository.findById(empNo);
                if (empOpt.isEmpty()) {
                    log.warn("PayrollRun #{}: employee {} not found — skipping", runId, empNo);
                    skippedEmpNos.add(empNo + " (not found)");
                    continue;
                }

                // F21: server-side ACTIVE guard — skip terminated employees
                EmpMaster emp = empOpt.get();
                if (!"ACTIVE".equals(emp.getStatus())) {
                    log.warn("PayrollRun #{}: skipping employee {} — status is '{}', not ACTIVE",
                            runId, empNo, emp.getStatus());
                    skippedEmpNos.add(empNo + " (status=" + emp.getStatus() + ")");
                    continue;
                }

                try {
                    PayrollRunEntry entry = salaryCalculationService.computeForEmployee(
                            emp, payMonth, yearMonth, pfNorms, esiNorms, run, ctx);
                    if (entry != null) {
                        entriesToSave.add(entry);
                    }
                } catch (Exception e) {
                    log.error("PayrollRun #{}: failed to compute salary for employee {} — skipping", runId, empNo, e);
                    failedEmpNos.add(empNo + " (" + e.getMessage() + ")");
                }
            }

            payrollRunEntryRepository.saveAll(entriesToSave);
            run.setStatus("COMPUTED");

            // Build a summary appended to remarks so HR can see the per-employee outcome
            StringBuilder summary = new StringBuilder();
            summary.append("Computed: ").append(entriesToSave.size())
                   .append(" | Skipped: ").append(skippedEmpNos.size())
                   .append(" | Failed: ").append(failedEmpNos.size());
            if (!skippedEmpNos.isEmpty()) {
                summary.append("\nSkipped employees: ").append(String.join(", ", skippedEmpNos));
            }
            if (!failedEmpNos.isEmpty()) {
                summary.append("\nFailed employees: ").append(String.join(", ", failedEmpNos));
            }
            run.setRemarks((run.getRemarks() != null ? run.getRemarks() + "\n" : "") + summary);

            payrollRunRepository.save(run);
            log.info("Finished async compute for PayrollRun ID: {} — {}", runId, summary);

        } catch (Exception e) {
            // Catch any outer exception (DB failure, NPE, etc.) and set FAILED
            // so the frontend polling loop can terminate and show an error.
            log.error("PayrollRun #{} failed during async compute: {}", runId, e.getMessage(), e);
            try {
                run.setStatus("FAILED");
                run.setRemarks((run.getRemarks() != null ? run.getRemarks() + "\n" : "")
                        + "ERROR: " + e.getMessage());
                payrollRunRepository.save(run);
            } catch (Exception saveEx) {
                log.error("Could not persist FAILED status for PayrollRun #{}: {}", runId, saveEx.getMessage());
            }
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

        // 2-person integrity check: the run creator cannot also approve it
        if (run.getTriggeredBy().getEmpNo().equals(approver.getEmpNo())) {
            throw new PayrollRunStateException(
                    "The person who created PayrollRun #" + runId
                    + " cannot also approve it (2-person integrity check).");
        }

        run.setStatus("APPROVED");
        run.setApprovedBy(approver);
        run.setApprovedAt(LocalDateTime.now());

        return mapToRunResponse(payrollRunRepository.save(run));
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Publish run (with duplicate-payslip guard)
    // ─────────────────────────────────────────────────────────────────────────
    @Transactional
    public PayrollRunResponse publishRun(Long runId, String publisherEmpNo) {
        PayrollRun run = payrollRunRepository.findById(runId)
                .orElseThrow(() -> new ResourceNotFoundException("PayrollRun", "id", runId));

        if (!"APPROVED".equals(run.getStatus())) {
            throw new PayrollRunStateException(runId, run.getStatus(), "APPROVED");
        }

        AuthUser user = authUserRepository.findByUsername(publisherEmpNo)
                .orElseThrow(() -> new ResourceNotFoundException("AuthUser", "username", publisherEmpNo));
        EmpMaster publisher = user.getEmployee();

        List<PayrollRunEntry> entries = payrollRunEntryRepository.findByPayrollRun_Id(runId);

        List<EmpPayslip> payslipsToSave = new ArrayList<>();
        LocalDateTime now = LocalDateTime.now();

        // F17: run-level accumulators for Finance reconciliation
        java.math.BigDecimal sumGross       = java.math.BigDecimal.ZERO;
        java.math.BigDecimal sumDeductions  = java.math.BigDecimal.ZERO;
        java.math.BigDecimal sumNet         = java.math.BigDecimal.ZERO;
        int needsReviewCount = 0;

        for (PayrollRunEntry entry : entries) {
            // Explicit existence check before creating a payslip.
            // The DB also has a UNIQUE(emp_no, pay_month) constraint as a second line of defence.
            Optional<EmpPayslip> existingPayslip = payslipRepository
                    .findByEmployee_EmpNoAndPayMonth(entry.getEmployee().getEmpNo(), run.getPayMonth());
            if (existingPayslip.isPresent()) {
                log.warn("Skipping duplicate payslip for employee {} in month {} — payslip ID {} already exists.",
                        entry.getEmployee().getEmpNo(), run.getPayMonth(), existingPayslip.get().getId());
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
        run.setPublishedAt(now);
        run.setRemarks((run.getRemarks() != null ? run.getRemarks() + "\n" : "") + runSummary);

        return mapToRunResponse(payrollRunRepository.save(run));
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Revert run (scoped to the specific run's entries only)
    // ─────────────────────────────────────────────────────────────────────────
    @Transactional
    public PayrollRunResponse revertRun(Long runId, String reverterEmpNo) {
        PayrollRun run = payrollRunRepository.findById(runId)
                .orElseThrow(() -> new ResourceNotFoundException("PayrollRun", "id", runId));

        if (!"PUBLISHED".equals(run.getStatus())) {
            throw new PayrollRunStateException(runId, run.getStatus(), "PUBLISHED");
        }

        // Enforce 24-hour revert window
        if (run.getPublishedAt() != null && run.getPublishedAt().plusHours(24).isBefore(LocalDateTime.now())) {
            throw new PayrollRunStateException(
                    "Revert window has expired (24 hours after publish) for PayrollRun #" + runId
                    + ". Please contact an administrator to perform a manual correction.");
        }

        AuthUser user = authUserRepository.findByUsername(reverterEmpNo)
                .orElseThrow(() -> new ResourceNotFoundException("AuthUser", "username", reverterEmpNo));
        EmpMaster reverter = user.getEmployee();

        // Delete ONLY the payslips produced by this specific run, NOT all payslips for the month.
        List<EmpPayslip> payslips = payslipRepository.findByPayrollRun(run);
        log.info("Reverting PayrollRun #{}: deleting {} payslip(s) scoped to this run.", runId, payslips.size());
        payslipRepository.deleteAll(payslips);

        run.setStatus("REVERTED");
        run.setRevertedBy(reverter);
        run.setRevertedAt(LocalDateTime.now());

        return mapToRunResponse(payrollRunRepository.save(run));
    }

    public List<PayrollRunResponse> getAllRuns() {
        return payrollRunRepository.findAll().stream().map(this::mapToRunResponse).collect(Collectors.toList());
    }

    public PayrollRunResponse getRun(Long id) {
        return payrollRunRepository.findById(id)
                .map(this::mapToRunResponse)
                .orElseThrow(() -> new ResourceNotFoundException("PayrollRun", "id", id));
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

    private PayrollRunResponse mapToRunResponse(PayrollRun run) {
        return PayrollRunResponse.builder()
                .id(run.getId())
                .payMonth(run.getPayMonth())
                .runType(run.getRunType())
                .status(run.getStatus())
                .remarks(run.getRemarks())
                .triggeredBy(run.getTriggeredBy() != null ? run.getTriggeredBy().getEmpNo() : null)
                .triggeredAt(run.getTriggeredAt())
                .approvedBy(run.getApprovedBy() != null ? run.getApprovedBy().getEmpNo() : null)
                .approvedAt(run.getApprovedAt())
                .publishedBy(run.getPublishedBy() != null ? run.getPublishedBy().getEmpNo() : null)
                .publishedAt(run.getPublishedAt())
                .revertedBy(run.getRevertedBy() != null ? run.getRevertedBy().getEmpNo() : null)
                .revertedAt(run.getRevertedAt())
                .build();
    }

    public List<String> getProcessedEmployees(String payMonth) {
        return payslipRepository.findByPayMonth(payMonth)
                .stream()
                .map(p -> p.getEmployee().getEmpNo())
                .toList();
    }
}
