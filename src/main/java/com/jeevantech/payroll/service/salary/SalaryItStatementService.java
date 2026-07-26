package com.jeevantech.payroll.service.salary;

import com.jeevantech.payroll.entity.salary.EmpItDeclaration;
import com.jeevantech.payroll.exception.ResourceNotFoundException;
import com.jeevantech.payroll.repository.salary.EmpItDeclarationRepository;
import com.jeevantech.payroll.util.IndianFinancialYear;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashMap;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class SalaryItStatementService {

    private final EmpItDeclarationRepository declarationRepository;

    @Transactional(readOnly = true)
    public Map<String, Object> statement(String empNo, String fy) {
        IndianFinancialYear.validateFormat(fy);
        EmpItDeclaration d = declarationRepository.findByEmployee_EmpNoAndFinancialYear(empNo, fy)
                .orElseThrow(() -> new ResourceNotFoundException("IT declaration", "empNo,fy", empNo + "/" + fy));
        Map<String, Object> m = new HashMap<>();
        m.put("empNo", empNo);
        m.put("financialYear", fy);
        m.put("declarationStatus", d.getStatus());
        m.put("totalDeclared", d.getTotalDeclared());
        m.put("note", "Tax computation and Form 16 generation are deferred (see SALARY_IMPLEMENTATION.md §11).");
        return m;
    }
}
