package com.jeevantech.payroll.service.salary;

import com.jeevantech.payroll.entity.salary.EmpPayslip;
import com.jeevantech.payroll.repository.salary.EmpPayslipRepository;
import com.jeevantech.payroll.util.IndianFinancialYear;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class SalaryYtdService {

    private final EmpPayslipRepository payslipRepository;

    @Transactional(readOnly = true)
    public Map<String, Object> ytdForEmployee(String empNo, String fy) {
        IndianFinancialYear.validateFormat(fy);
        String from = IndianFinancialYear.firstPayMonth(fy);
        String to = IndianFinancialYear.lastPayMonth(fy);
        List<EmpPayslip> slips = payslipRepository.findByEmpNoAndPayMonthRange(empNo, from, to);
        BigDecimal gross = BigDecimal.ZERO;
        BigDecimal ded = BigDecimal.ZERO;
        BigDecimal net = BigDecimal.ZERO;
        BigDecimal pf = BigDecimal.ZERO;
        for (EmpPayslip p : slips) {
            if (p.getGrossEarnings() != null) {
                gross = gross.add(p.getGrossEarnings());
            }
            if (p.getTotalDeductions() != null) {
                ded = ded.add(p.getTotalDeductions());
            }
            if (p.getNetPay() != null) {
                net = net.add(p.getNetPay());
            }
            if (p.getPfEmployee() != null) {
                pf = pf.add(p.getPfEmployee());
            }
        }
        Map<String, Object> m = new HashMap<>();
        m.put("empNo", empNo);
        m.put("financialYear", fy);
        m.put("grossYtd", gross);
        m.put("deductionsYtd", ded);
        m.put("netYtd", net);
        m.put("pfEmployeeYtd", pf);
        m.put("payslipCount", slips.size());
        return m;
    }

    @Transactional(readOnly = true)
    public Map<String, Object> pfYtd(String empNo, String fy) {
        Map<String, Object> base = ytdForEmployee(empNo, fy);
        return Map.of(
                "empNo", empNo,
                "financialYear", fy,
                "pfEmployeeYtd", base.get("pfEmployeeYtd"));
    }
}
