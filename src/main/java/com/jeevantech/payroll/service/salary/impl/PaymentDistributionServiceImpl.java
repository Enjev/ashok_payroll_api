package com.jeevantech.payroll.service.salary.impl;

import com.jeevantech.payroll.dto.response.PagedResponse;
import com.jeevantech.payroll.dto.salary.distribution.PaymentDistributionFilterRequest;
import com.jeevantech.payroll.dto.salary.distribution.PaymentDistributionItemDTO;
import com.jeevantech.payroll.dto.salary.distribution.PaymentDistributionSaveRequest;
import com.jeevantech.payroll.dto.salary.distribution.PaymentDistributionStatusUpdateRequest;
import com.jeevantech.payroll.entity.employee.EmpMaster;
import com.jeevantech.payroll.entity.salary.PaymentDistribution;
import com.jeevantech.payroll.repository.employee.EmpExitSettlementRepository;
import com.jeevantech.payroll.repository.employee.EmpMasterRepository;
import com.jeevantech.payroll.repository.salary.EmpBonusCalculationRepository;
import com.jeevantech.payroll.repository.salary.PaymentDistributionRepository;
import com.jeevantech.payroll.repository.salary.PayrollRunEntryRepository;
import com.jeevantech.payroll.repository.salary.PayrollRunRepository;
import com.jeevantech.payroll.repository.tams.EmpEarnedLeaveCalculationRepository;
import com.jeevantech.payroll.service.salary.PaymentDistributionService;
import jakarta.annotation.PostConstruct;
import jakarta.persistence.criteria.Predicate;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.*;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Slf4j
public class PaymentDistributionServiceImpl implements PaymentDistributionService {

    private final JdbcTemplate jdbcTemplate;
    private final PaymentDistributionRepository paymentDistributionRepository;
    private final EmpMasterRepository empMasterRepository;
    private final PayrollRunRepository payrollRunRepository;
    private final PayrollRunEntryRepository payrollRunEntryRepository;
    private final EmpEarnedLeaveCalculationRepository earnedLeaveCalculationRepository;
    private final EmpBonusCalculationRepository bonusCalculationRepository;
    private final EmpExitSettlementRepository exitSettlementRepository;

    @Override
    @Transactional(readOnly = true)
    public List<String> getAvailablePeriods(String earningsType) {
        String type = earningsType != null ? earningsType.trim().toUpperCase() : "ALL";
        LinkedHashSet<String> periods = new LinkedHashSet<>();

        if ("SALARY".equals(type) || "ALL".equals(type)) {
            try {
                List<String> salaryMonths = payrollRunRepository.findDistinctPayMonths();
                if (salaryMonths != null && !salaryMonths.isEmpty()) {
                    periods.addAll(salaryMonths);
                }
            } catch (Exception e) {
                log.warn("Failed to fetch distinct pay months: {}", e.getMessage());
            }
        }

        if ("EL".equals(type) || "BONUS".equals(type) || "ALL".equals(type)) {
            try {
                List<Integer> elYears = earnedLeaveCalculationRepository.findDistinctCalculationYears();
                if (elYears != null) {
                    for (Integer y : elYears) {
                        periods.add(String.valueOf(y));
                    }
                }
            } catch (Exception e) {
                log.warn("Failed to fetch distinct EL years: {}", e.getMessage());
            }

            try {
                List<Integer> bonusYears = bonusCalculationRepository.findDistinctCalculationYears();
                if (bonusYears != null) {
                    for (Integer y : bonusYears) {
                        periods.add(String.valueOf(y));
                    }
                }
            } catch (Exception e) {
                log.warn("Failed to fetch distinct Bonus years: {}", e.getMessage());
            }
        }

        if ("SETTLEMENT".equals(type) || "ALL".equals(type)) {
            try {
                List<String> settlementPeriods = jdbcTemplate.query(
                    "SELECT DISTINCT TO_CHAR(settlement_date, 'YYYY-MM') AS p FROM emp_exit_settlement WHERE settlement_date IS NOT NULL ORDER BY p DESC",
                    (rs, rowNum) -> rs.getString("p")
                );
                if (settlementPeriods != null && !settlementPeriods.isEmpty()) {
                    periods.addAll(settlementPeriods);
                }
            } catch (Exception e) {
                log.warn("Failed to fetch distinct Settlement periods: {}", e.getMessage());
            }
        }

        if (periods.isEmpty()) {
            YearMonth current = YearMonth.now();
            for (int i = 0; i < 6; i++) {
                periods.add(current.minusMonths(i).toString());
            }
            int curYear = current.getYear();
            for (int i = 0; i <= 3; i++) {
                periods.add(String.valueOf(curYear - i));
            }
        }

        return new ArrayList<>(periods);
    }

    @Override
    @Transactional(readOnly = true)
    public List<PaymentDistributionItemDTO> getPendingCandidates(PaymentDistributionFilterRequest filter) {
        if (filter.getEarningsType() == null || filter.getEarningsType().trim().isEmpty()) {
            return Collections.emptyList();
        }

        String type = filter.getEarningsType().trim().toUpperCase();
        String period = filter.getEarningPeriod() != null ? filter.getEarningPeriod().trim() : "";

        boolean fetchSalary = "SALARY".equals(type) || "ALL".equals(type);
        boolean fetchEL = "EL".equals(type) || "ALL".equals(type);
        boolean fetchBonus = "BONUS".equals(type) || "ALL".equals(type);
        boolean fetchSettlement = "SETTLEMENT".equals(type) || "ALL".equals(type);

        List<PaymentDistributionItemDTO> results = new ArrayList<>();
        LocalDate defaultPaidDate = filter.getPaidDate() != null ? filter.getPaidDate() : LocalDate.now();

        // 1. Fetch Salary Candidates (Fast Native Query)
        if (fetchSalary) {
            String salaryMonth = period;
            if (salaryMonth.isEmpty() || salaryMonth.length() == 4) {
                List<String> distinctMonths = payrollRunRepository.findDistinctPayMonths();
                if (distinctMonths != null && !distinctMonths.isEmpty()) {
                    if (salaryMonth.length() == 4) {
                        final String y = salaryMonth;
                        salaryMonth = distinctMonths.stream()
                                .filter(m -> m.startsWith(y))
                                .findFirst()
                                .orElse(distinctMonths.get(0));
                    } else {
                        salaryMonth = distinctMonths.get(0);
                    }
                }
            }

            if (!salaryMonth.isEmpty()) {
                StringBuilder sql = new StringBuilder();
                sql.append("SELECT ")
                   .append("  e.emp_no, ")
                   .append("  e.emp_name, ")
                   .append("  sc.category_name AS salary_category, ")
                   .append("  sc.id AS salary_category_id, ")
                   .append("  'SALARY' AS earnings_type, ")
                   .append("  pr.pay_month AS earning_period, ")
                   .append("  COALESCE(pre.net_pay, 0) AS paid_amount, ")
                   .append("  bd.ac_no AS bank_ac_no, ")
                   .append("  bd.ifsc_code AS ifsc_code, ")
                   .append("  mb.bank_name AS bank_name, ")
                   .append("  br.branch_name AS branch_name, ")
                   .append("  br.branch_id AS branch_id, ")
                   .append("  div.lookup_value AS division_name, ")
                   .append("  div.lookup_id AS division_id, ")
                   .append("  dept.lookup_value AS department_name, ")
                   .append("  dept.lookup_id AS department_id ")
                   .append("FROM payroll_run_entry pre ")
                   .append("JOIN payroll_run pr ON pre.run_id = pr.id ")
                   .append("JOIN emp_master e ON pre.emp_no = e.emp_no ")
                   .append("LEFT JOIN emp_job_detail jd ON e.emp_no = jd.emp_no ")
                   .append("LEFT JOIN master_branch br ON jd.branch_id = br.branch_id ")
                   .append("LEFT JOIN master_common_lookup div ON jd.division_fk = div.lookup_id ")
                   .append("LEFT JOIN master_common_lookup dept ON jd.department_fk = dept.lookup_id ")
                   .append("LEFT JOIN master_salary_category sc ON jd.salary_category_fk = sc.id ")
                   .append("LEFT JOIN emp_bank_detail bd ON e.emp_no = bd.emp_no AND bd.is_primary = true ")
                   .append("LEFT JOIN master_bank mb ON bd.bank_id = mb.bank_id ")
                   .append("WHERE pr.pay_month = ? AND pr.is_active = true ")
                   .append("  AND NOT EXISTS ( ")
                   .append("    SELECT 1 FROM payment_distribution pd ")
                   .append("    WHERE pd.emp_no = e.emp_no AND pd.earnings_type = 'SALARY' AND pd.earning_period = pr.pay_month ")
                   .append("  ) ");

                List<Object> params = new ArrayList<>();
                params.add(salaryMonth);

                appendFilterClauses(sql, params, filter);
                sql.append("ORDER BY e.emp_no ASC");

                try {
                    List<PaymentDistributionItemDTO> salaryRows = jdbcTemplate.query(sql.toString(), params.toArray(), createRowMapper(defaultPaidDate));
                    results.addAll(salaryRows);
                } catch (Exception e) {
                    log.error("Failed to fetch salary candidates: {}", e.getMessage(), e);
                }
            }
        }

        // 2. Fetch EL Candidates (Fast Native Query)
        if (fetchEL) {
            int elYear = extractYear(period);
            StringBuilder sql = new StringBuilder();
            sql.append("SELECT ")
               .append("  e.emp_no, ")
               .append("  e.emp_name, ")
               .append("  sc.category_name AS salary_category, ")
               .append("  sc.id AS salary_category_id, ")
               .append("  'EL' AS earnings_type, ")
               .append("  CAST(el.calculation_year AS VARCHAR) AS earning_period, ")
               .append("  CASE WHEN COALESCE(el.el_paid_amount, 0) > 0 THEN el.el_paid_amount ELSE ROUND(COALESCE(el.el_balance_days, el.el_days, 0) * COALESCE(el.salary_rate, 0), 2) END AS paid_amount, ")
               .append("  bd.ac_no AS bank_ac_no, ")
               .append("  bd.ifsc_code AS ifsc_code, ")
               .append("  mb.bank_name AS bank_name, ")
               .append("  br.branch_name AS branch_name, ")
               .append("  br.branch_id AS branch_id, ")
               .append("  div.lookup_value AS division_name, ")
               .append("  div.lookup_id AS division_id, ")
               .append("  dept.lookup_value AS department_name, ")
               .append("  dept.lookup_id AS department_id ")
               .append("FROM emp_earned_leave_calculation el ")
               .append("JOIN emp_master e ON el.emp_no = e.emp_no ")
               .append("LEFT JOIN emp_job_detail jd ON e.emp_no = jd.emp_no ")
               .append("LEFT JOIN master_branch br ON jd.branch_id = br.branch_id ")
               .append("LEFT JOIN master_common_lookup div ON jd.division_fk = div.lookup_id ")
               .append("LEFT JOIN master_common_lookup dept ON jd.department_fk = dept.lookup_id ")
               .append("LEFT JOIN master_salary_category sc ON jd.salary_category_fk = sc.id ")
               .append("LEFT JOIN emp_bank_detail bd ON e.emp_no = bd.emp_no AND bd.is_primary = true ")
               .append("LEFT JOIN master_bank mb ON bd.bank_id = mb.bank_id ")
               .append("WHERE el.calculation_year = ? ")
               .append("  AND NOT EXISTS ( ")
               .append("    SELECT 1 FROM payment_distribution pd ")
               .append("    WHERE pd.emp_no = e.emp_no AND pd.earnings_type = 'EL' AND pd.earning_period = CAST(el.calculation_year AS VARCHAR) ")
               .append("  ) ");

            List<Object> params = new ArrayList<>();
            params.add(elYear);

            appendFilterClauses(sql, params, filter);
            sql.append("ORDER BY e.emp_no ASC");

            try {
                List<PaymentDistributionItemDTO> elRows = jdbcTemplate.query(sql.toString(), params.toArray(), createRowMapper(defaultPaidDate));
                results.addAll(elRows);
            } catch (Exception e) {
                log.error("Failed to fetch EL candidates: {}", e.getMessage(), e);
            }
        }

        // 3. Fetch Bonus Candidates (Fast Native Query)
        if (fetchBonus) {
            int bonusYear = extractYear(period);
            StringBuilder sql = new StringBuilder();
            sql.append("SELECT ")
               .append("  e.emp_no, ")
               .append("  e.emp_name, ")
               .append("  sc.category_name AS salary_category, ")
               .append("  sc.id AS salary_category_id, ")
               .append("  'BONUS' AS earnings_type, ")
               .append("  CAST(b.calculation_year AS VARCHAR) AS earning_period, ")
               .append("  CASE WHEN (COALESCE(b.bonus_amount, 0) + COALESCE(b.ex_gratia_amount, 0)) > 0 THEN (COALESCE(b.bonus_amount, 0) + COALESCE(b.ex_gratia_amount, 0)) ELSE COALESCE(b.paid_amount, 0) END AS paid_amount, ")
               .append("  bd.ac_no AS bank_ac_no, ")
               .append("  bd.ifsc_code AS ifsc_code, ")
               .append("  mb.bank_name AS bank_name, ")
               .append("  br.branch_name AS branch_name, ")
               .append("  br.branch_id AS branch_id, ")
               .append("  div.lookup_value AS division_name, ")
               .append("  div.lookup_id AS division_id, ")
               .append("  dept.lookup_value AS department_name, ")
               .append("  dept.lookup_id AS department_id ")
               .append("FROM emp_bonus_calculation b ")
               .append("JOIN emp_master e ON b.emp_no = e.emp_no ")
               .append("LEFT JOIN emp_job_detail jd ON e.emp_no = jd.emp_no ")
               .append("LEFT JOIN master_branch br ON jd.branch_id = br.branch_id ")
               .append("LEFT JOIN master_common_lookup div ON jd.division_fk = div.lookup_id ")
               .append("LEFT JOIN master_common_lookup dept ON jd.department_fk = dept.lookup_id ")
               .append("LEFT JOIN master_salary_category sc ON jd.salary_category_fk = sc.id ")
               .append("LEFT JOIN emp_bank_detail bd ON e.emp_no = bd.emp_no AND bd.is_primary = true ")
               .append("LEFT JOIN master_bank mb ON bd.bank_id = mb.bank_id ")
               .append("WHERE b.calculation_year = ? ")
               .append("  AND NOT EXISTS ( ")
               .append("    SELECT 1 FROM payment_distribution pd ")
               .append("    WHERE pd.emp_no = e.emp_no AND pd.earnings_type = 'BONUS' AND pd.earning_period = CAST(b.calculation_year AS VARCHAR) ")
               .append("  ) ");

            List<Object> params = new ArrayList<>();
            params.add(bonusYear);

            appendFilterClauses(sql, params, filter);
            sql.append("ORDER BY e.emp_no ASC");

            try {
                List<PaymentDistributionItemDTO> bonusRows = jdbcTemplate.query(sql.toString(), params.toArray(), createRowMapper(defaultPaidDate));
                results.addAll(bonusRows);
            } catch (Exception e) {
                log.error("Failed to fetch Bonus candidates: {}", e.getMessage(), e);
            }
        }

        // 4. Fetch Settlement Candidates
        if (fetchSettlement) {
            StringBuilder sql = new StringBuilder();
            sql.append("SELECT ")
               .append("  e.emp_no, ")
               .append("  e.emp_name, ")
               .append("  sc.category_name AS salary_category, ")
               .append("  sc.id AS salary_category_id, ")
               .append("  'SETTLEMENT' AS earnings_type, ")
               .append("  COALESCE(TO_CHAR(es.settlement_date, 'YYYY-MM'), 'N/A') AS earning_period, ")
               .append("  COALESCE(es.net_settlement_amount, 0) AS paid_amount, ")
               .append("  bd.ac_no AS bank_ac_no, ")
               .append("  bd.ifsc_code AS ifsc_code, ")
               .append("  mb.bank_name AS bank_name, ")
               .append("  br.branch_name AS branch_name, ")
               .append("  br.branch_id AS branch_id, ")
               .append("  div.lookup_value AS division_name, ")
               .append("  div.lookup_id AS division_id, ")
               .append("  dept.lookup_value AS department_name, ")
               .append("  dept.lookup_id AS department_id ")
               .append("FROM emp_exit_settlement es ")
               .append("JOIN emp_master e ON es.emp_no = e.emp_no ")
               .append("LEFT JOIN emp_job_detail jd ON e.emp_no = jd.emp_no ")
               .append("LEFT JOIN master_branch br ON jd.branch_id = br.branch_id ")
               .append("LEFT JOIN master_common_lookup div ON jd.division_fk = div.lookup_id ")
               .append("LEFT JOIN master_common_lookup dept ON jd.department_fk = dept.lookup_id ")
               .append("LEFT JOIN master_salary_category sc ON jd.salary_category_fk = sc.id ")
               .append("LEFT JOIN emp_bank_detail bd ON e.emp_no = bd.emp_no AND bd.is_primary = true ")
               .append("LEFT JOIN master_bank mb ON bd.bank_id = mb.bank_id ")
               .append("WHERE (es.status != 'PAID' OR es.status IS NULL) ")
               .append("  AND NOT EXISTS ( ")
               .append("    SELECT 1 FROM payment_distribution pd ")
               .append("    WHERE pd.emp_no = e.emp_no AND pd.earnings_type = 'SETTLEMENT' AND pd.earning_period = COALESCE(TO_CHAR(es.settlement_date, 'YYYY-MM'), 'N/A') ")
               .append("  ) ");

            List<Object> params = new ArrayList<>();
            if (!period.isEmpty()) {
                sql.append(" AND (TO_CHAR(es.settlement_date, 'YYYY-MM') = ? OR CAST(EXTRACT(YEAR FROM es.settlement_date) AS VARCHAR) = ?) ");
                params.add(period);
                params.add(period);
            }

            appendFilterClauses(sql, params, filter);
            sql.append("ORDER BY e.emp_no ASC");

            try {
                List<PaymentDistributionItemDTO> settlementRows = jdbcTemplate.query(sql.toString(), params.toArray(), createRowMapper(defaultPaidDate));
                results.addAll(settlementRows);
            } catch (Exception e) {
                log.error("Failed to fetch Settlement candidates: {}", e.getMessage(), e);
            }
        }

        return results;
    }

    private void appendFilterClauses(StringBuilder sql, List<Object> params, PaymentDistributionFilterRequest filter) {
        if (filter.getBranchId() != null) {
            sql.append(" AND jd.branch_id = ? ");
            params.add(filter.getBranchId());
        }
        if (filter.getDivisionId() != null) {
            sql.append(" AND jd.division_fk = ? ");
            params.add(filter.getDivisionId());
        }
        if (filter.getDepartmentId() != null) {
            sql.append(" AND jd.department_fk = ? ");
            params.add(filter.getDepartmentId());
        }
        if (filter.getSalaryCategoryId() != null) {
            sql.append(" AND jd.salary_category_fk = ? ");
            params.add(filter.getSalaryCategoryId());
        }
        if (filter.getSearchTerm() != null && !filter.getSearchTerm().trim().isEmpty()) {
            String term = "%" + filter.getSearchTerm().trim().toLowerCase() + "%";
            sql.append(" AND (LOWER(e.emp_no) LIKE ? OR LOWER(e.emp_name) LIKE ?) ");
            params.add(term);
            params.add(term);
        }
    }

    private RowMapper<PaymentDistributionItemDTO> createRowMapper(LocalDate defaultPaidDate) {
        return (rs, rowNum) -> PaymentDistributionItemDTO.builder()
                .empNo(rs.getString("emp_no"))
                .empName(rs.getString("emp_name"))
                .salaryCategory(rs.getString("salary_category"))
                .salaryCategoryId(rs.getObject("salary_category_id", Integer.class))
                .earningsType(rs.getString("earnings_type"))
                .earningPeriod(rs.getString("earning_period"))
                .paidDate(defaultPaidDate)
                .paidAmount(rs.getBigDecimal("paid_amount"))
                .bankAcNo(rs.getString("bank_ac_no"))
                .ifscCode(rs.getString("ifsc_code"))
                .bankName(rs.getString("bank_name"))
                .branchName(rs.getString("branch_name"))
                .branchId(rs.getObject("branch_id", Integer.class))
                .divisionName(rs.getString("division_name"))
                .divisionId(rs.getObject("division_id", Integer.class))
                .departmentName(rs.getString("department_name"))
                .departmentId(rs.getObject("department_id", Integer.class))
                .status("PENDING")
                .build();
    }

    private int extractYear(String period) {
        if (period == null || period.trim().isEmpty()) {
            return YearMonth.now().getYear();
        }
        String clean = period.trim();
        if (clean.length() >= 4) {
            try {
                return Integer.parseInt(clean.substring(0, 4));
            } catch (NumberFormatException ignored) {
            }
        }
        return YearMonth.now().getYear();
    }

    @Override
    @Transactional
    public int saveDistribution(PaymentDistributionSaveRequest request, String currentUser) {
        LocalDate paidDate = request.getPaidDate() != null ? request.getPaidDate() : LocalDate.now();
        String targetStatus = request.getTargetStatus() != null && !request.getTargetStatus().trim().isEmpty()
                ? request.getTargetStatus().trim().toUpperCase()
                : "PAID";

        int savedCount = 0;
        List<PaymentDistribution> toSave = new ArrayList<>();

        for (PaymentDistributionItemDTO item : request.getItems()) {
            String empNo = item.getEmpNo();
            if (empNo == null || empNo.trim().isEmpty()) {
                continue;
            }

            String itemType = item.getEarningsType() != null ? item.getEarningsType().trim().toUpperCase() : request.getEarningsType().trim().toUpperCase();
            String itemPeriod = item.getEarningPeriod() != null ? item.getEarningPeriod().trim() : request.getEarningPeriod().trim();

            if (paymentDistributionRepository.existsByEmployee_EmpNoAndEarningsTypeAndEarningPeriod(empNo, itemType, itemPeriod)) {
                log.warn("Distribution already exists for empNo: {}, type: {}, period: {}. Skipping.", empNo, itemType, itemPeriod);
                continue;
            }

            EmpMaster empRef = empMasterRepository.getReferenceById(empNo);

            PaymentDistribution dist = PaymentDistribution.builder()
                    .employee(empRef)
                    .empName(item.getEmpName() != null ? item.getEmpName() : empNo)
                    .salaryCategory(item.getSalaryCategory())
                    .earningsType(itemType)
                    .earningPeriod(itemPeriod)
                    .paidDate(item.getPaidDate() != null ? item.getPaidDate() : paidDate)
                    .paidAmount(item.getPaidAmount() != null ? item.getPaidAmount() : BigDecimal.ZERO)
                    .bankAcNo(item.getBankAcNo())
                    .ifscCode(item.getIfscCode())
                    .bankName(item.getBankName())
                    .branchName(item.getBranchName())
                    .divisionName(item.getDivisionName())
                    .departmentName(item.getDepartmentName())
                    .status(targetStatus)
                    .remarks(item.getRemarks())
                    .build();

            toSave.add(dist);
            savedCount++;

        }

        if (!toSave.isEmpty()) {
            paymentDistributionRepository.saveAll(toSave);
        }

        return savedCount;
    }

    @Override
    @Transactional(readOnly = true)
    public PagedResponse<PaymentDistributionItemDTO> getHistory(PaymentDistributionFilterRequest filter, Pageable pageable) {
        Specification<PaymentDistribution> spec = (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();

            if (filter.getEarningsType() != null && !filter.getEarningsType().trim().isEmpty() && !"ALL".equalsIgnoreCase(filter.getEarningsType().trim())) {
                predicates.add(cb.equal(cb.upper(root.get("earningsType")), filter.getEarningsType().trim().toUpperCase()));
            }

            if (filter.getEarningPeriod() != null && !filter.getEarningPeriod().trim().isEmpty()) {
                predicates.add(cb.equal(root.get("earningPeriod"), filter.getEarningPeriod().trim()));
            }

            if (filter.getPaidDate() != null) {
                predicates.add(cb.equal(root.get("paidDate"), filter.getPaidDate()));
            }

            if (filter.getSearchTerm() != null && !filter.getSearchTerm().trim().isEmpty()) {
                String term = "%" + filter.getSearchTerm().trim().toLowerCase() + "%";
                Predicate matchEmp = cb.like(cb.lower(root.get("empNo")), term);
                Predicate matchName = cb.like(cb.lower(root.get("empName")), term);
                predicates.add(cb.or(matchEmp, matchName));
            }

            return cb.and(predicates.toArray(new Predicate[0]));
        };

        Page<PaymentDistribution> page = paymentDistributionRepository.findAll(spec, pageable);
        List<PaymentDistributionItemDTO> items = page.getContent().stream()
                .map(this::mapEntityToDTO)
                .collect(Collectors.toList());

        return PagedResponse.<PaymentDistributionItemDTO>builder()
                .content(items)
                .page(page.getNumber())
                .size(page.getSize())
                .totalElements(page.getTotalElements())
                .totalPages(page.getTotalPages())
                .last(page.isLast())
                .build();
    }

    private PaymentDistributionItemDTO mapEntityToDTO(PaymentDistribution entity) {
        return PaymentDistributionItemDTO.builder()
                .id(entity.getId())
                .empNo(entity.getEmployee() != null ? entity.getEmployee().getEmpNo() : "")
                .empName(entity.getEmpName())
                .salaryCategory(entity.getSalaryCategory())
                .earningsType(entity.getEarningsType())
                .earningPeriod(entity.getEarningPeriod())
                .paidDate(entity.getPaidDate())
                .paidAmount(entity.getPaidAmount())
                .bankAcNo(entity.getBankAcNo())
                .ifscCode(entity.getIfscCode())
                .bankName(entity.getBankName())
                .branchName(entity.getBranchName())
                .divisionName(entity.getDivisionName())
                .departmentName(entity.getDepartmentName())
                .status(entity.getStatus())
                .remarks(entity.getRemarks())
                .build();
    }

    @Override
    @Transactional
    public int updateDistributionStatus(PaymentDistributionStatusUpdateRequest request, String currentUser) {
        if (request.getIds() == null || request.getIds().isEmpty()) {
            return 0;
        }

        String targetStatus = request.getTargetStatus() != null && !request.getTargetStatus().trim().isEmpty()
                ? request.getTargetStatus().trim().toUpperCase()
                : "PAID";

        List<PaymentDistribution> records = paymentDistributionRepository.findAllById(request.getIds());
        if (records.isEmpty()) {
            return 0;
        }

        for (PaymentDistribution r : records) {
            r.setStatus(targetStatus);
            if (request.getRemarks() != null && !request.getRemarks().trim().isEmpty()) {
                r.setRemarks(request.getRemarks().trim());
            }
            if (currentUser != null) {
                r.setUpdatedBy(currentUser);
            }
        }
        paymentDistributionRepository.saveAll(records);

        // Synchronize target status change to source tables (Bonus, EL, Payroll, Settlement)
        syncRecordsStatusToSourceTables(records, targetStatus);

        return records.size();
    }

    private void syncRecordsStatusToSourceTables(List<PaymentDistribution> records, String targetStatus) {
        // Per requirement: No status changes to Bonus, EL, or Payroll tables are performed.
    }

    @PostConstruct
    public void backfillCalculatedAmounts() {
        try {
            // 1. Backfill Bonus calculated amounts
            jdbcTemplate.update(
                "UPDATE payment_distribution pd " +
                "SET paid_amount = CASE WHEN (COALESCE(b.bonus_amount, 0) + COALESCE(b.ex_gratia_amount, 0)) > 0 " +
                "  THEN (COALESCE(b.bonus_amount, 0) + COALESCE(b.ex_gratia_amount, 0)) " +
                "  ELSE COALESCE(b.paid_amount, 0) END " +
                "FROM emp_bonus_calculation b " +
                "WHERE pd.emp_no = b.emp_no " +
                "  AND pd.earnings_type = 'BONUS' " +
                "  AND pd.earning_period = CAST(b.calculation_year AS VARCHAR) " +
                "  AND (pd.paid_amount IS NULL OR pd.paid_amount = 0)"
            );

            // 2. Backfill EL calculated amounts
            jdbcTemplate.update(
                "UPDATE payment_distribution pd " +
                "SET paid_amount = CASE WHEN COALESCE(el.el_paid_amount, 0) > 0 THEN el.el_paid_amount " +
                "  ELSE ROUND(COALESCE(el.el_balance_days, el.el_days, 0) * COALESCE(el.salary_rate, 0), 2) END " +
                "FROM emp_earned_leave_calculation el " +
                "WHERE pd.emp_no = el.emp_no " +
                "  AND pd.earnings_type = 'EL' " +
                "  AND pd.earning_period = CAST(el.calculation_year AS VARCHAR) " +
                "  AND (pd.paid_amount IS NULL OR pd.paid_amount = 0)"
            );

            // 3. Backfill Payroll calculated amounts
            jdbcTemplate.update(
                "UPDATE payment_distribution pd " +
                "SET paid_amount = COALESCE(pre.net_pay, 0) " +
                "FROM payroll_run_entry pre " +
                "JOIN payroll_run pr ON pre.run_id = pr.id " +
                "WHERE pd.emp_no = pre.emp_no " +
                "  AND pd.earnings_type = 'SALARY' " +
                "  AND pd.earning_period = pr.pay_month " +
                "  AND (pd.paid_amount IS NULL OR pd.paid_amount = 0)"
            );

            log.info("Checked and backfilled calculated amounts in payment_distribution");
        } catch (Exception e) {
            log.warn("Could not backfill calculated amounts in payment_distribution: {}", e.getMessage());
        }
    }
}
