package com.jeevantech.payroll.service.salary;

import com.jeevantech.payroll.entity.employee.EmpMaster;
import com.jeevantech.payroll.entity.master.MasterVariable;
import com.jeevantech.payroll.entity.salary.EmpIncentiveDedn;
import com.jeevantech.payroll.exception.ResourceNotFoundException;
import com.jeevantech.payroll.repository.employee.EmpMasterRepository;
import com.jeevantech.payroll.repository.master.MasterVariableRepository;
import com.jeevantech.payroll.repository.salary.EmpIncentiveDednRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class SalaryAdjustmentService {

    private final EmpIncentiveDednRepository repository;
    private final EmpMasterRepository empMasterRepository;
    private final MasterVariableRepository variableRepository;

    @Transactional(readOnly = true)
    public Page<Map<String, Object>> list(String empNo, String payMonth, Pageable pageable) {
        Specification<EmpIncentiveDedn> spec = (root, q, cb) -> {
            var p = cb.conjunction();
            if (empNo != null && !empNo.isBlank()) {
                p = cb.and(p, cb.equal(root.join("employee").get("empNo"), empNo.trim()));
            }
            if (payMonth != null && !payMonth.isBlank()) {
                p = cb.and(p, cb.equal(root.get("payMonth"), payMonth.trim()));
            }
            return p;
        };
        return repository.findAll(spec, pageable).map(this::toMap);
    }

    @Transactional
    public Map<String, Object> create(String empNo, Integer variableId, BigDecimal amount,
                                        LocalDate effectiveDate, String payMonth, String remarks) {
        EmpMaster emp = empMasterRepository.findById(empNo)
                .orElseThrow(() -> new ResourceNotFoundException("Employee", "empNo", empNo));
        MasterVariable v = variableRepository.findById(variableId)
                .orElseThrow(() -> new ResourceNotFoundException("Variable", "id", variableId));
        EmpIncentiveDedn row = EmpIncentiveDedn.builder()
                .employee(emp)
                .variable(v)
                .amount(amount)
                .effectiveDate(effectiveDate)
                .payMonth(payMonth)
                .remarks(remarks)
                .isActive(true)
                .build();
        return toMap(repository.save(row));
    }

    @Transactional
    public Map<String, Object> update(Long id, BigDecimal amount, LocalDate effectiveDate,
                                        String payMonth, String remarks) {
        EmpIncentiveDedn row = repository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Adjustment", "id", id));
        row.setAmount(amount);
        row.setEffectiveDate(effectiveDate);
        row.setPayMonth(payMonth);
        row.setRemarks(remarks);
        return toMap(repository.save(row));
    }

    @Transactional
    public void softDelete(Long id) {
        EmpIncentiveDedn row = repository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Adjustment", "id", id));
        row.setIsActive(false);
        repository.save(row);
    }

    private Map<String, Object> toMap(EmpIncentiveDedn e) {
        Map<String, Object> m = new HashMap<>();
        m.put("id", e.getId());
        m.put("empNo", e.getEmployee().getEmpNo());
        m.put("variableId", e.getVariable().getId());
        m.put("variableName", e.getVariable().getVariableName());
        m.put("amount", e.getAmount());
        m.put("effectiveDate", e.getEffectiveDate());
        m.put("payMonth", e.getPayMonth());
        m.put("remarks", e.getRemarks());
        m.put("isActive", e.getIsActive());
        return m;
    }
}
