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
import com.jeevantech.payroll.repository.employee.EmpExitDetailRepository;
import com.jeevantech.payroll.repository.employee.EmpExitSettlementRepository;
import com.jeevantech.payroll.repository.salary.EmpSalaryAssignmentRepository;
import com.jeevantech.payroll.repository.tams.EmpLeaveBalanceRepository;
import com.jeevantech.payroll.service.salary.SalaryCalculationService.SalaryCalculationContext;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.Period;
import java.time.YearMonth;
import java.time.temporal.ChronoUnit;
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

    @Transactional(readOnly = true)
    public SettlementPreviewResponse previewSettlement(String empNo, Integer exitId) {
        log.info("Previewing settlement for employee: {}, exitId: {}", empNo, exitId);

        EmpExitDetail exitDetail = exitDetailRepository.findById(exitId)
                .orElseThrow(() -> new RuntimeException("Exit detail not found"));
        
        if (!exitDetail.getEmployee().getEmpNo().equals(empNo)) {
            throw new RuntimeException("Exit detail does not belong to this employee");
        }
        
        EmpMaster emp = exitDetail.getEmployee();
        LocalDate lwd = exitDetail.getLastWorkingDay();
        LocalDate doj = emp.getJobDetail() != null ? emp.getJobDetail().getDateOfJoining() : null;

        SettlementPreviewResponse response = new SettlementPreviewResponse();
        response.setEmpNo(empNo);
        response.setEmployeeName(emp.getFirstName() + (emp.getLastName() != null ? " " + emp.getLastName() : ""));
        response.setLastWorkingDay(lwd);
        response.setDateOfJoining(doj);
        
        List<String> notes = new ArrayList<>();
        
        // 1. Calculate Tenure
        int tenureYears = 0;
        int tenureMonths = 0;
        int gratuityYears = 0;
        if (doj != null && lwd != null) {
            Period p = Period.between(doj, lwd);
            tenureYears = p.getYears();
            tenureMonths = p.getMonths();
            gratuityYears = p.getYears() + (p.getMonths() > 6 ? 1 : 0);
            response.setTenureYears(tenureYears);
            response.setTenureMonths(tenureMonths);
            notes.add("Tenure: " + tenureYears + " years, " + tenureMonths + " months, " + p.getDays() + " days.");
        }

        // Fetch active salary assignment — uses the fully JOIN-FETCHed query so that
        // touching assignment.getVariables() and v.getVariable() later does NOT fire a
        // query per variable (N+1). The plain findFirstBy... would lazy-load each one.
        List<EmpSalaryAssignment> assignments = salaryAssignmentRepository
                .findActiveForPayroll(List.of(empNo), "ACTIVE");
        Optional<EmpSalaryAssignment> optAssignment = assignments.stream().findFirst();
        if (optAssignment.isEmpty()) {
            notes.add("No active salary assignment found. EL, Gratuity and Notice Period cannot be calculated accurately.");
        }

        // 2. Leave Encashment (EL)
        BigDecimal elBalance = BigDecimal.ZERO;
        BigDecimal elAmount = BigDecimal.ZERO;
        if (lwd != null) {
            // Financial year format must match DB storage: "2024-25" (not "2024-2025")
            int lwdYear = lwd.getYear();
            String financialYear = lwd.getMonthValue() >= 4
                ? lwdYear + "-" + String.valueOf(lwdYear + 1).substring(2)      // Apr-Mar: "2024-25"
                : (lwdYear - 1) + "-" + String.valueOf(lwdYear).substring(2);   // Jan-Mar: "2023-24"
                
            List<EmpLeaveBalance> balances = leaveBalanceRepository.findByEmployeeAndYearWithLeaveType(empNo, financialYear);
            for (EmpLeaveBalance bal : balances) {
                if (bal.getLeaveType().getLeaveCode() != null &&
                   (bal.getLeaveType().getLeaveCode().equalsIgnoreCase("EL") || bal.getLeaveType().getLeaveCode().equalsIgnoreCase("PL"))) {
                    // getAvailableBalance() = opening + accrued - utilized - pending - lapsed - encashed
                    // This is the correct net usable balance, not just closingBalance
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
        response.setLeaveBalance(elBalance);
        response.setLeaveEncashmentAmount(elAmount);

        // 3. Gratuity (Completed 5 years)
        BigDecimal gratuityAmount = BigDecimal.ZERO;
        if (gratuityYears >= 5 && optAssignment.isPresent()) {
            BigDecimal gratuityWageBase = BigDecimal.ZERO;
            for (SalaryAssignmentVariable v : optAssignment.get().getVariables()) {
                MasterVariable mv = v.getVariable();
                if (Boolean.TRUE.equals(mv.getGratuity()) && mv.getType() == 0) {
                    gratuityWageBase = gratuityWageBase.add(v.getCalculatedAmount() != null ? v.getCalculatedAmount() : BigDecimal.ZERO);
                }
            }
            
            if (gratuityWageBase.compareTo(BigDecimal.ZERO) > 0) {
                // Gratuity formula: (Last Drawn Salary * 15 * Years of Service) / 26
                BigDecimal maxCap = new BigDecimal("2000000");
                gratuityAmount = gratuityWageBase
                        .multiply(BigDecimal.valueOf(15))
                        .multiply(BigDecimal.valueOf(gratuityYears))
                        .divide(BigDecimal.valueOf(26), 0, RoundingMode.HALF_UP)
                        .min(maxCap);
                notes.add("Gratuity: Eligible. Base = " + gratuityWageBase + ". Formula: (Base * 15 * " + gratuityYears + ") / 26 = " + gratuityAmount);
            }
        } else if (gratuityYears > 0) {
            notes.add("Gratuity: Not eligible (less than 5 years of service).");
        }
        response.setGratuityAmount(gratuityAmount);

        // 4. Final Month Salary (Prorated)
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
            }
        }
        response.setFinalMonthSalary(finalMonthSalary);

        // Populate defaults for UI
        response.setNoticePeriodPayout(BigDecimal.ZERO);
        response.setNoticePeriodRecovery(BigDecimal.ZERO);
        response.setAssetRecovery(BigDecimal.ZERO);
        response.setOtherEarnings(BigDecimal.ZERO);
        response.setOtherDeductions(BigDecimal.ZERO);
        
        response.setCalculationNotes(String.join("\n", notes));
        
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
                .orElseThrow(() -> new RuntimeException("Exit detail not found"));
                
        if (!exitDetail.getEmployee().getEmpNo().equals(empNo)) {
            throw new RuntimeException("Exit detail does not belong to this employee");
        }
        
        EmpExitSettlement settlement = exitSettlementRepository.findByEmployee_EmpNoAndExitDetail_Id(empNo, exitId)
                .orElse(new EmpExitSettlement());
                
        if ("APPROVED".equals(settlement.getStatus()) || "PAID".equals(settlement.getStatus())) {
            throw new RuntimeException("Cannot modify an approved or paid settlement");
        }
        
        // Compute engine-derived amounts directly (not via previewSettlement) to avoid
        // re-firing the full buildContext query set (~8 queries) inside a write transaction.
        settlement.setEmployee(exitDetail.getEmployee());
        settlement.setExitDetail(exitDetail);
        settlement.setSettlementDate(LocalDate.now());
        
        applyEngineAmounts(settlement, exitDetail, empNo);
        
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
        
        if (settlement.getId() == null) {
            settlement.setCreatedBy(currentUser);
        } else {
            settlement.setUpdatedBy(currentUser);
            settlement.setUpdatedDateTime(java.time.LocalDateTime.now());
        }
        
        exitSettlementRepository.save(settlement);
    }
    
    @Transactional
    public void approveSettlement(String empNo, Integer exitId, String approver) {
        log.info("Approving settlement for employee: {}, exitId: {} by {}", empNo, exitId, approver);
        
        EmpExitSettlement settlement = exitSettlementRepository.findByEmployee_EmpNoAndExitDetail_Id(empNo, exitId)
                .orElseThrow(() -> new RuntimeException("Settlement not found for approval"));
                
        if (!"PENDING_APPROVAL".equals(settlement.getStatus()) && !"DRAFT".equals(settlement.getStatus())) {
            throw new RuntimeException("Only pending or draft settlements can be approved. Current status: " + settlement.getStatus());
        }
        
        settlement.setStatus("APPROVED");
        settlement.setApprovedBy(approver);
        settlement.setApprovedAt(java.time.LocalDateTime.now());
        
        exitSettlementRepository.save(settlement);
    }

    /**
     * Computes the system-derived settlement amounts (EL encashment, Gratuity, Final Month Salary)
     * and writes them directly onto the settlement entity.
     *
     * <p>Shared by {@link #previewSettlement} and {@link #saveSettlement} so the two never diverge
     * and {@code saveSettlement} does not need to call {@code previewSettlement} (which would
     * re-fire the full {@code buildContext} query set inside a write transaction).</p>
     */
    private void applyEngineAmounts(EmpExitSettlement settlement, EmpExitDetail exitDetail, String empNo) {
        EmpMaster emp = exitDetail.getEmployee();
        LocalDate lwd = exitDetail.getLastWorkingDay();
        LocalDate doj = emp.getJobDetail() != null ? emp.getJobDetail().getDateOfJoining() : null;

        // Tenure
        int gratuityYears = 0;
        if (doj != null && lwd != null) {
            Period p = Period.between(doj, lwd);
            gratuityYears = p.getYears() + (p.getMonths() > 6 ? 1 : 0);
        }

        // Salary assignment — fully hydrated, no N+1
        List<EmpSalaryAssignment> assignments = salaryAssignmentRepository
                .findActiveForPayroll(List.of(empNo), "ACTIVE");
        Optional<EmpSalaryAssignment> optAssignment = assignments.stream().findFirst();

        // Leave Encashment
        BigDecimal elAmount = BigDecimal.ZERO;
        if (lwd != null && optAssignment.isPresent()) {
            int lwdYear = lwd.getYear();
            String fy = lwd.getMonthValue() >= 4
                    ? lwdYear + "-" + String.valueOf(lwdYear + 1).substring(2)
                    : (lwdYear - 1) + "-" + String.valueOf(lwdYear).substring(2);
            List<EmpLeaveBalance> balances = leaveBalanceRepository.findByEmployeeAndYearWithLeaveType(empNo, fy);
            BigDecimal elBalance = BigDecimal.ZERO;
            for (EmpLeaveBalance bal : balances) {
                if (bal.getLeaveType().getLeaveCode() != null &&
                   (bal.getLeaveType().getLeaveCode().equalsIgnoreCase("EL") || bal.getLeaveType().getLeaveCode().equalsIgnoreCase("PL"))) {
                    elBalance = bal.getAvailableBalance();
                    if (elBalance == null || elBalance.signum() < 0) elBalance = BigDecimal.ZERO;
                    break;
                }
            }
            if (elBalance.signum() > 0) {
                BigDecimal elWageBase = BigDecimal.ZERO;
                for (SalaryAssignmentVariable v : optAssignment.get().getVariables()) {
                    MasterVariable mv = v.getVariable();
                    if (Boolean.TRUE.equals(mv.getEl()) && mv.getType() == 0) {
                        elWageBase = elWageBase.add(nz(v.getCalculatedAmount()));
                    }
                }
                if (elWageBase.signum() > 0) {
                    BigDecimal daily = elWageBase.divide(new BigDecimal("30"), 2, RoundingMode.HALF_UP);
                    elAmount = daily.multiply(elBalance).setScale(0, RoundingMode.HALF_UP);
                }
            }
        }
        settlement.setLeaveEncashmentAmount(elAmount);

        // Gratuity
        BigDecimal gratuityAmount = BigDecimal.ZERO;
        if (gratuityYears >= 5 && optAssignment.isPresent()) {
            BigDecimal gratuityBase = BigDecimal.ZERO;
            for (SalaryAssignmentVariable v : optAssignment.get().getVariables()) {
                MasterVariable mv = v.getVariable();
                if (Boolean.TRUE.equals(mv.getGratuity()) && mv.getType() == 0) {
                    gratuityBase = gratuityBase.add(nz(v.getCalculatedAmount()));
                }
            }
            if (gratuityBase.signum() > 0) {
                BigDecimal maxCap = new BigDecimal("2000000");
                gratuityAmount = gratuityBase
                        .multiply(BigDecimal.valueOf(15))
                        .multiply(BigDecimal.valueOf(gratuityYears))
                        .divide(BigDecimal.valueOf(26), 0, RoundingMode.HALF_UP)
                        .min(maxCap);
            }
        }
        settlement.setGratuityAmount(gratuityAmount);

        // Final Month Salary (prorated via the proven salary engine)
        BigDecimal finalMonthSalary = BigDecimal.ZERO;
        if (lwd != null) {
            try {
                YearMonth lwdMonth = YearMonth.of(lwd.getYear(), lwd.getMonthValue());
                SalaryCalculationContext ctx = salaryCalculationService.buildContext(
                        List.of(empNo), lwdMonth.toString(), lwdMonth, false);
                PayrollRunEntry entry = salaryCalculationService.computeForEmployee(
                        emp, lwdMonth.toString(), lwdMonth, null, ctx);
                if (entry != null) {
                    finalMonthSalary = entry.getNetPay();
                }
            } catch (Exception e) {
                log.warn("applyEngineAmounts: could not compute final month salary for {} — {}", empNo, e.getMessage());
            }
        }
        settlement.setFinalMonthSalary(finalMonthSalary);
    }

    private BigDecimal nz(BigDecimal val) {
        return val == null ? BigDecimal.ZERO : val;
    }
}
