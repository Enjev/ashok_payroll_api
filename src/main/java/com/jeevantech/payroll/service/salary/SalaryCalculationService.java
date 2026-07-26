package com.jeevantech.payroll.service.salary;

import com.jeevantech.payroll.dto.request.salary.SalaryCalculationRequest;
import com.jeevantech.payroll.dto.response.salary.SalaryPreviewResponse;
import com.jeevantech.payroll.entity.employee.EmpMaster;
import com.jeevantech.payroll.entity.master.BenefitsNorms;
import com.jeevantech.payroll.entity.master.MasterSalaryStructure;
import com.jeevantech.payroll.entity.salary.EmpPayslip;
import com.jeevantech.payroll.entity.salary.EmpPayslipLine;
import com.jeevantech.payroll.entity.salary.EmpSalaryAssignment;
import com.jeevantech.payroll.entity.salary.EmpAllowanceDeduction;
import com.jeevantech.payroll.entity.salary.SalaryAssignmentVariable;
import com.jeevantech.payroll.entity.tams.EmpAttendDailySummary;
import com.jeevantech.payroll.repository.employee.EmpMasterRepository;
import com.jeevantech.payroll.repository.master.BenefitsNormsRepository;
import com.jeevantech.payroll.repository.salary.EmpPayslipRepository;
import com.jeevantech.payroll.repository.salary.EmpSalaryAssignmentRepository;
import com.jeevantech.payroll.repository.salary.EmpAllowanceDeductionRepository;
import com.jeevantech.payroll.repository.tams.EmpAttendDailySummaryRepository;
import com.jeevantech.payroll.repository.tams.EmpOvertimeRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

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
    private final EmpPayslipRepository payslipRepository;

    public List<SalaryPreviewResponse> calculatePreview(SalaryCalculationRequest request) {
        List<SalaryPreviewResponse> responses = new ArrayList<>();
        YearMonth yearMonth = YearMonth.parse(request.getPayMonth(), DateTimeFormatter.ofPattern("yyyy-MM"));
        int year = yearMonth.getYear();
        int month = yearMonth.getMonthValue();
        int calendarDays = yearMonth.lengthOfMonth();

        List<BenefitsNorms> allNorms = benefitsNormsRepository.findAllActive();
        BenefitsNorms pfNorms = allNorms.stream().filter(n -> "PF".equalsIgnoreCase(n.getBenefitName())).findFirst().orElse(null);
        BenefitsNorms esiNorms = allNorms.stream().filter(n -> "ESI".equalsIgnoreCase(n.getBenefitName())).findFirst().orElse(null);

        for (String empNo : request.getEmpIds()) {
            Optional<EmpMaster> empOpt = empMasterRepository.findById(empNo);
            if (empOpt.isEmpty()) continue;
            EmpMaster emp = empOpt.get();

            // Attendance Data
            List<EmpAttendDailySummary> dailySummaries = attendDailySummaryRepository
                    .findByEmployeeAndMonth(empNo, year, month);
            
            int weekOffs = 0;
            int holidays = 0;
            BigDecimal explicitLopDays = BigDecimal.ZERO;
            List<SalaryPreviewResponse.LopDetail> lopDetails = new ArrayList<>();
            for (EmpAttendDailySummary summary : dailySummaries) {
                if ("WEEK_OFF".equalsIgnoreCase(summary.getStatus())) {
                    weekOffs++;
                    continue;
                }
                if ("HOLIDAY".equalsIgnoreCase(summary.getStatus())) {
                    holidays++;
                    continue;
                }
                if ("HALF_DAY".equalsIgnoreCase(summary.getStatus())) {
                    explicitLopDays = explicitLopDays.add(new BigDecimal("0.5"));
                    if (summary.getAttendDate() != null) {
                        lopDetails.add(SalaryPreviewResponse.LopDetail.builder()
                                .date(summary.getAttendDate().toString())
                                .reason("Half Day")
                                .build());
                    }
                } else if ("ABSENT".equalsIgnoreCase(summary.getStatus())) {
                    explicitLopDays = explicitLopDays.add(BigDecimal.ONE);
                    if (summary.getAttendDate() != null) {
                        lopDetails.add(SalaryPreviewResponse.LopDetail.builder()
                                .date(summary.getAttendDate().toString())
                                .reason("Absent")
                                .build());
                    }
                }
            }

            // Calculate employee-specific working days
            int workingDaysInMonth = calendarDays - weekOffs - holidays;
            if (workingDaysInMonth < 0) workingDaysInMonth = 0;

            // Unmarked days or missing timesheets are assumed to be paid days in standard monthly payroll
            BigDecimal paidDays = new BigDecimal(workingDaysInMonth).subtract(explicitLopDays);
            if (paidDays.compareTo(BigDecimal.ZERO) < 0) paidDays = BigDecimal.ZERO;
            BigDecimal lopDays = explicitLopDays;

            // Overtime Data
            LocalDate startDate = yearMonth.atDay(1);
            LocalDate endDate = yearMonth.atEndOfMonth();
            Integer otMinutes = overtimeRepository.sumApprovedOvertimeMinutes(empNo, startDate, endDate);
            BigDecimal overtimeHours = BigDecimal.ZERO;
            if (otMinutes != null && otMinutes > 0) {
                overtimeHours = new BigDecimal(otMinutes).divide(new BigDecimal("60"), 2, RoundingMode.HALF_UP);
            }

            // Salary Details
            Optional<EmpSalaryAssignment> assignmentOpt = salaryAssignmentRepository
                    .findFirstByEmployee_EmpNoAndEffectiveToIsNull(empNo);
            
            if (assignmentOpt.isEmpty()) continue;
            EmpSalaryAssignment assignment = assignmentOpt.get();

            BigDecimal totalGrossSetting = assignment.getBasicSalary() != null ? assignment.getBasicSalary() : BigDecimal.ZERO;
            
            BigDecimal baseBasic = BigDecimal.ZERO;
            BigDecimal baseHra = BigDecimal.ZERO;
            BigDecimal baseSpecial = BigDecimal.ZERO;
            BigDecimal otBaseAmount = BigDecimal.ZERO;
            
            if (assignment.getVariables() != null && !assignment.getVariables().isEmpty()) {
                for (SalaryAssignmentVariable v : assignment.getVariables()) {
                    if (v.getVariable() != null) {
                        String varName = v.getVariable().getVariableName();
                        if ("Basic".equalsIgnoreCase(varName)) {
                            baseBasic = baseBasic.add(v.getCalculatedAmount());
                        } else if ("HRA".equalsIgnoreCase(varName)) {
                            baseHra = baseHra.add(v.getCalculatedAmount());
                        } else if ("Special Allowance".equalsIgnoreCase(varName)) {
                            baseSpecial = baseSpecial.add(v.getCalculatedAmount());
                        }
                        
                        if (Boolean.TRUE.equals(v.getVariable().getOt())) {
                            otBaseAmount = otBaseAmount.add(v.getCalculatedAmount());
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
                        
                        if (Boolean.TRUE.equals(structure.getVariable().getOt())) {
                            otBaseAmount = otBaseAmount.add(calcValue);
                        }
                    }
                }
            }

            // Prorate logic
            BigDecimal prorationFactor = paidDays.divide(new BigDecimal(workingDaysInMonth), 4, RoundingMode.HALF_UP);
            BigDecimal calcBasic = baseBasic.multiply(prorationFactor).setScale(2, RoundingMode.HALF_UP);
            BigDecimal calcHra = baseHra.multiply(prorationFactor).setScale(2, RoundingMode.HALF_UP);
            BigDecimal calcSpecial = baseSpecial.multiply(prorationFactor).setScale(2, RoundingMode.HALF_UP);
            
            BigDecimal grossSalary = calcBasic.add(calcHra).add(calcSpecial);

            BigDecimal baseGross = baseBasic.add(baseHra).add(baseSpecial);
            
            // Overtime Pay Calculation
            BigDecimal overtimePay = BigDecimal.ZERO;
            if (overtimeHours.compareTo(BigDecimal.ZERO) > 0) {
                BigDecimal categoryWorkingHours = assignment.getSalaryCategory() != null && assignment.getSalaryCategory().getWorkingHours() != null 
                        ? assignment.getSalaryCategory().getWorkingHours() 
                        : new BigDecimal("8");
                BigDecimal standardMonthlyHours = new BigDecimal(workingDaysInMonth).multiply(categoryWorkingHours);
                if (standardMonthlyHours.compareTo(BigDecimal.ZERO) > 0) {
                    BigDecimal hourlyRate = otBaseAmount.divide(standardMonthlyHours, 2, RoundingMode.HALF_UP);
                    overtimePay = overtimeHours.multiply(hourlyRate).multiply(new BigDecimal("1.5")).setScale(2, RoundingMode.HALF_UP);
                }
            }
            grossSalary = grossSalary.add(overtimePay);
            baseGross = baseGross.add(overtimePay);
            
            // Custom Allowances & Deductions
            List<EmpAllowanceDeduction> customEntries = allowanceDeductionRepository.findByEmployee_EmpNoAndStatus(empNo, "ACTIVE");
            BigDecimal customAllowanceTotal = BigDecimal.ZERO;
            BigDecimal customDeductionTotal = BigDecimal.ZERO;

            for (EmpAllowanceDeduction entry : customEntries) {
                if (request.getPayMonth().equals(entry.getPayMonth())) {
                    if ("ALLOWANCE".equalsIgnoreCase(entry.getVariableType())) {
                        customAllowanceTotal = customAllowanceTotal.add(entry.getAmount());
                    } else if ("DEDUCTION".equalsIgnoreCase(entry.getVariableType())) {
                        customDeductionTotal = customDeductionTotal.add(entry.getAmount());
                    }
                }
            }
            
            grossSalary = grossSalary.add(customAllowanceTotal);
            
            // Deductions
            BigDecimal pfEmployee = BigDecimal.ZERO;
            BigDecimal pfEmployer = BigDecimal.ZERO;
            if (pfNorms != null && (pfNorms.getMinimumLimit() == null || baseBasic.compareTo(pfNorms.getMinimumLimit()) >= 0)) {
                BigDecimal pfBasis = calcBasic;
                if (pfNorms.getCeilingLimit() != null && pfNorms.getCeilingLimit().compareTo(BigDecimal.ZERO) > 0) {
                    BigDecimal proratedCeiling = pfNorms.getCeilingLimit().multiply(prorationFactor);
                    if (pfBasis.compareTo(proratedCeiling) > 0) {
                        pfBasis = proratedCeiling;
                    }
                }
                pfEmployee = pfBasis.multiply(pfNorms.getEmployeeContribution()).divide(new BigDecimal("100"), 2, RoundingMode.HALF_UP);
                
                BigDecimal totalEmployerPct = pfNorms.getEmployerContribution()
                        .add(pfNorms.getEmployerEPS())
                        .add(pfNorms.getEpfAdmin())
                        .add(pfNorms.getEdli())
                        .add(pfNorms.getEdliAdmin());
                pfEmployer = pfBasis.multiply(totalEmployerPct).divide(new BigDecimal("100"), 2, RoundingMode.HALF_UP);
            }

            BigDecimal esiEmployee = BigDecimal.ZERO;
            BigDecimal esiEmployer = BigDecimal.ZERO;
            if (esiNorms != null && (esiNorms.getCeilingLimit() == null || baseGross.compareTo(esiNorms.getCeilingLimit()) <= 0)) {
                esiEmployee = grossSalary.multiply(esiNorms.getEmployeeContribution()).divide(new BigDecimal("100"), 2, RoundingMode.HALF_UP);
                esiEmployer = grossSalary.multiply(esiNorms.getEmployerContribution()).divide(new BigDecimal("100"), 2, RoundingMode.HALF_UP);
            }
            
            BigDecimal totalDeductions = pfEmployee.add(esiEmployee).add(customDeductionTotal);
            BigDecimal netSalary = grossSalary.subtract(totalDeductions);
            
            // Unprorated LOP deduction representation for UI
            BigDecimal fullGross = baseBasic.add(baseHra).add(baseSpecial);
            BigDecimal lopDeductionAmount = fullGross.subtract(grossSalary);

            SalaryPreviewResponse.Breakdown breakdown = SalaryPreviewResponse.Breakdown.builder()
                    .basic(calcBasic)
                    .hra(calcHra)
                    .specialAllowance(calcSpecial)
                    .pfEmployee(pfEmployee)
                    .esiEmployee(esiEmployee)
                    .pfEmployer(pfEmployer)
                    .esiEmployer(esiEmployer)
                    .overtimePay(overtimePay)
                    .lopDeduction(lopDeductionAmount)
                    .customAllowances(customAllowanceTotal)
                    .customDeductions(customDeductionTotal)
                    .build();

            responses.add(SalaryPreviewResponse.builder()
                    .key(empNo)
                    .empNo(empNo)
                    .empName(emp.getFirstName() + " " + (emp.getLastName() != null ? emp.getLastName() : ""))
                    .department(emp.getJobDetail() != null && emp.getJobDetail().getDepartment() != null ? emp.getJobDetail().getDepartment().getLookupValue() : "N/A")
                    .totalDays(workingDaysInMonth)
                    .paidDays(paidDays)
                    .lopDays(lopDays)
                    .lopDetails(lopDetails)
                    .overtimeHours(overtimeHours)
                    .grossSalary(grossSalary)
                    .deductions(totalDeductions)
                    .netSalary(netSalary)
                    .breakdown(breakdown)
                    .build());
        }

        return responses;
    }

    @Transactional
    public void processPayroll(SalaryCalculationRequest request, String currentUser) {
        List<SalaryPreviewResponse> calculatedData = calculatePreview(request);
        
        EmpMaster currentActionUser = empMasterRepository.findById(currentUser).orElse(null);

        for (SalaryPreviewResponse preview : calculatedData) {
            EmpMaster emp = empMasterRepository.findById(preview.getEmpNo()).orElseThrow();

            Optional<EmpPayslip> existing = payslipRepository.findByEmployee_EmpNoAndPayMonth(preview.getEmpNo(), request.getPayMonth());
            if (existing.isPresent()) {
                throw new RuntimeException("Payslip already processed for employee " + preview.getEmpNo() + " for month " + request.getPayMonth());
            }

            EmpPayslip payslip = EmpPayslip.builder()
                    .employee(emp)
                    .payMonth(request.getPayMonth())
                    .workingDays(preview.getTotalDays())
                    .lopDays(preview.getLopDays())
                    .paidDays(preview.getPaidDays())
                    .grossEarnings(preview.getGrossSalary())
                    .totalDeductions(preview.getDeductions())
                    .netPay(preview.getNetSalary())
                    .pfEmployee(preview.getBreakdown().getPfEmployee())
                    .pfEmployer(preview.getBreakdown().getPfEmployer())
                    .esiEmployee(preview.getBreakdown().getEsiEmployee())
                    .esiEmployer(preview.getBreakdown().getEsiEmployer())
                    .tdsDeducted(BigDecimal.ZERO)
                    .status("PUBLISHED")
                    .generatedAt(LocalDateTime.now())
                    .publishedBy(currentActionUser)
                    .publishedAt(LocalDateTime.now())
                    .build();

            // Attach lines
            payslip.getLines().add(buildLine(payslip, "Basic", preview.getBreakdown().getBasic(), "EARNING"));
            payslip.getLines().add(buildLine(payslip, "HRA", preview.getBreakdown().getHra(), "EARNING"));
            payslip.getLines().add(buildLine(payslip, "Special Allowance", preview.getBreakdown().getSpecialAllowance(), "EARNING"));
            
            payslip.getLines().add(buildLine(payslip, "PF", preview.getBreakdown().getPfEmployee(), "DEDUCTION"));
            if (preview.getBreakdown().getEsiEmployee().compareTo(BigDecimal.ZERO) > 0) {
                payslip.getLines().add(buildLine(payslip, "ESI", preview.getBreakdown().getEsiEmployee(), "DEDUCTION"));
            }
            if (preview.getBreakdown().getOvertimePay() != null && preview.getBreakdown().getOvertimePay().compareTo(BigDecimal.ZERO) > 0) {
                payslip.getLines().add(buildLine(payslip, "Overtime Pay", preview.getBreakdown().getOvertimePay(), "EARNING"));
            }
            
            // Add Custom Allowances and Deductions Lines
            List<EmpAllowanceDeduction> customEntries = allowanceDeductionRepository.findByEmployee_EmpNoAndStatus(preview.getEmpNo(), "ACTIVE");
            for (EmpAllowanceDeduction entry : customEntries) {
                if (request.getPayMonth().equals(entry.getPayMonth())) {
                    payslip.getLines().add(buildLine(payslip, entry.getVariableName(), entry.getAmount(), entry.getVariableType()));
                    
                    // Mark as processed so it cannot be used again
                    entry.setStatus("PROCESSED");
                    allowanceDeductionRepository.save(entry);
                }
            }

            payslipRepository.save(payslip);
        }
    }

    private EmpPayslipLine buildLine(EmpPayslip payslip, String name, BigDecimal amount, String type) {
        return EmpPayslipLine.builder()
                .payslip(payslip)
                .variableName(name)
                .amount(amount)
                .lineType(type)
                .build();
    }

    public List<String> getProcessedEmployees(String payMonth) {
        return payslipRepository.findByPayMonth(payMonth)
                .stream()
                .map(p -> p.getEmployee().getEmpNo())
                .toList();
    }
}
