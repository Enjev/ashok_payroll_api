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

    @Transactional
    public PayrollRunResponse createRun(PayrollRunRequest request, String currentUserEmpNo) {
        // Prevent duplicate runs
        Optional<PayrollRun> existing = payrollRunRepository.findByPayMonthAndRunType(request.getPayMonth(), request.getRunType());
        if (existing.isPresent() && !"REVERTED".equals(existing.get().getStatus())) {
            throw new RuntimeException("A payroll run for this month and type already exists with status: " + existing.get().getStatus());
        }

        AuthUser user = authUserRepository.findByUsername(currentUserEmpNo)
                .orElseThrow(() -> new RuntimeException("Authenticated user not found in AuthUser table"));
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

    @Async("payrollRunExecutor")
    @Transactional
    public void computeRunAsync(Long runId, List<String> empIds, String payMonth) {
        log.info("Starting async compute for PayrollRun ID: {}", runId);
        PayrollRun run = payrollRunRepository.findById(runId).orElseThrow();
        
        YearMonth yearMonth = YearMonth.parse(payMonth);
        List<BenefitsNorms> allNorms = benefitsNormsRepository.findAllActive();
        BenefitsNorms pfNorms = allNorms.stream().filter(n -> "PF".equalsIgnoreCase(n.getBenefitName())).findFirst().orElse(null);
        BenefitsNorms esiNorms = allNorms.stream().filter(n -> "ESI".equalsIgnoreCase(n.getBenefitName())).findFirst().orElse(null);

        List<PayrollRunEntry> entriesToSave = new ArrayList<>();

        for (String empNo : empIds) {
            Optional<EmpMaster> empOpt = empMasterRepository.findById(empNo);
            if (empOpt.isEmpty()) continue;

            try {
                PayrollRunEntry entry = salaryCalculationService.computeForEmployee(empOpt.get(), payMonth, yearMonth, pfNorms, esiNorms, run);
                if (entry != null) {
                    entriesToSave.add(entry);
                }
            } catch (Exception e) {
                log.error("Failed to compute salary for employee: {}", empNo, e);
            }
        }

        payrollRunEntryRepository.saveAll(entriesToSave);
        run.setStatus("COMPUTED");
        payrollRunRepository.save(run);
        log.info("Finished async compute for PayrollRun ID: {}", runId);
    }

    @Transactional
    public PayrollRunResponse approveRun(Long runId, String approverEmpNo) {
        PayrollRun run = payrollRunRepository.findById(runId).orElseThrow();
        if (!"COMPUTED".equals(run.getStatus())) {
            throw new RuntimeException("Run must be in COMPUTED state to approve.");
        }
        
        // 2-person approval check (optional rule enforcement)
        AuthUser user = authUserRepository.findByUsername(approverEmpNo)
                .orElseThrow(() -> new RuntimeException("Approver user not found"));
        EmpMaster approver = user.getEmployee();

        if (run.getTriggeredBy().getEmpNo().equals(approver.getEmpNo())) {
            throw new RuntimeException("The person who created the run cannot also approve it (2-person integrity check).");
        }

        run.setStatus("APPROVED");
        run.setApprovedBy(approver);
        run.setApprovedAt(LocalDateTime.now());

        return mapToRunResponse(payrollRunRepository.save(run));
    }

    @Transactional
    public PayrollRunResponse publishRun(Long runId, String publisherEmpNo) {
        PayrollRun run = payrollRunRepository.findById(runId).orElseThrow();
        if (!"APPROVED".equals(run.getStatus())) {
            throw new RuntimeException("Run must be APPROVED before publishing.");
        }

        AuthUser user = authUserRepository.findByUsername(publisherEmpNo)
                .orElseThrow(() -> new RuntimeException("Publisher user not found"));
        EmpMaster publisher = user.getEmployee();
        
        List<PayrollRunEntry> entries = payrollRunEntryRepository.findByPayrollRun_Id(runId);

        List<EmpPayslip> payslipsToSave = new ArrayList<>();
        LocalDateTime now = LocalDateTime.now();

        for (PayrollRunEntry entry : entries) {
            EmpPayslip payslip = EmpPayslip.builder()
                    .employee(entry.getEmployee())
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
                    .status("PUBLISHED")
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
        }

        payslipRepository.saveAll(payslipsToSave);
        
        run.setStatus("PUBLISHED");
        run.setPublishedBy(publisher);
        run.setPublishedAt(now);

        return mapToRunResponse(payrollRunRepository.save(run));
    }

    @Transactional
    public PayrollRunResponse revertRun(Long runId, String reverterEmpNo) {
        PayrollRun run = payrollRunRepository.findById(runId).orElseThrow();
        if (!"PUBLISHED".equals(run.getStatus())) {
            throw new RuntimeException("Can only revert PUBLISHED runs.");
        }
        
        // Check Revert Window (e.g., 24 hours)
        if (run.getPublishedAt() != null && run.getPublishedAt().plusHours(24).isBefore(LocalDateTime.now())) {
            throw new RuntimeException("Revert window has expired (24 hours). Cannot revert.");
        }

        AuthUser user = authUserRepository.findByUsername(reverterEmpNo)
                .orElseThrow(() -> new RuntimeException("Reverter user not found"));
        EmpMaster reverter = user.getEmployee();

        // Delete all generated payslips for this month
        List<EmpPayslip> payslips = payslipRepository.findByPayMonth(run.getPayMonth());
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
        return payrollRunRepository.findById(id).map(this::mapToRunResponse).orElseThrow();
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
