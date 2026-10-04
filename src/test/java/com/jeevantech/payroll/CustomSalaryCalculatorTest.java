package com.jeevantech.payroll;

import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import com.jeevantech.payroll.entity.employee.EmpMaster;
import com.jeevantech.payroll.entity.master.BenefitsNorms;
import com.jeevantech.payroll.entity.salary.EmpAllowanceDeduction;
import com.jeevantech.payroll.entity.salary.EmpSalaryAssignment;
import com.jeevantech.payroll.entity.salary.PayrollRunEntry;
import com.jeevantech.payroll.entity.salary.PayrollRunEntryLine;
import com.jeevantech.payroll.entity.salary.SalaryAssignmentVariable;
import com.jeevantech.payroll.entity.tams.EmpAttendDailySummary;
import com.jeevantech.payroll.entity.master.MasterSalaryStructure;
import com.jeevantech.payroll.repository.employee.EmpMasterRepository;
import com.jeevantech.payroll.repository.master.BenefitsNormsRepository;
import com.jeevantech.payroll.repository.salary.EmpAllowanceDeductionRepository;
import com.jeevantech.payroll.repository.salary.EmpSalaryAssignmentRepository;
import com.jeevantech.payroll.repository.tams.EmpAttendDailySummaryRepository;
import com.jeevantech.payroll.repository.tams.EmpOvertimeRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.PageRequest;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.Optional;

import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

// Manual investigation harness, not a unit test: needs a populated database. Gated on the
// same variable as the other database-backed tests so a plain `mvn test` stays green.
@EnabledIfEnvironmentVariable(named = "SPRING_DATASOURCE_PASSWORD", matches = ".+",
        disabledReason = "needs a populated database; set SPRING_DATASOURCE_* to run")
@SpringBootTest
@ActiveProfiles("dev")
public class CustomSalaryCalculatorTest {

    @Autowired
    private EmpMasterRepository empMasterRepository;
    @Autowired
    private EmpAttendDailySummaryRepository attendDailySummaryRepository;
    @Autowired
    private EmpOvertimeRepository overtimeRepository;
    @Autowired
    private EmpSalaryAssignmentRepository salaryAssignmentRepository;
    @Autowired
    private EmpAllowanceDeductionRepository allowanceDeductionRepository;
    @Autowired
    private BenefitsNormsRepository benefitsNormsRepository;

    @Test
    @Transactional
    public void calculateSalaryForFirst10Employees() {
        System.out.println("==========================================================================");
        System.out.println("Starting Custom Salary Calculation for Aug 1 - Aug 20, 2026");
        System.out.println("==========================================================================");

        List<EmpMaster> employees = empMasterRepository.findByStatus("ACTIVE", PageRequest.of(0, 10)).getContent();

        YearMonth yearMonth = YearMonth.of(2026, 8);
        LocalDate startDate = LocalDate.of(2026, 8, 1);
        LocalDate endDate = LocalDate.of(2026, 8, 20); // CUSTOM END DATE FOR THIS TEST
        int maxCalendarDays = 20; 

        List<BenefitsNorms> allNorms = benefitsNormsRepository.findAllActive();
        BenefitsNorms pfNorms = allNorms.stream().filter(n -> "PF".equalsIgnoreCase(n.getBenefitName())).findFirst().orElse(null);
        BenefitsNorms esiNorms = allNorms.stream().filter(n -> "ESI".equalsIgnoreCase(n.getBenefitName())).findFirst().orElse(null);

        for (EmpMaster emp : employees) {
            String empNo = emp.getEmpNo();
            System.out.println("Processing Employee: " + empNo + " - " + emp.getFirstName());

            // Attendance Data (Only up to 20th)
            List<EmpAttendDailySummary> dailySummaries = attendDailySummaryRepository.findByEmployeeAndMonth(empNo, 2026, 8);
            
            int weekOffs = 0;
            int holidays = 0;
            BigDecimal explicitLopDays = BigDecimal.ZERO;
            
            for (EmpAttendDailySummary summary : dailySummaries) {
                if (summary.getAttendDate() != null && (summary.getAttendDate().isBefore(startDate) || summary.getAttendDate().isAfter(endDate))) {
                    continue;
                }
                if ("WEEK_OFF".equalsIgnoreCase(summary.getStatus())) {
                    weekOffs++;
                } else if ("HOLIDAY".equalsIgnoreCase(summary.getStatus())) {
                    holidays++;
                } else if ("HALF_DAY".equalsIgnoreCase(summary.getStatus()) || "HALF_DAY_LEAVE".equalsIgnoreCase(summary.getStatus())) {
                    explicitLopDays = explicitLopDays.add(new BigDecimal("0.5"));
                } else if ("ABSENT".equalsIgnoreCase(summary.getStatus())) {
                    explicitLopDays = explicitLopDays.add(BigDecimal.ONE);
                }
            }

            int workingDaysInPeriod = maxCalendarDays - weekOffs - holidays;
            if (workingDaysInPeriod < 0) workingDaysInPeriod = 0;

            BigDecimal paidDays = new BigDecimal(workingDaysInPeriod).subtract(explicitLopDays);
            if (paidDays.compareTo(BigDecimal.ZERO) < 0) paidDays = BigDecimal.ZERO;

            // Salary Details
            Optional<EmpSalaryAssignment> assignmentOpt = salaryAssignmentRepository.findFirstByEmployee_EmpNoAndStatusAndEffectiveToIsNull(empNo, "ACTIVE");
            if (assignmentOpt.isEmpty()) {
                System.out.println("  -> No active salary assignment found.");
                continue;
            }
            EmpSalaryAssignment assignment = assignmentOpt.get();

            BigDecimal baseBasic = BigDecimal.ZERO;
            BigDecimal baseGross = BigDecimal.ZERO;
            BigDecimal totalGrossSetting = assignment.getBasicSalary() != null ? assignment.getBasicSalary() : BigDecimal.ZERO;
            
            if (assignment.getVariables() != null && !assignment.getVariables().isEmpty()) {
                for (SalaryAssignmentVariable v : assignment.getVariables()) {
                    if (v.getVariable() != null) {
                        BigDecimal calcValue = v.getCalculatedAmount();
                        if ("Basic".equalsIgnoreCase(v.getVariable().getVariableName())) baseBasic = baseBasic.add(calcValue);
                        if (v.getVariable().getType() != null && v.getVariable().getType() == 0) baseGross = baseGross.add(calcValue);
                    }
                }
            } else if (assignment.getSalaryCategory() != null && assignment.getSalaryCategory().getSalaryStructures() != null) {
                for (MasterSalaryStructure structure : assignment.getSalaryCategory().getSalaryStructures()) {
                    if (structure.getVariable() != null) {
                        BigDecimal calcValue = structure.getValue();
                        if ("PERCENTAGE".equalsIgnoreCase(structure.getValueType())) {
                            calcValue = totalGrossSetting.multiply(structure.getValue()).divide(new BigDecimal("100"), 2, RoundingMode.HALF_UP);
                        }
                        if ("Basic".equalsIgnoreCase(structure.getVariable().getVariableName())) baseBasic = baseBasic.add(calcValue);
                        if (structure.getVariable().getType() != null && structure.getVariable().getType() == 0) baseGross = baseGross.add(calcValue);
                    }
                }
            }

            BigDecimal prorationFactor = workingDaysInPeriod > 0
                    ? paidDays.divide(new BigDecimal(workingDaysInPeriod), 6, RoundingMode.HALF_UP)
                    : BigDecimal.ZERO;

            BigDecimal grossSalary = baseGross.multiply(prorationFactor);

            // Custom Deductions/Allowances
            List<EmpAllowanceDeduction> customEntries = allowanceDeductionRepository.findByEmployee_EmpNoAndStatus(empNo, "ACTIVE");
            BigDecimal customAllowanceTotal = BigDecimal.ZERO;
            BigDecimal customDeductionTotal = BigDecimal.ZERO;

            for (EmpAllowanceDeduction cEntry : customEntries) {
                if ("2026-08".equals(cEntry.getPayMonth())) {
                    if ("ALLOWANCE".equalsIgnoreCase(cEntry.getVariableType())) customAllowanceTotal = customAllowanceTotal.add(cEntry.getAmount());
                    else if ("DEDUCTION".equalsIgnoreCase(cEntry.getVariableType())) customDeductionTotal = customDeductionTotal.add(cEntry.getAmount());
                }
            }
            grossSalary = grossSalary.add(customAllowanceTotal);

            // PF / ESI
            BigDecimal pfEmployee = BigDecimal.ZERO;
            if (pfNorms != null && (pfNorms.getMinimumLimit() == null || baseBasic.compareTo(pfNorms.getMinimumLimit()) >= 0)) {
                BigDecimal pfBasis = baseBasic.multiply(prorationFactor);
                if (pfNorms.getCeilingLimit() != null && pfNorms.getCeilingLimit().compareTo(BigDecimal.ZERO) > 0) {
                    BigDecimal proratedCeiling = pfNorms.getCeilingLimit().multiply(prorationFactor);
                    if (pfBasis.compareTo(proratedCeiling) > 0) pfBasis = proratedCeiling;
                }
                pfEmployee = pfBasis.multiply(pfNorms.getEmployeeContribution()).divide(new BigDecimal("100"), 6, RoundingMode.HALF_UP);
            }

            BigDecimal esiEmployee = BigDecimal.ZERO;
            if (esiNorms != null && (esiNorms.getCeilingLimit() == null || baseGross.compareTo(esiNorms.getCeilingLimit()) <= 0)) {
                esiEmployee = grossSalary.multiply(esiNorms.getEmployeeContribution()).divide(new BigDecimal("100"), 6, RoundingMode.HALF_UP);
            }

            BigDecimal totalDeductions = pfEmployee.add(esiEmployee).add(customDeductionTotal);
            BigDecimal netSalary = grossSalary.subtract(totalDeductions);

            grossSalary = grossSalary.setScale(2, RoundingMode.HALF_UP);
            totalDeductions = totalDeductions.setScale(2, RoundingMode.HALF_UP);
            netSalary = netSalary.setScale(2, RoundingMode.HALF_UP);

            System.out.println("  -> Period (Aug 1-20): " + maxCalendarDays + " days. " +
                               "WeekOffs: " + weekOffs + ", Holidays: " + holidays + ", LOP: " + explicitLopDays);
            System.out.println("  -> Working Days: " + workingDaysInPeriod + ", Paid Days: " + paidDays);
            System.out.println("  -> Gross Salary: ₹" + grossSalary);
            System.out.println("  -> Total Deductions: ₹" + totalDeductions + " (PF: " + pfEmployee.setScale(2, RoundingMode.HALF_UP) + ", ESI: " + esiEmployee.setScale(2, RoundingMode.HALF_UP) + ")");
            System.out.println("  -> NET SALARY: ₹" + netSalary);
            System.out.println("--------------------------------------------------------------------------");
        }
    }
}
