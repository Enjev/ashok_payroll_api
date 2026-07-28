package com.jeevantech.payroll.service.payroll;

import com.jeevantech.payroll.entity.employee.EmpMaster;
import com.jeevantech.payroll.entity.salary.EmpPayslip;
import com.jeevantech.payroll.entity.salary.EmpPayslipLine;
import com.jeevantech.payroll.entity.tams.EmpAttendMonthlySummary;
import com.jeevantech.payroll.repository.employee.EmpMasterRepository;
import com.jeevantech.payroll.repository.salary.EmpPayslipRepository;
import com.jeevantech.payroll.entity.master.MasterSalaryStructure;
import com.jeevantech.payroll.entity.salary.EmpSalaryAssignment;
import com.jeevantech.payroll.entity.salary.SalaryAssignmentVariable;
import com.jeevantech.payroll.repository.salary.EmpSalaryAssignmentRepository;
import com.jeevantech.payroll.repository.tams.EmpAttendMonthlySummaryRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

/**
 * Creates draft {@link EmpPayslip} rows from consolidated monthly attendance.
 */
@Service
@RequiredArgsConstructor
public class PayrollAutomationService {

    private final EmpAttendMonthlySummaryRepository monthlySummaryRepository;
    private final EmpPayslipRepository payslipRepository;
    private final EmpMasterRepository empMasterRepository;
    private final EmpSalaryAssignmentRepository salaryAssignmentRepository;

    /**
     * For each monthly summary for the calendar month, create a DRAFT payslip if none exists for payMonth yyyy-MM.
     *
     * @return number of payslips created
     */
    @Transactional
    public int generateDraftPayslipsForMonth(int year, int month) {
        String payMonth = String.format("%04d-%02d", year, month);
        List<EmpAttendMonthlySummary> summaries = monthlySummaryRepository.findBySummaryYearAndSummaryMonth(year, month);
        int created = 0;
        for (EmpAttendMonthlySummary m : summaries) {
            String empNo = m.getEmployee().getEmpNo();
            if (payslipRepository.findByEmployee_EmpNoAndPayMonth(empNo, payMonth).isPresent()) {
                continue;
            }
            EmpMaster emp = empMasterRepository.findByEmpNoWithJobDetail(empNo).orElse(null);
            if (emp == null || emp.getJobDetail() == null) {
                continue;
            }
            Optional<EmpSalaryAssignment> assignmentOpt = salaryAssignmentRepository.findFirstByEmployee_EmpNoAndStatusAndEffectiveToIsNull(empNo, "ACTIVE");
            if (assignmentOpt.isEmpty()) {
                continue;
            }
            EmpSalaryAssignment assignment = assignmentOpt.get();
            BigDecimal baseGross = BigDecimal.ZERO;
            BigDecimal totalGrossSetting = assignment.getBasicSalary() != null ? assignment.getBasicSalary() : BigDecimal.ZERO;

            if (assignment.getVariables() != null && !assignment.getVariables().isEmpty()) {
                for (SalaryAssignmentVariable v : assignment.getVariables()) {
                    if (v.getVariable() != null && v.getVariable().getType() != null && v.getVariable().getType() == 0) {
                        baseGross = baseGross.add(v.getCalculatedAmount());
                    }
                }
            } else if (assignment.getSalaryCategory() != null && assignment.getSalaryCategory().getSalaryStructures() != null) {
                for (MasterSalaryStructure structure : assignment.getSalaryCategory().getSalaryStructures()) {
                    if (structure.getVariable() != null && structure.getVariable().getType() != null && structure.getVariable().getType() == 0) {
                        BigDecimal calcValue = structure.getValue();
                        if ("PERCENTAGE".equalsIgnoreCase(structure.getValueType())) {
                            calcValue = totalGrossSetting.multiply(structure.getValue()).divide(new BigDecimal("100"), 2, RoundingMode.HALF_UP);
                        }
                        baseGross = baseGross.add(calcValue);
                    }
                }
            }

            int wd = m.getTotalWorkingDays() != null && m.getTotalWorkingDays() > 0 ? m.getTotalWorkingDays() : 22;
            BigDecimal lop = Optional.ofNullable(m.getLopDays()).orElse(BigDecimal.ZERO);
            BigDecimal paid = BigDecimal.valueOf(wd).subtract(lop);
            if (paid.compareTo(BigDecimal.ZERO) < 0) {
                paid = BigDecimal.ZERO;
            }
            BigDecimal gross = wd > 0
                    ? baseGross.multiply(paid).divide(BigDecimal.valueOf(wd), 2, RoundingMode.HALF_UP)
                    : baseGross;

            EmpPayslip payslip = EmpPayslip.builder()
                    .employee(emp)
                    .payMonth(payMonth)
                    .workingDays(wd)
                    .lopDays(lop)
                    .paidDays(paid)
                    .grossEarnings(gross)
                    .totalDeductions(BigDecimal.ZERO)
                    .netPay(gross)
                    .status("DRAFT")
                    .generatedAt(LocalDateTime.now())
                    .build();

            EmpPayslipLine line = EmpPayslipLine.builder()
                    .payslip(payslip)
                    .variableName("BASIC")
                    .lineType("EARNING")
                    .amount(gross)
                    .build();
            payslip.getLines().add(line);
            payslipRepository.save(payslip);
            created++;
        }
        return created;
    }
}
