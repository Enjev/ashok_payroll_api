package com.jeevantech.payroll.service.salary;

import com.jeevantech.payroll.entity.employee.EmpMaster;
import com.jeevantech.payroll.entity.master.MasterVariable;
import com.jeevantech.payroll.entity.salary.EmpPayslip;
import com.jeevantech.payroll.entity.salary.EmpPayslipLine;
import com.jeevantech.payroll.exception.ResourceNotFoundException;
import com.jeevantech.payroll.repository.employee.EmpMasterRepository;
import com.jeevantech.payroll.repository.master.MasterVariableRepository;
import com.jeevantech.payroll.repository.salary.EmpPayslipRepository;
import com.jeevantech.payroll.security.SecurityUtils;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class SalaryPayslipService {

    private final com.jeevantech.payroll.service.process.PayrollPrerequisiteGuard prerequisiteGuard;
    private final EmpPayslipRepository payslipRepository;
    private final EmpMasterRepository empMasterRepository;
    private final MasterVariableRepository variableRepository;

    @Transactional(readOnly = true)
    public Page<Map<String, Object>> list(String empNo, String month, Integer branchId, Integer divisionId, Integer departmentId, Integer designationId, Integer salaryCategoryId,
                                          String gender, Integer accommodationId, Pageable pageable) {
        return payslipRepository.findFiltered(
                empNo != null && !empNo.isBlank() ? empNo.trim() : null,
                month != null && !month.isBlank() ? month.trim() : null,
                branchId,
                divisionId,
                departmentId,
                designationId,
                salaryCategoryId,
                gender != null && !gender.isBlank() ? gender.trim() : null,
                accommodationId,
                pageable
        ).map(this::toHeaderMap);
    }

    @Transactional(readOnly = true)
    public Map<String, Object> get(String empNo, String month) {
        EmpPayslip p = payslipRepository.findByEmployee_EmpNoAndPayMonthAndIsActiveTrue(empNo, month)
                .orElseThrow(() -> new ResourceNotFoundException("Payslip", "empNo,month", empNo + "/" + month));
        return toDetailMap(p);
    }

    /**
     * One employee's active payslips for a financial year (April of {@code startYear} to March of
     * the next), oldest first. The employee number is matched exactly, unlike the search in
     * {@link #list}.
     */
    @Transactional(readOnly = true)
    public List<Map<String, Object>> financialYear(String empNo, int startYear) {
        return payslipRepository.findByEmpNoAndPayMonthRange(empNo, startYear + "-04", (startYear + 1) + "-03")
                .stream()
                .map(this::toDetailMap)
                .toList();
    }

    @Transactional
    public Map<String, Object> createManual(String empNo, String payMonth, Map<String, Object> header,
                                             List<Map<String, Object>> lines) {
        EmpMaster emp = empMasterRepository.findById(empNo)
                .orElseThrow(() -> new ResourceNotFoundException("Employee", "empNo", empNo));
        prerequisiteGuard.assertNotInPayrollRun(payMonth, java.util.List.of(empNo), "payslips");
        if (payslipRepository.findByEmployee_EmpNoAndPayMonthAndIsActiveTrue(empNo, payMonth).isPresent()) {
            throw new com.jeevantech.payroll.exception.ValidationException("Payslip already exists for this month");
        }
        EmpPayslip p = EmpPayslip.builder()
                .employee(emp)
                .payMonth(payMonth)
                .workingDays(intVal(header.get("workingDays")))
                .lopDays(decimal(header.get("lopDays")))
                .paidDays(decimal(header.get("paidDays")))
                .grossEarnings(decimal(header.get("grossEarnings")))
                .totalDeductions(decimal(header.get("totalDeductions")))
                .netPay(decimal(header.get("netPay")))
                .tdsDeducted(decimal(header.get("tdsDeducted")))
                .pfEmployee(decimal(header.get("pfEmployee")))
                .pfEmployer(decimal(header.get("pfEmployer")))
                .esiEmployee(decimal(header.get("esiEmployee")))
                .esiEmployer(decimal(header.get("esiEmployer")))
                .status("DRAFT")
                .generatedAt(LocalDateTime.now())
                .build();
        p = payslipRepository.save(p);
        for (Map<String, Object> row : lines) {
            Integer varId = row.get("variableId") != null ? Integer.parseInt(row.get("variableId").toString()) : null;
            MasterVariable v = varId != null ? variableRepository.findById(varId).orElse(null) : null;
            EmpPayslipLine line = EmpPayslipLine.builder()
                    .payslip(p)
                    .variable(v)
                    .variableName((String) row.get("variableName"))
                    .lineType((String) row.get("lineType"))
                    .amount(new BigDecimal(row.get("amount").toString()))
                    .build();
            p.getLines().add(line);
        }
        p = payslipRepository.save(p);
        return toDetailMap(p);
    }

    @Transactional
    public Map<String, Object> publish(Long id) {
        EmpPayslip p = payslipRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Payslip", "id", id));
        if (Boolean.FALSE.equals(p.getIsActive())) {
            throw new com.jeevantech.payroll.exception.ValidationException(
                    "This payslip was withdrawn when its payroll run was recalled; it cannot be published.");
        }
        p.setStatus("PUBLISHED");
        p.setPublishedAt(LocalDateTime.now());
        SecurityUtils.currentEmpNo().map(empMasterRepository::getReferenceById).ifPresent(p::setPublishedBy);
        return toDetailMap(payslipRepository.save(p));
    }

    private Map<String, Object> toHeaderMap(EmpPayslip p) {
        Map<String, Object> m = new HashMap<>();
        m.put("id", p.getId());

        Map<String, Object> emp = new HashMap<>();
        if (p.getEmployee() != null) {
            emp.put("empNo", p.getEmployee().getEmpNo());
            emp.put("firstName", p.getEmployee().getFirstName());
            emp.put("lastName", p.getEmployee().getLastName());
            if (p.getEmployee().getJobDetail() != null) {
                var jd = p.getEmployee().getJobDetail();
                if (jd.getDepartment() != null) {
                    emp.put("department", jd.getDepartment().getLookupValue());
                    emp.put("departmentId", jd.getDepartment().getLookupId());
                }
                if (jd.getDesignation() != null) {
                    emp.put("designation", jd.getDesignation().getLookupValue());
                    emp.put("designationId", jd.getDesignation().getLookupId());
                }
                if (jd.getDivision() != null) {
                    emp.put("division", jd.getDivision().getLookupValue());
                    emp.put("divisionId", jd.getDivision().getLookupId());
                }
                if (jd.getBranch() != null) {
                    emp.put("branch", jd.getBranch().getBranchName());
                    emp.put("branchId", jd.getBranch().getBranchId());
                }
                if (jd.getSalaryCategory() != null) {
                    emp.put("salaryCategory", jd.getSalaryCategory().getCategoryName());
                    emp.put("salaryCategoryId", jd.getSalaryCategory().getId());
                }
            }
        }
        m.put("employee", emp);

        m.put("payMonth", p.getPayMonth());
        m.put("netPay", p.getNetPay());
        m.put("status", p.getStatus());
        return m;
    }

    private Map<String, Object> toDetailMap(EmpPayslip p) {
        Map<String, Object> m = new HashMap<>(toHeaderMap(p));
        m.put("workingDays", p.getWorkingDays());
        m.put("paidDays", p.getPaidDays());
        m.put("lopDays", p.getLopDays());
        m.put("grossEarnings", p.getGrossEarnings());
        m.put("totalDeductions", p.getTotalDeductions());
        
        m.put("lines", p.getLines().stream().map(l -> {
            Map<String, Object> row = new HashMap<>();
            row.put("variableName", l.getVariableName());
            row.put("lineType", l.getLineType());
            row.put("amount", l.getAmount());
            row.put("variableId", l.getVariable() != null ? l.getVariable().getId() : null);
            return row;
        }).toList());
        return m;
    }

    private static Integer intVal(Object o) {
        return o == null ? null : Integer.parseInt(o.toString());
    }

    private static BigDecimal decimal(Object o) {
        return o == null ? null : new BigDecimal(o.toString());
    }
}
