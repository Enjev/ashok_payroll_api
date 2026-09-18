package com.jeevantech.payroll.service.salary;

import com.jeevantech.payroll.entity.employee.EmpMaster;
import com.jeevantech.payroll.entity.salary.EmpItDeclaration;
import com.jeevantech.payroll.exception.ResourceNotFoundException;
import com.jeevantech.payroll.exception.ValidationException;
import com.jeevantech.payroll.repository.employee.EmpMasterRepository;
import com.jeevantech.payroll.repository.salary.EmpItDeclarationRepository;
import com.jeevantech.payroll.security.SecurityUtils;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Service managing Income Tax Declarations (Section 80C, 80D, HRA, Home Loan Interest, NPS, etc.).
 *
 * NOTE ON CLIENT REQUIREMENTS:
 * Income Tax Declarations are stored for employee declaration/compliance records and are NOT wired
 * to the monthly salary engine calculation (SalaryCalculationService / PayrollRunService).
 * TDS/tax computation based on declarations is handled externally/deferred as per client requirements.
 */
@Service
@RequiredArgsConstructor
public class SalaryItDeclarationService {

    private final EmpItDeclarationRepository repository;
    private final EmpMasterRepository empMasterRepository;

    @Transactional(readOnly = true)
    public Map<String, Object> get(String empNo, String fy) {
        EmpItDeclaration d = repository.findByEmployee_EmpNoAndFinancialYear(empNo, fy)
                .orElseThrow(() -> new ResourceNotFoundException("IT declaration", "empNo,fy", empNo + "/" + fy));
        return toMap(d);
    }

    @Transactional(readOnly = true)
    public List<Map<String, Object>> listAll(String fy) {
        return repository.findByFinancialYear(fy).stream()
                .map(this::toMap)
                .collect(Collectors.toList());
    }

    @Transactional
    public Map<String, Object> createOrGetDraft(String empNo, String fy) {
        return repository.findByEmployee_EmpNoAndFinancialYear(empNo, fy)
                .map(this::toMap)
                .orElseGet(() -> {
                    EmpMaster emp = empMasterRepository.findById(empNo)
                            .orElseThrow(() -> new ResourceNotFoundException("Employee", "empNo", empNo));
                    EmpItDeclaration d = EmpItDeclaration.builder()
                            .employee(emp)
                            .financialYear(fy)
                            .section80c(BigDecimal.ZERO)
                            .section80d(BigDecimal.ZERO)
                            .hraRentMonthly(BigDecimal.ZERO)
                            .homeLoanInterest(BigDecimal.ZERO)
                            .nps80ccd(BigDecimal.ZERO)
                            .otherDeductions(BigDecimal.ZERO)
                            .status("DRAFT")
                            .build();
                    return toMap(repository.save(d));
                });
    }

    @Transactional
    public Map<String, Object> update(Long id, Map<String, Object> body) {
        EmpItDeclaration d = repository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("IT declaration", "id", id));
        if (!"DRAFT".equals(d.getStatus())) {
            throw new ValidationException("Only DRAFT declarations can be updated");
        }
        if (body.containsKey("section80c")) {
            d.setSection80c(new BigDecimal(body.get("section80c").toString()));
        }
        if (body.containsKey("section80cDetail")) {
            @SuppressWarnings("unchecked")
            Map<String, Object> detail = (Map<String, Object>) body.get("section80cDetail");
            d.setSection80cDetail(detail);
        }
        if (body.containsKey("section80d")) {
            d.setSection80d(new BigDecimal(body.get("section80d").toString()));
        }
        if (body.containsKey("hraRentMonthly")) {
            d.setHraRentMonthly(new BigDecimal(body.get("hraRentMonthly").toString()));
        }
        if (body.containsKey("landlordPan")) {
            d.setLandlordPan((String) body.get("landlordPan"));
        }
        if (body.containsKey("homeLoanInterest")) {
            d.setHomeLoanInterest(new BigDecimal(body.get("homeLoanInterest").toString()));
        }
        if (body.containsKey("nps80ccd")) {
            d.setNps80ccd(new BigDecimal(body.get("nps80ccd").toString()));
        }
        if (body.containsKey("otherDeductions")) {
            d.setOtherDeductions(new BigDecimal(body.get("otherDeductions").toString()));
        }
        BigDecimal total = BigDecimal.ZERO
                .add(nullToZero(d.getSection80c()))
                .add(nullToZero(d.getSection80d()))
                .add(nullToZero(d.getHraRentMonthly()).multiply(BigDecimal.valueOf(12)))
                .add(nullToZero(d.getHomeLoanInterest()))
                .add(nullToZero(d.getNps80ccd()))
                .add(nullToZero(d.getOtherDeductions()));
        d.setTotalDeclared(total);
        return toMap(repository.save(d));
    }

    @Transactional
    public Map<String, Object> submit(Long id) {
        EmpItDeclaration d = repository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("IT declaration", "id", id));
        d.setStatus("SUBMITTED");
        d.setSubmittedAt(LocalDateTime.now());
        return toMap(repository.save(d));
    }

    @Transactional
    public Map<String, Object> approve(Long id) {
        EmpItDeclaration d = repository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("IT declaration", "id", id));
        d.setStatus("APPROVED");
        SecurityUtils.currentEmpNo().map(empMasterRepository::getReferenceById).ifPresent(d::setApprovedBy);
        d.setApprovedAt(LocalDateTime.now());
        return toMap(repository.save(d));
    }

    @Transactional
    public Map<String, Object> reject(Long id, String remarks) {
        EmpItDeclaration d = repository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("IT declaration", "id", id));
        d.setStatus("REJECTED");
        d.setRejectionRemarks(remarks);
        return toMap(repository.save(d));
    }

    private static BigDecimal nullToZero(BigDecimal b) {
        return b == null ? BigDecimal.ZERO : b;
    }

    private Map<String, Object> toMap(EmpItDeclaration d) {
        Map<String, Object> m = new HashMap<>();
        m.put("id", d.getId());
        m.put("empNo", d.getEmployee().getEmpNo());
        String firstName = d.getEmployee().getFirstName() != null ? d.getEmployee().getFirstName() : "";
        String lastName = d.getEmployee().getLastName() != null ? d.getEmployee().getLastName() : "";
        m.put("empName", (firstName + " " + lastName).trim());
        m.put("financialYear", d.getFinancialYear());
        m.put("section80c", d.getSection80c());
        m.put("section80cDetail", d.getSection80cDetail());
        m.put("section80d", d.getSection80d());
        m.put("hraRentMonthly", d.getHraRentMonthly());
        m.put("landlordPan", d.getLandlordPan());
        m.put("homeLoanInterest", d.getHomeLoanInterest());
        m.put("nps80ccd", d.getNps80ccd());
        m.put("otherDeductions", d.getOtherDeductions());
        m.put("totalDeclared", d.getTotalDeclared());
        m.put("status", d.getStatus());
        return m;
    }
}
