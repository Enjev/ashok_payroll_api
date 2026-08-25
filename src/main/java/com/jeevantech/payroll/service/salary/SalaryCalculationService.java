package com.jeevantech.payroll.service.salary;

import com.jeevantech.payroll.dto.request.salary.SalaryCalculationRequest;
import com.jeevantech.payroll.dto.response.salary.SalaryPreviewResponse;
import com.jeevantech.payroll.entity.employee.EmpExitDetail;
import com.jeevantech.payroll.entity.employee.EmpMaster;
import com.jeevantech.payroll.entity.master.BenefitsNorms;
import com.jeevantech.payroll.entity.master.MasterSalaryStructure;
import com.jeevantech.payroll.entity.salary.EmpAllowanceDeduction;
import com.jeevantech.payroll.entity.salary.EmpSalaryAssignment;
import com.jeevantech.payroll.entity.salary.PayrollRun;
import com.jeevantech.payroll.entity.salary.PayrollRunEntry;
import com.jeevantech.payroll.entity.salary.PayrollRunEntryLine;
import com.jeevantech.payroll.entity.salary.SalaryAssignmentVariable;
import com.jeevantech.payroll.entity.tams.EmpAttendDailySummary;
import com.jeevantech.payroll.entity.tams.EmpAttendMonthlySummary;
import com.jeevantech.payroll.entity.master.MasterAttendanceReward;
import com.jeevantech.payroll.entity.master.MasterRateMultiplier;
import com.jeevantech.payroll.repository.employee.EmpExitDetailRepository;
import com.jeevantech.payroll.repository.employee.EmpMasterRepository;
import com.jeevantech.payroll.repository.master.BenefitsNormsRepository;
import com.jeevantech.payroll.repository.salary.EmpAllowanceDeductionRepository;
import com.jeevantech.payroll.repository.salary.EmpSalaryAssignmentRepository;
import com.jeevantech.payroll.repository.master.MasterAttendanceRewardRepository;
import com.jeevantech.payroll.repository.master.MasterRateMultiplierRepository;
import com.jeevantech.payroll.repository.tams.EmpAttendDailySummaryRepository;
import com.jeevantech.payroll.repository.tams.EmpOvertimeRepository;
import com.jeevantech.payroll.service.attendance.MonthlyAttendanceConsolidationService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * Core Salary Calculation Engine.
 *
 * NOTE ON CLIENT REQUIREMENTS / BUSINESS SCOPE:
 * As per explicit client requirements, the following modules are intentionally NOT wired
 * into this salary engine calculation:
 *  - TDS (Tax Deducted at Source) / Income Tax calculation: Handled externally / deferred.
 *  - Loan Management (EmpLoan / Repayments / EMI recovery): Managed independently and not auto-deducted in payroll.
 *  - POI (Proof of Investment): Upload & verification only; not evaluated for tax rebate in salary runs.
 *  - IT Declaration (Income Tax 80C/80D/HRA): Captured for records; not plugged into salary deduction engine.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SalaryCalculationService {

    private final EmpMasterRepository empMasterRepository;
    private final EmpAttendDailySummaryRepository attendDailySummaryRepository;
    private final EmpOvertimeRepository overtimeRepository;
    private final EmpSalaryAssignmentRepository salaryAssignmentRepository;
    private final EmpAllowanceDeductionRepository allowanceDeductionRepository;
    private final BenefitsNormsRepository benefitsNormsRepository;
    private final EmpExitDetailRepository exitDetailRepository;
    private final MasterRateMultiplierRepository masterRateMultiplierRepository;
    private final MasterAttendanceRewardRepository masterAttendanceRewardRepository;

    // Lazy to avoid a potential circular dependency via the ApplicationContext chain.
    @Lazy
    private final MonthlyAttendanceConsolidationService consolidationService;

    public static class SalaryCalculationContext {
        public Map<String, List<EmpExitDetail>>         exitDetailsByEmp       = new HashMap<>();
        /** Populated only in preview/fallback mode — empty for production payroll runs. */
        public Map<String, List<EmpAttendDailySummary>> dailySummariesByEmp    = new HashMap<>();
        /** Populated for production runs from the finalized EmpAttendMonthlySummary. */
        public Map<String, EmpAttendMonthlySummary>     monthlyAttendanceByEmp = new HashMap<>();
        public Map<String, Integer>                     otMinutesByEmp         = new HashMap<>();
        public Map<String, EmpSalaryAssignment>         activeAssignmentByEmp  = new HashMap<>();
        public Map<String, List<EmpAllowanceDeduction>> customDeductionsByEmp  = new HashMap<>();
        public Map<String, BigDecimal>                  activeRateMultipliers  = new HashMap<>();
        public List<MasterAttendanceReward>             activeAttendanceRewards = new ArrayList<>();
        /** If true, attendance was sourced from daily records (preview/mid-month). */
        public boolean isPreviewMode = false;
    }

    public SalaryCalculationContext buildContext(List<String> empNos, String payMonth, YearMonth yearMonth) {
        SalaryCalculationContext ctx = new SalaryCalculationContext();
        if (empNos == null || empNos.isEmpty()) return ctx;

        LocalDate startDate = yearMonth.atDay(1);
        LocalDate endDate = yearMonth.atEndOfMonth();
        int year = yearMonth.getYear();
        int month = yearMonth.getMonthValue();

        // 1. Exit Details
        List<EmpExitDetail> exits = exitDetailRepository.findByEmployeeEmpNoInAndStatus(empNos, "APPROVED");
        ctx.exitDetailsByEmp = exits.stream().collect(Collectors.groupingBy(e -> e.getEmployee().getEmpNo()));

        // 2. Monthly Attendance (FINALIZED) — single round-trip with JOIN FETCH.
        //    Falls back to daily records if any employee is not yet finalized (preview path).
        try {
            ctx.monthlyAttendanceByEmp = consolidationService
                    .getMonthlyAttendanceSummaryForPayroll(empNos, year, month);
        } catch (com.jeevantech.payroll.exception.ValidationException ex) {
            // Partial finalization — fall back to raw daily records for the missing employees.
            log.warn("buildContext: falling back to daily records for some employees — {}", ex.getMessage());
            ctx.isPreviewMode = true;
            List<EmpAttendDailySummary> daily = attendDailySummaryRepository.findByEmployeeInAndMonth(empNos, year, month);
            ctx.dailySummariesByEmp = daily.stream().collect(Collectors.groupingBy(e -> e.getEmployee().getEmpNo()));
        }

        // 3. Overtime
        List<Object[]> otData = overtimeRepository.sumApprovedOvertimeMinutesByEmpNos(empNos, startDate, endDate);
        for (Object[] row : otData) {
            ctx.otMinutesByEmp.put((String) row[0], ((Number) row[1]).intValue());
        }

        // 4. Salary Assignments
        List<EmpSalaryAssignment> assignments = salaryAssignmentRepository.findByEmployee_EmpNoInAndStatusAndEffectiveToIsNull(empNos, "ACTIVE");
        for (EmpSalaryAssignment a : assignments) {
            ctx.activeAssignmentByEmp.put(a.getEmployee().getEmpNo(), a);
        }

        // 5. Custom Deductions
        List<EmpAllowanceDeduction> deductions = allowanceDeductionRepository.findByEmployee_EmpNoInAndStatus(empNos, "ACTIVE");
        ctx.customDeductionsByEmp = deductions.stream().collect(Collectors.groupingBy(e -> e.getEmployee().getEmpNo()));

        // 6. Rate Multipliers & Attendance Rewards
        List<MasterRateMultiplier> multipliers = masterRateMultiplierRepository.findByStatus(1);
        for (MasterRateMultiplier m : multipliers) {
            try {
                if (m.getSalaryCategory() != null && m.getMultiplier() != null) {
                    ctx.activeRateMultipliers.put(m.getSalaryCategory(), new BigDecimal(m.getMultiplier()));
                }
            } catch (Exception e) {
                log.warn("Failed to parse multiplier for category {}: {}", m.getSalaryCategory(), m.getMultiplier());
            }
        }
        ctx.activeAttendanceRewards = masterAttendanceRewardRepository.findByStatus(1);

        // NOTE (Client Requirements):
        // TDS, Loan Repayments (EmpLoan), POI (Proof of Investment), and IT Declarations (EmpItDeclaration)
        // are intentionally NOT loaded or connected to the salary calculation context as per client requirements.

        return ctx;
    }

    /**
     * Used by the UI for real-time preview (does not persist anything)
     */
    @Transactional(readOnly = true)
    public List<SalaryPreviewResponse> calculatePreview(SalaryCalculationRequest request) {
        List<SalaryPreviewResponse> responses = new ArrayList<>();
        YearMonth yearMonth = YearMonth.parse(request.getPayMonth(), DateTimeFormatter.ofPattern("yyyy-MM"));

        List<BenefitsNorms> allNorms = benefitsNormsRepository.findAllActive();
        BenefitsNorms pfNorms = allNorms.stream().filter(n -> "PF".equalsIgnoreCase(n.getBenefitName())).findFirst().orElse(null);
        BenefitsNorms esiNorms = allNorms.stream().filter(n -> "ESI".equalsIgnoreCase(n.getBenefitName())).findFirst().orElse(null);

        SalaryCalculationContext ctx = buildContext(request.getEmpIds(), request.getPayMonth(), yearMonth);

        for (String empNo : request.getEmpIds()) {
            Optional<EmpMaster> empOpt = empMasterRepository.findById(empNo);
            if (empOpt.isEmpty()) continue;

            // Server-side guard: skip terminated/inactive employees even if the
            // frontend's employee list is stale (e.g. cached page or direct API call).
            EmpMaster emp = empOpt.get();
            if (!"ACTIVE".equals(emp.getStatus())) {
                log.warn("calculatePreview: skipping employee {} — status is '{}', not ACTIVE",
                        empNo, emp.getStatus());
                continue;
            }

            PayrollRunEntry entry = computeForEmployee(emp, request.getPayMonth(), yearMonth, pfNorms, esiNorms, null, ctx);
            if (entry != null) {
                responses.add(mapToPreviewResponse(entry));
            }
        }
        return responses;
    }

    /**
     * Pure stateless calculation method that returns a staging PayrollRunEntry.
     * Can be linked to a PayrollRun if provided.
     */
    public PayrollRunEntry computeForEmployee(EmpMaster emp, String payMonth, YearMonth yearMonth, 
                                            BenefitsNorms pfNorms, BenefitsNorms esiNorms, PayrollRun run,
                                            SalaryCalculationContext ctx) {
        
        String empNo = emp.getEmpNo();
        int year = yearMonth.getYear();
        int month = yearMonth.getMonthValue();
        int calendarDays = yearMonth.lengthOfMonth();

        LocalDate doj = emp.getJobDetail() != null ? emp.getJobDetail().getDateOfJoining() : null;
        LocalDate startDate = yearMonth.atDay(1);
        LocalDate endDate = yearMonth.atEndOfMonth();
        
        if (doj != null && doj.isAfter(startDate)) {
            startDate = doj;
        }

        List<EmpExitDetail> exitDetails = (ctx != null) 
            ? ctx.exitDetailsByEmp.getOrDefault(empNo, new ArrayList<>())
            : exitDetailRepository.findByEmployeeEmpNoAndStatus(empNo, "APPROVED");
        if (!exitDetails.isEmpty()) {
            LocalDate exitDate = exitDetails.get(0).getLastWorkingDay();
            if (exitDate != null && exitDate.isBefore(endDate)) {
                endDate = exitDate;
            }
        }
        
        int maxCalendarDays = calendarDays;
        if (startDate.isAfter(endDate) || startDate.isAfter(yearMonth.atEndOfMonth()) || endDate.isBefore(yearMonth.atDay(1))) {
            maxCalendarDays = 0;
        } else if (startDate.isAfter(yearMonth.atDay(1)) || endDate.isBefore(yearMonth.atEndOfMonth())) {
            maxCalendarDays = (int) java.time.temporal.ChronoUnit.DAYS.between(startDate, endDate) + 1;
        }

        // ── Attendance Data ──────────────────────────────────────────────────────
        // Production path: read from the pre-built finalized monthly summary (O(1) map lookup).
        // Preview/fallback path: re-aggregate from daily records when monthly is not yet finalized.

        int workingDaysInMonth;
        BigDecimal lopDays;
        BigDecimal paidDays;
        List<SalaryPreviewResponse.LopDetail> lopDetails = new ArrayList<>();

        boolean useMonthly = ctx != null && ctx.monthlyAttendanceByEmp.containsKey(empNo);

        if (useMonthly) {
            // ── Fast path: single map lookup, no iteration ──
            EmpAttendMonthlySummary monthly = ctx.monthlyAttendanceByEmp.get(empNo);
            workingDaysInMonth = monthly.getTotalWorkingDays() != null ? monthly.getTotalWorkingDays() : 0;
            lopDays            = monthly.getLopDays()          != null ? monthly.getLopDays()          : BigDecimal.ZERO;
            paidDays           = new BigDecimal(workingDaysInMonth).subtract(lopDays);
            if (paidDays.compareTo(BigDecimal.ZERO) < 0) paidDays = BigDecimal.ZERO;

        } else {
            // ── Fallback / preview: aggregate from daily records ──
            List<EmpAttendDailySummary> dailySummaries = (ctx != null)
                    ? ctx.dailySummariesByEmp.getOrDefault(empNo, new ArrayList<>())
                    : attendDailySummaryRepository.findByEmployeeAndMonth(empNo, year, month);

            int weekOffs = 0;
            int holidays = 0;
            BigDecimal explicitLopDays = BigDecimal.ZERO;

            for (EmpAttendDailySummary summary : dailySummaries) {
                if (summary.getAttendDate() != null && summary.getAttendDate().isBefore(startDate)) continue;
                if ("WEEK_OFF".equalsIgnoreCase(summary.getStatus()))  { weekOffs++; continue; }
                if ("HOLIDAY".equalsIgnoreCase(summary.getStatus()))   { holidays++; continue; }
                if ("HALF_DAY".equalsIgnoreCase(summary.getStatus())) {
                    explicitLopDays = explicitLopDays.add(new BigDecimal("0.5"));
                    if (summary.getAttendDate() != null)
                        lopDetails.add(SalaryPreviewResponse.LopDetail.builder().date(summary.getAttendDate().toString()).reason("Half Day").build());
                } else if ("ABSENT".equalsIgnoreCase(summary.getStatus())) {
                    explicitLopDays = explicitLopDays.add(BigDecimal.ONE);
                    if (summary.getAttendDate() != null)
                        lopDetails.add(SalaryPreviewResponse.LopDetail.builder().date(summary.getAttendDate().toString()).reason("Absent").build());
                }
            }

            workingDaysInMonth = Math.max(maxCalendarDays - weekOffs - holidays, 0);
            lopDays  = explicitLopDays;
            paidDays = new BigDecimal(workingDaysInMonth).subtract(lopDays);
            if (paidDays.compareTo(BigDecimal.ZERO) < 0) paidDays = BigDecimal.ZERO;
        }

        // Overtime Data
        Integer otMinutes = (ctx != null)
            ? ctx.otMinutesByEmp.get(empNo)
            : overtimeRepository.sumApprovedOvertimeMinutes(empNo, startDate, endDate);
        BigDecimal overtimeHours = BigDecimal.ZERO;
        if (otMinutes != null && otMinutes > 0) {
            overtimeHours = new BigDecimal(otMinutes).divide(new BigDecimal("60"), 2, RoundingMode.HALF_UP);
        }

        // Salary Details
        EmpSalaryAssignment assignment = null;
        if (ctx != null) {
            assignment = ctx.activeAssignmentByEmp.get(empNo);
        } else {
            Optional<EmpSalaryAssignment> assignmentOpt = salaryAssignmentRepository
                    .findFirstByEmployee_EmpNoAndStatusAndEffectiveToIsNull(empNo, "ACTIVE");
            if (assignmentOpt.isPresent()) assignment = assignmentOpt.get();
        }
        
        if (assignment == null) return null;

        BigDecimal totalGrossSetting = assignment.getBasicSalary() != null ? assignment.getBasicSalary() : BigDecimal.ZERO;
        
        BigDecimal baseBasic = BigDecimal.ZERO;
        BigDecimal baseHra = BigDecimal.ZERO;
        BigDecimal baseSpecial = BigDecimal.ZERO;
        BigDecimal otBaseAmount = BigDecimal.ZERO;
        
        BigDecimal baseGross = BigDecimal.ZERO;
        java.util.Map<String, BigDecimal> dynamicEarningsMap = new java.util.HashMap<>();
        
        if (assignment.getVariables() != null && !assignment.getVariables().isEmpty()) {
            for (SalaryAssignmentVariable v : assignment.getVariables()) {
                if (v.getVariable() != null) {
                    String varName = v.getVariable().getVariableName();
                    BigDecimal calcValue = v.getCalculatedAmount();
                    
                    if ("Basic".equalsIgnoreCase(varName)) {
                        baseBasic = baseBasic.add(calcValue);
                    } else if ("HRA".equalsIgnoreCase(varName)) {
                        baseHra = baseHra.add(calcValue);
                    } else if ("Special Allowance".equalsIgnoreCase(varName)) {
                        baseSpecial = baseSpecial.add(calcValue);
                    }
                    
                    if (v.getVariable().getType() != null && v.getVariable().getType() == 0) {
                        baseGross = baseGross.add(calcValue);
                        dynamicEarningsMap.put(varName, calcValue);
                        if (Boolean.TRUE.equals(v.getVariable().getOt())) {
                            otBaseAmount = otBaseAmount.add(calcValue);
                        }
                    }
                }
            }
        } else if (assignment.getSalaryCategory() != null && assignment.getSalaryCategory().getSalaryStructures() != null) {
            for (MasterSalaryStructure structure : assignment.getSalaryCategory().getSalaryStructures()) {
                if (structure.getVariable() != null) {
                    String varName = structure.getVariable().getVariableName();
                    BigDecimal calcValue = structure.getValue();
                    if ("PERCENTAGE".equalsIgnoreCase(structure.getValueType())) {
                        calcValue = totalGrossSetting.multiply(structure.getValue()).divide(new BigDecimal("100"), 2, RoundingMode.HALF_UP);
                    }
                    
                    if ("Basic".equalsIgnoreCase(varName)) {
                        baseBasic = baseBasic.add(calcValue);
                    } else if ("HRA".equalsIgnoreCase(varName)) {
                        baseHra = baseHra.add(calcValue);
                    } else if ("Special Allowance".equalsIgnoreCase(varName)) {
                        baseSpecial = baseSpecial.add(calcValue);
                    }
                    
                    if (structure.getVariable().getType() != null && structure.getVariable().getType() == 0) {
                        baseGross = baseGross.add(calcValue);
                        dynamicEarningsMap.put(varName, calcValue);
                        if (Boolean.TRUE.equals(structure.getVariable().getOt())) {
                            otBaseAmount = otBaseAmount.add(calcValue);
                        }
                    }
                }
            }
        }

        // prorationFactor: keep 6dp of precision so subsequent multiplications
        // don't accumulate error. Only round at the final line-item level.
        BigDecimal prorationFactor = workingDaysInMonth > 0
                ? paidDays.divide(new BigDecimal(workingDaysInMonth), 6, RoundingMode.HALF_UP)
                : BigDecimal.ZERO;

        java.util.Map<String, BigDecimal> proratedDynamicEarnings = new java.util.HashMap<>();
        for (java.util.Map.Entry<String, BigDecimal> dEntry : dynamicEarningsMap.entrySet()) {
            // Multiply at full precision; DO NOT round here yet.
            proratedDynamicEarnings.put(dEntry.getKey(),
                    dEntry.getValue().multiply(prorationFactor));
        }

        // Gross: full-precision multiply
        BigDecimal grossSalary = baseGross.multiply(prorationFactor);
        
        BigDecimal overtimePay = BigDecimal.ZERO;
        if (overtimeHours.compareTo(BigDecimal.ZERO) > 0) {
            String catName = assignment.getSalaryCategory() != null ? assignment.getSalaryCategory().getCategoryName() : null;
            BigDecimal multiplier = catName != null && ctx != null ? ctx.activeRateMultipliers.get(catName) : null;
            
            // Only calculate overtime if the salary category has a configured multiplier
            if (multiplier != null) {
                BigDecimal categoryWorkingHours = assignment.getSalaryCategory() != null && assignment.getSalaryCategory().getWorkingHours() != null 
                        ? assignment.getSalaryCategory().getWorkingHours() 
                        : new BigDecimal("8");
                BigDecimal standardMonthlyHours = new BigDecimal(workingDaysInMonth).multiply(categoryWorkingHours);
                if (standardMonthlyHours.compareTo(BigDecimal.ZERO) > 0) {
                    // Keep intermediate rate at high precision
                    BigDecimal hourlyRate = otBaseAmount.divide(standardMonthlyHours, 6, RoundingMode.HALF_UP);
                    overtimePay = overtimeHours.multiply(hourlyRate).multiply(multiplier);
                }
            }
        }
        grossSalary = grossSalary.add(overtimePay);
        baseGross = baseGross.add(overtimePay);
        
        List<EmpAllowanceDeduction> customEntries = allowanceDeductionRepository.findByEmployee_EmpNoAndStatus(empNo, "ACTIVE");
        BigDecimal customAllowanceTotal = BigDecimal.ZERO;
        BigDecimal customDeductionTotal = BigDecimal.ZERO;

        for (EmpAllowanceDeduction cEntry : customEntries) {
            if (payMonth.equals(cEntry.getPayMonth())) {
                if ("ALLOWANCE".equalsIgnoreCase(cEntry.getVariableType())) {
                    customAllowanceTotal = customAllowanceTotal.add(cEntry.getAmount());
                } else if ("DEDUCTION".equalsIgnoreCase(cEntry.getVariableType())) {
                    customDeductionTotal = customDeductionTotal.add(cEntry.getAmount());
                }
            }
        }
        grossSalary = grossSalary.add(customAllowanceTotal);
        
        // 7. Attendance Reward
        BigDecimal attendanceRewardAmount = BigDecimal.ZERO;
        MasterAttendanceReward appliedReward = null;
        if (ctx != null && ctx.activeAttendanceRewards != null) {
            for (MasterAttendanceReward reward : ctx.activeAttendanceRewards) {
                // Use lopDays (the canonical variable, in scope for both monthly and daily paths)
                if (lopDays.compareTo(reward.getMinLeaves()) >= 0 &&
                    lopDays.compareTo(reward.getMaxLeaves()) <= 0) {
                    if (appliedReward == null || reward.getRewardAmount().compareTo(appliedReward.getRewardAmount()) > 0) {
                        appliedReward = reward;
                    }
                }
            }
        }
        if (appliedReward != null) {
            attendanceRewardAmount = appliedReward.getRewardAmount();
            grossSalary = grossSalary.add(attendanceRewardAmount);
        }
        
        BigDecimal pfEmployee = BigDecimal.ZERO;
        BigDecimal pfEmployer = BigDecimal.ZERO;
        if (pfNorms != null && (pfNorms.getMinimumLimit() == null || baseBasic.compareTo(pfNorms.getMinimumLimit()) >= 0)) {
            // PF basis: use full-precision proration, cap at ceiling, then round once at contribution level
            BigDecimal pfBasis = baseBasic.multiply(prorationFactor);
            if (pfNorms.getCeilingLimit() != null && pfNorms.getCeilingLimit().compareTo(BigDecimal.ZERO) > 0) {
                BigDecimal proratedCeiling = pfNorms.getCeilingLimit().multiply(prorationFactor);
                if (pfBasis.compareTo(proratedCeiling) > 0) {
                    pfBasis = proratedCeiling;
                }
            }
            pfEmployee = pfBasis.multiply(pfNorms.getEmployeeContribution())
                    .divide(new BigDecimal("100"), 6, RoundingMode.HALF_UP);

            BigDecimal totalEmployerPct = pfNorms.getEmployerContribution()
                    .add(pfNorms.getEmployerEPS())
                    .add(pfNorms.getEpfAdmin())
                    .add(pfNorms.getEdli())
                    .add(pfNorms.getEdliAdmin());
            pfEmployer = pfBasis.multiply(totalEmployerPct)
                    .divide(new BigDecimal("100"), 6, RoundingMode.HALF_UP);
        }

        BigDecimal esiEmployee = BigDecimal.ZERO;
        BigDecimal esiEmployer = BigDecimal.ZERO;
        if (esiNorms != null && (esiNorms.getCeilingLimit() == null || baseGross.compareTo(esiNorms.getCeilingLimit()) <= 0)) {
            esiEmployee = grossSalary.multiply(esiNorms.getEmployeeContribution()).divide(new BigDecimal("100"), 6, RoundingMode.HALF_UP);
            esiEmployer = grossSalary.multiply(esiNorms.getEmployerContribution()).divide(new BigDecimal("100"), 6, RoundingMode.HALF_UP);
        }
        
        BigDecimal totalDeductions = pfEmployee.add(esiEmployee).add(customDeductionTotal);

        // NOTE (Client Requirements):
        // 1. TDS (Tax Deducted at Source): Not deducted here (defaults to 0.00). Tax calculation is not wired to this salary engine.
        // 2. Loan Repayments / EMI: Not auto-deducted here. EmpLoan repayments are managed independently.
        // 3. POI & IT Declarations: Do not adjust tax or deduction components in this engine.
        BigDecimal netSalary = grossSalary.subtract(totalDeductions);

        // Round everything at the final step before persisting
        grossSalary = grossSalary.setScale(2, RoundingMode.HALF_UP);
        totalDeductions = totalDeductions.setScale(2, RoundingMode.HALF_UP);
        netSalary = netSalary.setScale(2, RoundingMode.HALF_UP);
        pfEmployee = pfEmployee.setScale(2, RoundingMode.HALF_UP);
        pfEmployer = pfEmployer.setScale(2, RoundingMode.HALF_UP);
        esiEmployee = esiEmployee.setScale(2, RoundingMode.HALF_UP);
        esiEmployer = esiEmployer.setScale(2, RoundingMode.HALF_UP);
        overtimePay = overtimePay.setScale(2, RoundingMode.HALF_UP);

        // Build Staging Entry
        PayrollRunEntry entry = PayrollRunEntry.builder()
                .payrollRun(run)
                .employee(emp)
                .workingDays(workingDaysInMonth)
                .lopDays(lopDays)
                .paidDays(paidDays)
                .grossEarnings(grossSalary)
                .totalDeductions(totalDeductions)
                .netPay(netSalary)
                .tdsDeducted(BigDecimal.ZERO) // Per client requirements: TDS is not wired to the salary calculation engine
                .pfEmployee(pfEmployee)
                .pfEmployer(pfEmployer)
                .esiEmployee(esiEmployee)
                .esiEmployer(esiEmployer)
                .status("COMPUTED")
                .build();

        // Attach Lines
        for (java.util.Map.Entry<String, BigDecimal> e : proratedDynamicEarnings.entrySet()) {
            entry.getLines().add(buildLine(entry, e.getKey(), e.getValue().setScale(2, RoundingMode.HALF_UP), "EARNING"));
        }
        entry.getLines().add(buildLine(entry, "PF", pfEmployee, "DEDUCTION"));
        if (esiEmployee.compareTo(BigDecimal.ZERO) > 0) {
            entry.getLines().add(buildLine(entry, "ESI", esiEmployee, "DEDUCTION"));
        }
        if (overtimePay.compareTo(BigDecimal.ZERO) > 0) {
            entry.getLines().add(buildLine(entry, "Overtime Pay", overtimePay, "EARNING"));
        }
        for (EmpAllowanceDeduction cEntry : customEntries) {
            if (payMonth.equals(cEntry.getPayMonth())) {
                entry.getLines().add(buildLine(entry, cEntry.getVariableName(), cEntry.getAmount(), cEntry.getVariableType()));
            }
        }
        if (attendanceRewardAmount.compareTo(BigDecimal.ZERO) > 0) {
            entry.getLines().add(buildLine(entry, "Attendance Reward", attendanceRewardAmount, "EARNING"));
        }
        
        return entry;
    }

    private PayrollRunEntryLine buildLine(PayrollRunEntry entry, String name, BigDecimal amount, String type) {
        return PayrollRunEntryLine.builder()
                .payrollRunEntry(entry)
                .variableName(name)
                .amount(amount)
                .lineType(type)
                .build();
    }

    private SalaryPreviewResponse mapToPreviewResponse(PayrollRunEntry entry) {
        BigDecimal customAllowances = BigDecimal.ZERO;
        BigDecimal customDeductions = BigDecimal.ZERO;
        BigDecimal overtimePay = BigDecimal.ZERO;
        java.util.Map<String, BigDecimal> dynEarnings = new java.util.HashMap<>();
        
        for(PayrollRunEntryLine line : entry.getLines()) {
            if ("Overtime Pay".equals(line.getVariableName())) {
                overtimePay = line.getAmount();
            } else if ("EARNING".equals(line.getLineType())) {
                if (!"Overtime Pay".equals(line.getVariableName())) {
                    dynEarnings.put(line.getVariableName(), line.getAmount());
                }
            } else if ("DEDUCTION".equals(line.getLineType()) && !"PF".equals(line.getVariableName()) && !"ESI".equals(line.getVariableName())) {
                customDeductions = customDeductions.add(line.getAmount());
            }
        }
        
        // This is an estimation for preview compatibility.
        BigDecimal basic = dynEarnings.getOrDefault("Basic", BigDecimal.ZERO);
        BigDecimal hra = dynEarnings.getOrDefault("HRA", BigDecimal.ZERO);
        BigDecimal special = dynEarnings.getOrDefault("Special Allowance", BigDecimal.ZERO);

        SalaryPreviewResponse.Breakdown breakdown = SalaryPreviewResponse.Breakdown.builder()
                .basic(basic)
                .hra(hra)
                .specialAllowance(special)
                .pfEmployee(entry.getPfEmployee())
                .pfEmployer(entry.getPfEmployer())
                .esiEmployee(entry.getEsiEmployee())
                .esiEmployer(entry.getEsiEmployer())
                .overtimePay(overtimePay)
                .customAllowances(customAllowances) // Note: Need a better way to distinguish custom vs static in line type if strictly needed
                .customDeductions(customDeductions)
                .dynamicEarnings(dynEarnings)
                .build();

        return SalaryPreviewResponse.builder()
                .key(entry.getEmployee().getEmpNo())
                .empNo(entry.getEmployee().getEmpNo())
                .empName(entry.getEmployee().getFirstName() + " " + (entry.getEmployee().getLastName() != null ? entry.getEmployee().getLastName() : ""))
                .department(entry.getEmployee().getJobDetail() != null && entry.getEmployee().getJobDetail().getDepartment() != null ? entry.getEmployee().getJobDetail().getDepartment().getLookupValue() : "N/A")
                .totalDays(entry.getWorkingDays())
                .paidDays(entry.getPaidDays())
                .lopDays(entry.getLopDays())
                .grossSalary(entry.getGrossEarnings())
                .deductions(entry.getTotalDeductions())
                .netSalary(entry.getNetPay())
                .breakdown(breakdown)
                .build();
    }
}
