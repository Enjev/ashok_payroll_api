package com.jeevantech.payroll.service.salary;

import com.jeevantech.payroll.dto.request.salary.SettlementSaveRequest;
import com.jeevantech.payroll.dto.response.salary.SettlementPreviewResponse;
import com.jeevantech.payroll.entity.employee.EmpExitDetail;
import com.jeevantech.payroll.entity.employee.EmpExitSettlement;
import com.jeevantech.payroll.entity.employee.EmpMaster;
import com.jeevantech.payroll.entity.master.MasterVariable;
import com.jeevantech.payroll.entity.salary.EmpSalaryAssignment;
import com.jeevantech.payroll.entity.salary.PayrollRunEntry;
import com.jeevantech.payroll.entity.salary.SalaryAssignmentVariable;
import com.jeevantech.payroll.entity.tams.EmpLeaveBalance;
import com.jeevantech.payroll.exception.ResourceNotFoundException;
import com.jeevantech.payroll.exception.ValidationException;
import com.jeevantech.payroll.repository.employee.EmpExitDetailRepository;
import com.jeevantech.payroll.repository.employee.EmpExitSettlementRepository;
import com.jeevantech.payroll.repository.salary.EmpSalaryAssignmentRepository;
import com.jeevantech.payroll.repository.tams.EmpLeaveBalanceRepository;
import com.jeevantech.payroll.service.salary.SalaryCalculationService.SalaryCalculationContext;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.Period;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

@Slf4j
@Service
@RequiredArgsConstructor
public class SettlementEngineService {

    private final EmpExitDetailRepository exitDetailRepository;
    private final EmpExitSettlementRepository exitSettlementRepository;
    private final EmpSalaryAssignmentRepository salaryAssignmentRepository;
    private final EmpLeaveBalanceRepository leaveBalanceRepository;
    private final SalaryCalculationService salaryCalculationService;

    /**
     * Immutable value carrier for pure calculation results.
     * Prevents calculation drift between preview and save (H-6).
     */
    public record SettlementAmounts(
            BigDecimal finalMonthSalary,
            BigDecimal leaveEncashmentAmount,
            BigDecimal leaveBalance,
            BigDecimal gratuityAmount,
            int tenureYears,
            int tenureMonths,
            int gratuityYears,
            List<String> notes
    ) {}

    /**
     * Pure calculator for all engine-derived settlement components.
     * Shared identically by previewSettlement and saveSettlement (H-6).
     */
    public SettlementAmounts computeAmounts(EmpExitDetail exitDetail, String empNo) {
        EmpMaster emp = exitDetail.getEmployee();
        LocalDate lwd = exitDetail.getLastWorkingDay();
        LocalDate doj = emp.getJobDetail() != null ? emp.getJobDetail().getDateOfJoining() : null;

        List<String> notes = new ArrayList<>();

        // 1. Calculate Tenure
        int tenureYears = 0;
        int tenureMonths = 0;
        int gratuityYears = 0;
        if (doj != null && lwd != null) {
            Period p = Period.between(doj, lwd);
            tenureYears = p.getYears();
            tenureMonths = p.getMonths();
            // Payment of Gratuity Act 1972 s.4(2): a part-year of MORE than six months counts as
            // a full year when computing the amount. s.4(1) eligibility is a separate test on
            // COMPLETED years of continuous service, so the round-up must not feed into it —
            // otherwise an employee at 4y7m qualifies and is paid for five.
            gratuityYears = p.getYears() + (p.getMonths() > 6 ? 1 : 0);
            notes.add("Tenure: " + tenureYears + " years, " + tenureMonths + " months, " + p.getDays() + " days.");
        }

        // Fetch active salary assignment (JOIN-FETCHed to avoid N+1 queries)
        List<EmpSalaryAssignment> assignments = salaryAssignmentRepository
                .findActiveForPayroll(List.of(empNo), "ACTIVE");
        Optional<EmpSalaryAssignment> optAssignment = assignments.stream().findFirst();
        if (optAssignment.isEmpty()) {
            notes.add("No active salary assignment found. EL, Gratuity and Notice Period cannot be calculated accurately.");
        }

        // 2. Leave Encashment (EL/PL)
        BigDecimal elBalance = BigDecimal.ZERO;
        BigDecimal elAmount = BigDecimal.ZERO;
        if (lwd != null) {
            int lwdYear = lwd.getYear();
            String financialYear = lwd.getMonthValue() >= 4
                    ? lwdYear + "-" + String.valueOf(lwdYear + 1).substring(2)      // Apr-Mar: "2024-25"
                    : (lwdYear - 1) + "-" + String.valueOf(lwdYear).substring(2);   // Jan-Mar: "2023-24"

            List<EmpLeaveBalance> balances = leaveBalanceRepository.findByEmployeeAndYearWithLeaveType(empNo, financialYear);
            for (EmpLeaveBalance bal : balances) {
                if (bal.getLeaveType().getLeaveCode() != null &&
                        (bal.getLeaveType().getLeaveCode().equalsIgnoreCase("EL") || bal.getLeaveType().getLeaveCode().equalsIgnoreCase("PL"))) {
                    elBalance = bal.getAvailableBalance();
                    if (elBalance == null || elBalance.signum() < 0) elBalance = BigDecimal.ZERO;
                    break;
                }
            }

            if (elBalance.compareTo(BigDecimal.ZERO) > 0 && optAssignment.isPresent()) {
                BigDecimal elWageBase = BigDecimal.ZERO;
                for (SalaryAssignmentVariable v : optAssignment.get().getVariables()) {
                    MasterVariable mv = v.getVariable();
                    if (Boolean.TRUE.equals(mv.getEl()) && mv.getType() == 0) {
                        elWageBase = elWageBase.add(v.getCalculatedAmount() != null ? v.getCalculatedAmount() : BigDecimal.ZERO);
                    }
                }
                if (elWageBase.compareTo(BigDecimal.ZERO) > 0) {
                    BigDecimal dailyRate = elWageBase.divide(new BigDecimal("30"), 2, RoundingMode.HALF_UP);
                    elAmount = dailyRate.multiply(elBalance).setScale(0, RoundingMode.HALF_UP);
                    notes.add("Leave Encashment: " + elBalance + " days @ " + dailyRate + "/day = " + elAmount);
                } else {
                    notes.add("Leave Encashment: EL balance exists but no salary components are marked for EL calculation.");
                }
            }
        }

        // 3. Gratuity (Eligible after completed 5 years)
        BigDecimal gratuityAmount = BigDecimal.ZERO;
        if (tenureYears >= 5 && optAssignment.isPresent()) {
            BigDecimal gratuityWageBase = BigDecimal.ZERO;
            for (SalaryAssignmentVariable v : optAssignment.get().getVariables()) {
                MasterVariable mv = v.getVariable();
                if (Boolean.TRUE.equals(mv.getGratuity()) && mv.getType() == 0) {
                    gratuityWageBase = gratuityWageBase.add(v.getCalculatedAmount() != null ? v.getCalculatedAmount() : BigDecimal.ZERO);
                }
            }

            if (gratuityWageBase.compareTo(BigDecimal.ZERO) > 0) {
                BigDecimal maxCap = new BigDecimal("2000000");
                gratuityAmount = gratuityWageBase
                        .multiply(BigDecimal.valueOf(15))
                        .multiply(BigDecimal.valueOf(gratuityYears))
                        .divide(BigDecimal.valueOf(26), 0, RoundingMode.HALF_UP)
                        .min(maxCap);
                notes.add("Gratuity: Eligible. Base = " + gratuityWageBase + ". Formula: (Base * 15 * " + gratuityYears + ") / 26 = " + gratuityAmount);
            }
        } else if (tenureYears > 0) {
            notes.add("Gratuity: Not eligible (less than 5 years of service).");
        }

        // 4. Final Month Salary (Prorated via salary calculation engine)
        BigDecimal finalMonthSalary = BigDecimal.ZERO;
        if (lwd != null) {
            try {
                YearMonth lwdMonth = YearMonth.of(lwd.getYear(), lwd.getMonthValue());
                SalaryCalculationContext ctx = salaryCalculationService.buildContext(List.of(empNo), lwdMonth.toString(), lwdMonth, false);
                PayrollRunEntry entry = salaryCalculationService.computeForEmployee(emp, lwdMonth.toString(), lwdMonth, null, ctx);

                if (entry != null) {
                    finalMonthSalary = entry.getNetPay();
                    notes.add("Final Month Salary (Prorated to LWD): " + finalMonthSalary);
                } else {
                    String reason = ctx.skippedWithReason.get(empNo);
                    notes.add("Final Month Salary: Could not compute (" + reason + ")");
                }
            } catch (Exception e) {
                notes.add("Final Month Salary: Error computing preview - " + e.getMessage());
                log.warn("computeAmounts: could not compute final month salary for {} — {}", empNo, e.getMessage());
            }
        }

        return new SettlementAmounts(
                finalMonthSalary,
                elAmount,
                elBalance,
                gratuityAmount,
                tenureYears,
                tenureMonths,
                gratuityYears,
                notes
        );
    }

    @Transactional(readOnly = true)
    public SettlementPreviewResponse previewSettlement(String empNo, Integer exitId) {
        log.info("Previewing settlement for employee: {}, exitId: {}", empNo, exitId);

        EmpExitDetail exitDetail = exitDetailRepository.findById(exitId)
                .orElseThrow(() -> new ResourceNotFoundException("EmpExitDetail", "id", exitId));

        if (!exitDetail.getEmployee().getEmpNo().equals(empNo)) {
            throw new AccessDeniedException("Exit detail does not belong to this employee");
        }

        EmpMaster emp = exitDetail.getEmployee();
        SettlementAmounts amounts = computeAmounts(exitDetail, empNo);

        SettlementPreviewResponse response = new SettlementPreviewResponse();
        response.setEmpNo(empNo);
        response.setEmployeeName(emp.getFirstName() + (emp.getLastName() != null ? " " + emp.getLastName() : ""));
        response.setLastWorkingDay(exitDetail.getLastWorkingDay());
        response.setDateOfJoining(emp.getJobDetail() != null ? emp.getJobDetail().getDateOfJoining() : null);
        response.setTenureYears(amounts.tenureYears());
        response.setTenureMonths(amounts.tenureMonths());
        response.setLeaveBalance(amounts.leaveBalance());
        response.setLeaveEncashmentAmount(amounts.leaveEncashmentAmount());
        response.setGratuityAmount(amounts.gratuityAmount());
        response.setFinalMonthSalary(amounts.finalMonthSalary());
        response.setCalculationNotes(String.join("\n", amounts.notes()));

        // Populate saved values if a settlement draft/record already exists
        Optional<EmpExitSettlement> existingOpt = exitSettlementRepository.findByEmployee_EmpNoAndExitDetail_Id(empNo, exitId);
        if (existingOpt.isPresent()) {
            EmpExitSettlement existing = existingOpt.get();
            response.setSettlementId(existing.getId());
            response.setStatus(existing.getStatus());
            response.setNoticePeriodRequiredDays(existing.getNoticePeriodRequiredDays());
            response.setNoticePeriodServedDays(existing.getNoticePeriodServedDays());
            response.setNoticePeriodPayout(nz(existing.getNoticePeriodPayout()));
            response.setNoticePeriodRecovery(nz(existing.getNoticePeriodRecovery()));
            response.setAssetRecovery(nz(existing.getAssetRecovery()));
            response.setOtherEarnings(nz(existing.getOtherEarnings()));
            response.setOtherDeductions(nz(existing.getOtherDeductions()));
            response.setRemarks(existing.getRemarks());
        } else {
            response.setStatus("DRAFT");
            response.setNoticePeriodRequiredDays(0);
            response.setNoticePeriodServedDays(0);
            response.setNoticePeriodPayout(BigDecimal.ZERO);
            response.setNoticePeriodRecovery(BigDecimal.ZERO);
            response.setAssetRecovery(BigDecimal.ZERO);
            response.setOtherEarnings(BigDecimal.ZERO);
            response.setOtherDeductions(BigDecimal.ZERO);
            response.setRemarks("");
        }

        calculateNet(response);
        return response;
    }

    private void calculateNet(SettlementPreviewResponse res) {
        BigDecimal earnings = nz(res.getFinalMonthSalary())
                .add(nz(res.getLeaveEncashmentAmount()))
                .add(nz(res.getGratuityAmount()))
                .add(nz(res.getNoticePeriodPayout()))
                .add(nz(res.getOtherEarnings()));

        BigDecimal deductions = nz(res.getNoticePeriodRecovery())
                .add(nz(res.getAssetRecovery()))
                .add(nz(res.getOtherDeductions()));

        res.setNetSettlementAmount(earnings.subtract(deductions));
    }

    @Transactional
    public void saveSettlement(String empNo, Integer exitId, SettlementSaveRequest request, String currentUser) {
        log.info("Saving settlement for employee: {}, exitId: {}", empNo, exitId);

        EmpExitDetail exitDetail = exitDetailRepository.findById(exitId)
                .orElseThrow(() -> new ResourceNotFoundException("EmpExitDetail", "id", exitId));

        if (!exitDetail.getEmployee().getEmpNo().equals(empNo)) {
            throw new AccessDeniedException("Exit detail does not belong to this employee");
        }

        EmpExitSettlement settlement = exitSettlementRepository.findByEmployee_EmpNoAndExitDetail_Id(empNo, exitId)
                .orElse(new EmpExitSettlement());

        if ("APPROVED".equals(settlement.getStatus()) || "PAID".equals(settlement.getStatus())) {
            throw new ValidationException("Cannot modify an approved or paid settlement");
        }

        settlement.setEmployee(exitDetail.getEmployee());
        settlement.setExitDetail(exitDetail);
        settlement.setSettlementDate(LocalDate.now());

        // Derive amounts via the shared pure calculator (H-6)
        SettlementAmounts amounts = computeAmounts(exitDetail, empNo);
        settlement.setFinalMonthSalary(amounts.finalMonthSalary());
        settlement.setLeaveEncashmentAmount(amounts.leaveEncashmentAmount());
        settlement.setGratuityAmount(amounts.gratuityAmount());

        // Save notice period days (H-5)
        settlement.setNoticePeriodRequiredDays(request.getNoticePeriodRequiredDays());
        settlement.setNoticePeriodServedDays(request.getNoticePeriodServedDays());

        settlement.setNoticePeriodPayout(nz(request.getNoticePeriodPayout()));
        settlement.setOtherEarnings(nz(request.getOtherEarnings()));

        settlement.setNoticePeriodRecovery(nz(request.getNoticePeriodRecovery()));
        settlement.setAssetRecovery(nz(request.getAssetRecovery()));
        settlement.setOtherDeductions(nz(request.getOtherDeductions()));

        BigDecimal earnings = nz(settlement.getFinalMonthSalary())
                .add(nz(settlement.getLeaveEncashmentAmount()))
                .add(nz(settlement.getGratuityAmount()))
                .add(nz(settlement.getNoticePeriodPayout()))
                .add(nz(settlement.getOtherEarnings()));

        BigDecimal deductions = nz(settlement.getNoticePeriodRecovery())
                .add(nz(settlement.getAssetRecovery()))
                .add(nz(settlement.getOtherDeductions()));

        settlement.setNetSettlementAmount(earnings.subtract(deductions));

        settlement.setRemarks(request.getRemarks());
        settlement.setStatus("PENDING_APPROVAL");

        if (currentUser != null) {
            if (settlement.getId() == null && settlement.getCreatedBy() == null) {
                settlement.setCreatedBy(currentUser);
            }
            settlement.setUpdatedBy(currentUser);
        }

        exitSettlementRepository.save(settlement);
    }

    @Transactional
    public void approveSettlement(String empNo, Integer exitId, String approver) {
        log.info("Approving settlement for employee: {}, exitId: {} by {}", empNo, exitId, approver);

        EmpExitSettlement settlement = exitSettlementRepository.findByEmployee_EmpNoAndExitDetail_Id(empNo, exitId)
                .orElseThrow(() -> new ResourceNotFoundException("EmpExitSettlement", "exitId", exitId));

        if (!"PENDING_APPROVAL".equals(settlement.getStatus()) && !"DRAFT".equals(settlement.getStatus())) {
            throw new ValidationException("Only pending or draft settlements can be approved. Current status: " + settlement.getStatus());
        }

        settlement.setStatus("APPROVED");
        settlement.setApprovedBy(approver);
        settlement.setApprovedAt(java.time.LocalDateTime.now());

        exitSettlementRepository.save(settlement);
    }

    private BigDecimal nz(BigDecimal val) {
        return val == null ? BigDecimal.ZERO : val;
    }
}
