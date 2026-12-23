package com.jeevantech.payroll.service.salary.impl;

import com.jeevantech.payroll.dto.response.PagedResponse;
import com.jeevantech.payroll.dto.salary.bonus.*;
import com.jeevantech.payroll.dto.salary.bonus.BonusCalculationDetailResponse.MonthEarning;
import com.jeevantech.payroll.entity.employee.EmpJobDetail;
import com.jeevantech.payroll.entity.employee.EmpMaster;
import com.jeevantech.payroll.entity.master.BonusMaster;
import com.jeevantech.payroll.entity.master.MasterCompany;
import com.jeevantech.payroll.entity.salary.EmpBonusCalculation;
import com.jeevantech.payroll.exception.ResourceNotFoundException;
import com.jeevantech.payroll.exception.ValidationException;
import com.jeevantech.payroll.repository.employee.EmpMasterRepository;
import com.jeevantech.payroll.repository.master.BonusMasterRepository;
import com.jeevantech.payroll.repository.master.MasterCompanyRepository;
import com.jeevantech.payroll.repository.salary.EmpBonusCalculationRepository;
import com.jeevantech.payroll.repository.salary.PayrollRunEntryRepository;
import com.jeevantech.payroll.repository.salary.PayrollRunRepository;
import com.jeevantech.payroll.security.SupportProtection;
import com.jeevantech.payroll.service.salary.BonusCalculationService;
import com.jeevantech.payroll.util.EmployeeFilterPredicates;
import jakarta.persistence.criteria.Join;
import jakarta.persistence.criteria.JoinType;
import jakarta.persistence.criteria.Predicate;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Slf4j
public class BonusCalculationServiceImpl implements BonusCalculationService {

    private final EmpBonusCalculationRepository bonusCalculationRepository;
    private final EmpMasterRepository empMasterRepository;
    private final MasterCompanyRepository companyRepository;
    private final BonusMasterRepository bonusMasterRepository;
    private final PayrollRunEntryRepository payrollRunEntryRepository;
    private final PayrollRunRepository payrollRunRepository;
    private final org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate jdbc;

    @Override
    @Transactional
    public PagedResponse<BonusCalculationResponse> getBonusList(
            Integer companyId,
            Integer calculationYear,
            Integer branchId,
Integer divisionId,
Integer departmentId,
Integer designationId,
            Integer salaryCategoryId,
            String gender,
            Integer accommodationId,
            String searchTerm,
            String status,
            Pageable pageable) {

        if (companyId == null) {
            List<MasterCompany> allCompanies = companyRepository.findAll();
            if (!allCompanies.isEmpty()) {
                companyId = allCompanies.get(0).getCompanyId();
            } else {
                throw new ValidationException("Company ID is required");
            }
        }
        if (calculationYear == null) {
            calculationYear = YearMonth.now().getYear();
        }

        // Auto-seed/calculate if no records exist for this company & year yet
        if (!bonusCalculationRepository.existsByCompany_CompanyIdAndCalculationYear(companyId, calculationYear)) {
            try {
                calculateOrSyncBonus(BonusCalculationRequest.builder()
                        .companyId(companyId)
                        .calculationYear(calculationYear)
                        .build());
            } catch (Exception e) {
                log.warn("Auto-sync bonus for company {} year {} failed: {}", companyId, calculationYear, e.getMessage());
            }
        }

        final Integer selectedCompanyId = companyId;
        final Integer selectedYear = calculationYear;
        Specification<EmpBonusCalculation> spec = (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();

            predicates.add(cb.equal(root.get("company").get("companyId"), selectedCompanyId));
            predicates.add(cb.equal(root.get("calculationYear"), selectedYear));

            Join<EmpBonusCalculation, EmpMaster> empJoin = root.join("employee", JoinType.INNER);
            Join<EmpMaster, EmpJobDetail> jobDetailJoin = empJoin.join("jobDetail", JoinType.LEFT);

            if (branchId != null) {
                predicates.add(cb.equal(jobDetailJoin.join("branch", JoinType.LEFT).get("branchId"), branchId));
            }

            if (divisionId != null) {
                predicates.add(cb.equal(jobDetailJoin.join("division", JoinType.LEFT).get("lookupId"), divisionId));
            }

            if (departmentId != null) {
                predicates.add(cb.equal(jobDetailJoin.join("department", JoinType.LEFT).get("lookupId"), departmentId));
            }

            if (designationId != null) {
                predicates.add(cb.equal(jobDetailJoin.join("designation", JoinType.LEFT).get("lookupId"), designationId));
            }

            if (departmentId != null) {
                predicates.add(cb.equal(empJoin.join("jobDetail", JoinType.LEFT).join("department", JoinType.LEFT).get("lookupId"), departmentId));
            }

            if (salaryCategoryId != null) {
                predicates.add(cb.equal(jobDetailJoin.join("salaryCategory", JoinType.LEFT).get("id"), salaryCategoryId));
            }

            EmployeeFilterPredicates.addGender(predicates, cb, empJoin, gender);
            EmployeeFilterPredicates.addAccommodation(predicates, cb, jobDetailJoin, accommodationId);

            if (status != null && !status.trim().isEmpty()) {
                predicates.add(cb.equal(cb.upper(root.get("status")), status.trim().toUpperCase()));
            }

            if (searchTerm != null && !searchTerm.trim().isEmpty()) {
                String term = "%" + searchTerm.trim().toLowerCase() + "%";
                Predicate empNoMatch = cb.like(cb.lower(empJoin.get("empNo")), term);
                Predicate empNameMatch = cb.like(cb.lower(empJoin.get("empName")), term);
                Predicate firstNameMatch = cb.like(cb.lower(empJoin.get("firstName")), term);
                Predicate lastNameMatch = cb.like(cb.lower(empJoin.get("lastName")), term);
                predicates.add(cb.or(empNoMatch, empNameMatch, firstNameMatch, lastNameMatch));
            }

            return cb.and(predicates.toArray(new Predicate[0]));
        };

        Page<EmpBonusCalculation> page = bonusCalculationRepository.findAll(spec, pageable);
        String openingMonth = payrollRunRepository.findFirstPayMonth();
        List<BonusCalculationResponse> content = page.getContent().stream()
                .map(r -> mapToResponse(r, openingMonth))
                .collect(Collectors.toList());

        return PagedResponse.<BonusCalculationResponse>builder()
                .content(content)
                .page(page.getNumber())
                .size(page.getSize())
                .totalElements(page.getTotalElements())
                .totalPages(page.getTotalPages())
                .first(page.isFirst())
                .last(page.isLast())
                .hasNext(page.hasNext())
                .hasPrevious(page.hasPrevious())
                .build();
    }

    @Override
    @Transactional(readOnly = true)
    public BonusCalculationDetailResponse getBonusDetail(Long id) {
        EmpBonusCalculation entity = bonusCalculationRepository.findWithDetailsById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Bonus Calculation", "id", id));
        
        BonusCalculationDetailResponse response = mapToDetailResponse(entity);

        // Fetch monthly worked days from payroll_run_entry for this employee
        List<String> monthNames = response.getMonthlyEarnings().stream()
                .map(MonthEarning::getMonthName)
                .filter(Objects::nonNull)
                .collect(Collectors.toList());

        if (!monthNames.isEmpty() && entity.getEmployee() != null) {
            try {
                List<Object[]> rows = payrollRunEntryRepository.findEarningsByEmpNosAndPayMonths(
                        List.of(entity.getEmployee().getEmpNo()), monthNames);
                Map<String, BigDecimal> workedDaysMap = new HashMap<>();
                for (Object[] r : rows) {
                    String pm = (String) r[1];
                    BigDecimal wDays = BigDecimal.ZERO;
                    if (r.length > 5 && r[5] != null) {
                        wDays = (r[5] instanceof BigDecimal) ? (BigDecimal) r[5] : new BigDecimal(r[5].toString());
                    } else if (r.length > 4 && r[4] != null) {
                        wDays = (r[4] instanceof BigDecimal) ? (BigDecimal) r[4] : new BigDecimal(r[4].toString());
                    }
                    workedDaysMap.put(pm, wDays);
                }
                BigDecimal totalWorked = BigDecimal.ZERO;
                for (MonthEarning me : response.getMonthlyEarnings()) {
                    BigDecimal wd = workedDaysMap.getOrDefault(me.getMonthName(), BigDecimal.ZERO);
                    me.setWorkedDays(wd);
                    totalWorked = totalWorked.add(wd);
                }
                if (response.getTotalWorkedDays() == null || response.getTotalWorkedDays().compareTo(BigDecimal.ZERO) == 0) {
                    response.setTotalWorkedDays(totalWorked);
                }
            } catch (Exception e) {
                log.warn("Could not fetch detailed worked days from payroll_run_entry: {}", e.getMessage());
            }
        }

        return response;
    }

    @Override
    @Transactional
    public int calculateOrSyncBonus(BonusCalculationRequest request) {
        Integer companyId = request.getCompanyId();
        Integer year = request.getCalculationYear();

        log.info("Starting Bonus Calculation for companyId: {}, year: {}", companyId, year);

        MasterCompany company = companyRepository.findById(companyId)
                .orElseThrow(() -> new ResourceNotFoundException("Company", "companyId", companyId));

        // 1. Fetch active employees of this company
        List<EmpMaster> employees = empMasterRepository.findActiveByCompanyIdForBonus(companyId);
        if (request.getEmpNos() != null && !request.getEmpNos().isEmpty()) {
            Set<String> filterSet = new HashSet<>(request.getEmpNos());
            employees = employees.stream()
                    .filter(e -> filterSet.contains(e.getEmpNo()))
                    .collect(Collectors.toList());
        }

        if (employees.isEmpty()) {
            log.info("No active employees found for company {} bonus calculation", companyId);
            return 0;
        }

        // 2. Fetch bonus masters for this company
        List<BonusMaster> bonusMasters = mastersForYear(bonusMasterRepository.findByBranch_Company_CompanyId(companyId), year);
        Map<String, BonusMaster> bmMap = new HashMap<>();
        for (BonusMaster bm : bonusMasters) {
            if (bm.getBranch() != null && bm.getSalaryCategory() != null) {
                String key = bm.getBranch().getBranchId() + "_" + bm.getSalaryCategory().getId();
                bmMap.put(key, bm);
            }
        }

        // 3. Find default fromMonth and toMonth from any bonus master, or financial year ${year}-04 to ${year+1}-03
        String defaultFromMonth = String.format("%04d-04", year);
        String defaultToMonth = String.format("%04d-03", year + 1);
        if (!bonusMasters.isEmpty()) {
            defaultFromMonth = bonusMasters.get(0).getFromMonth();
            defaultToMonth = bonusMasters.get(0).getToMonth();
        }

        // 4. Generate query months covering all bonus masters
        List<String> defaultMonthStrings = generate12Months(defaultFromMonth);
        Set<String> allQueryMonths = new LinkedHashSet<>(defaultMonthStrings);
        for (BonusMaster bm : bonusMasters) {
            if (bm.getFromMonth() != null && !bm.getFromMonth().trim().isEmpty()) {
                allQueryMonths.addAll(generate12Months(bm.getFromMonth()));
            }
        }
        List<String> queryMonthList = new ArrayList<>(allQueryMonths);

        // 5. Load existing calculation records for this company and year to preserve opening salary and manual edits
        List<EmpBonusCalculation> existingList = bonusCalculationRepository.findByCompany_CompanyIdAndCalculationYear(companyId, year);
        Map<String, EmpBonusCalculation> existingMap = existingList.stream()
                .collect(Collectors.toMap(c -> c.getEmployee().getEmpNo(), c -> c, (a, b) -> a));

        // 6. Batch load bonus earnings and worked days from marked tables: payroll_run_entry & payroll_run_entry_line
        List<String> empNos = employees.stream().map(EmpMaster::getEmpNo).collect(Collectors.toList());
        List<Object[]> earningsData = payrollRunEntryRepository.findEarningsByEmpNosAndPayMonths(empNos, queryMonthList);
        Map<String, Map<String, BigDecimal>> employeeEarningsMap = new HashMap<>();
        Map<String, Map<String, BigDecimal>> employeeWorkedDaysMap = new HashMap<>();
        for (Object[] row : earningsData) {
            String empNo = (String) row[0];
            String payMonth = (String) row[1];
            BigDecimal earning = BigDecimal.ZERO;
            if (row[2] instanceof BigDecimal) {
                earning = (BigDecimal) row[2];
            } else if (row[2] != null) {
                earning = new BigDecimal(row[2].toString());
            }
            employeeEarningsMap.computeIfAbsent(empNo, k -> new HashMap<>()).merge(payMonth, earning, BigDecimal::add);

            BigDecimal totalWorked = BigDecimal.ZERO;
            if (row.length > 5 && row[5] != null) {
                totalWorked = (row[5] instanceof BigDecimal) ? (BigDecimal) row[5] : new BigDecimal(row[5].toString());
            } else if (row.length > 4 && row[4] != null) {
                totalWorked = (row[4] instanceof BigDecimal) ? (BigDecimal) row[4] : new BigDecimal(row[4].toString());
            }
            employeeWorkedDaysMap.computeIfAbsent(empNo, k -> new HashMap<>()).merge(payMonth, totalWorked, BigDecimal::add);
        }

        // 7. Calculate for each employee
        List<EmpBonusCalculation> toSave = new ArrayList<>();
        for (EmpMaster emp : employees) {
            String empNo = emp.getEmpNo();
            Integer branchId = emp.getJobDetail() != null && emp.getJobDetail().getBranch() != null
                    ? emp.getJobDetail().getBranch().getBranchId() : null;
            Integer catId = emp.getJobDetail() != null && emp.getJobDetail().getSalaryCategory() != null
                    ? emp.getJobDetail().getSalaryCategory().getId() : null;

            BonusMaster matchedBm = (branchId != null && catId != null) ? bmMap.get(branchId + "_" + catId) : null;

            BigDecimal bonusPercentage = matchedBm != null && matchedBm.getBonusPercentage() != null
                    ? matchedBm.getBonusPercentage() : BigDecimal.ZERO;
            BigDecimal exGratiaPercentage = matchedBm != null && matchedBm.getExGratia() != null
                    ? matchedBm.getExGratia() : BigDecimal.ZERO;

            String fromMonth = matchedBm != null ? matchedBm.getFromMonth() : defaultFromMonth;
            String toMonth = matchedBm != null ? matchedBm.getToMonth() : defaultToMonth;
            List<String> empMonthStrings = fromMonth.equals(defaultFromMonth) ? defaultMonthStrings : generate12Months(fromMonth);

            EmpBonusCalculation record = existingMap.get(empNo);
            BigDecimal openingSalary = BigDecimal.ZERO;
            boolean isPaid = false;
            String status = "PENDING";
            LocalDateTime calcDate = null;
            boolean isManuallyEdited = false;
            String remarks = null;

            if (record != null) {
                openingSalary = record.getOpeningEarningSalary() != null ? record.getOpeningEarningSalary() : BigDecimal.ZERO;
                isPaid = Boolean.TRUE.equals(record.getIsPaid());
                status = record.getStatus() != null ? record.getStatus() : "PENDING";
                calcDate = record.getCalculationDate();
                isManuallyEdited = Boolean.TRUE.equals(record.getIsManuallyEdited());
                remarks = record.getRemarks();
            } else {
                record = EmpBonusCalculation.builder()
                        .employee(emp)
                        .company(company)
                        .calculationYear(year)
                        .build();
            }

            // Get monthly earnings & worked days
            Map<String, BigDecimal> earnings = employeeEarningsMap.getOrDefault(empNo, Collections.emptyMap());
            Map<String, BigDecimal> workedDays = employeeWorkedDaysMap.getOrDefault(empNo, Collections.emptyMap());
            BigDecimal[] mAmounts = new BigDecimal[12];
            BigDecimal sum12Months = BigDecimal.ZERO;
            BigDecimal totalWorkedDays = BigDecimal.ZERO;
            for (int i = 0; i < 12; i++) {
                String mName = empMonthStrings.get(i);
                BigDecimal amt = earnings.getOrDefault(mName, BigDecimal.ZERO);
                BigDecimal wd = workedDays.getOrDefault(mName, BigDecimal.ZERO);
                mAmounts[i] = amt;
                sum12Months = sum12Months.add(amt);
                totalWorkedDays = totalWorkedDays.add(wd);
            }

            BigDecimal totalEarning = openingSalary.add(sum12Months);
            BigDecimal bonusAmt = totalEarning.multiply(bonusPercentage)
                    .divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
            BigDecimal exGratiaAmt = totalEarning.multiply(exGratiaPercentage)
                    .divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
            BigDecimal paidAmt = bonusAmt.add(exGratiaAmt);

            // Populate entity
            record.setBonusMaster(matchedBm);
            record.setFromMonth(fromMonth);
            record.setToMonth(toMonth);
            record.setOpeningEarningSalary(openingSalary);

            record.setMonth1Name(empMonthStrings.get(0));
            record.setMonth1Amount(mAmounts[0]);
            record.setMonth2Name(empMonthStrings.get(1));
            record.setMonth2Amount(mAmounts[1]);
            record.setMonth3Name(empMonthStrings.get(2));
            record.setMonth3Amount(mAmounts[2]);
            record.setMonth4Name(empMonthStrings.get(3));
            record.setMonth4Amount(mAmounts[3]);
            record.setMonth5Name(empMonthStrings.get(4));
            record.setMonth5Amount(mAmounts[4]);
            record.setMonth6Name(empMonthStrings.get(5));
            record.setMonth6Amount(mAmounts[5]);
            record.setMonth7Name(empMonthStrings.get(6));
            record.setMonth7Amount(mAmounts[6]);
            record.setMonth8Name(empMonthStrings.get(7));
            record.setMonth8Amount(mAmounts[7]);
            record.setMonth9Name(empMonthStrings.get(8));
            record.setMonth9Amount(mAmounts[8]);
            record.setMonth10Name(empMonthStrings.get(9));
            record.setMonth10Amount(mAmounts[9]);
            record.setMonth11Name(empMonthStrings.get(10));
            record.setMonth11Amount(mAmounts[10]);
            record.setMonth12Name(empMonthStrings.get(11));
            record.setMonth12Amount(mAmounts[12 - 1]);

            record.setTotalEarningSalary(totalEarning);
            record.setTotalWorkedDays(totalWorkedDays);
            record.setBonusPercentage(bonusPercentage);
            record.setExGratiaPercentage(exGratiaPercentage);
            record.setBonusAmount(bonusAmt);
            record.setExGratiaAmount(exGratiaAmt);

            if (!isPaid) {
                record.setPaidAmount(BigDecimal.ZERO);
                record.setStatus("PENDING");
                record.setIsPaid(false);
                record.setCalculationDate(null);
            } else {
                record.setPaidAmount(paidAmt);
                record.setStatus(status != null ? status : "CALCULATED");
                record.setIsPaid(true);
                record.setCalculationDate(calcDate != null ? calcDate : LocalDateTime.now());
            }

            record.setIsManuallyEdited(isManuallyEdited);
            record.setRemarks(remarks);

            toSave.add(record);
        }

        List<EmpBonusCalculation> saved = bonusCalculationRepository.saveAll(toSave);
        log.info("Successfully calculated/synced bonus for {} employees in company {}, year {}", saved.size(), companyId, year);
        return saved.size();
    }

    @Override
    @Transactional
    public BonusCalculationDetailResponse updateOpeningSalary(Long id, UpdateOpeningSalaryRequest request) {
        EmpBonusCalculation record = bonusCalculationRepository.findWithDetailsById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Bonus Calculation", "id", id));

        // Opening salary is a one-time fill for employees who existed in the opening month. Anyone who
        // joined later has every month in the system, so nobody can add one for them.
        String notAllowed = openingNotAllowedReason(record.getEmployee(), payrollRunRepository.findFirstPayMonth());
        if (notAllowed != null) {
            throw new ValidationException(notAllowed);
        }

        // An opening salary is entered once; only full support can correct it afterwards.
        if (record.getOpeningEarningSalary() != null && record.getOpeningEarningSalary().signum() > 0
                && !SupportProtection.callerIsFullSupport()) {
            throw new ValidationException("Opening salary is already saved for this employee and cannot be changed. "
                    + "Contact support to correct it.");
        }

        BigDecimal opening = request.getOpeningEarningSalary() != null ? request.getOpeningEarningSalary() : BigDecimal.ZERO;
        record.setOpeningEarningSalary(opening);
        record.setIsManuallyEdited(true);
        if (request.getRemarks() != null) {
            record.setRemarks(request.getRemarks());
        }

        // Sum 12 months
        BigDecimal monthlySum = BigDecimal.ZERO
                .add(record.getMonth1Amount() != null ? record.getMonth1Amount() : BigDecimal.ZERO)
                .add(record.getMonth2Amount() != null ? record.getMonth2Amount() : BigDecimal.ZERO)
                .add(record.getMonth3Amount() != null ? record.getMonth3Amount() : BigDecimal.ZERO)
                .add(record.getMonth4Amount() != null ? record.getMonth4Amount() : BigDecimal.ZERO)
                .add(record.getMonth5Amount() != null ? record.getMonth5Amount() : BigDecimal.ZERO)
                .add(record.getMonth6Amount() != null ? record.getMonth6Amount() : BigDecimal.ZERO)
                .add(record.getMonth7Amount() != null ? record.getMonth7Amount() : BigDecimal.ZERO)
                .add(record.getMonth8Amount() != null ? record.getMonth8Amount() : BigDecimal.ZERO)
                .add(record.getMonth9Amount() != null ? record.getMonth9Amount() : BigDecimal.ZERO)
                .add(record.getMonth10Amount() != null ? record.getMonth10Amount() : BigDecimal.ZERO)
                .add(record.getMonth11Amount() != null ? record.getMonth11Amount() : BigDecimal.ZERO)
                .add(record.getMonth12Amount() != null ? record.getMonth12Amount() : BigDecimal.ZERO);

        BigDecimal totalEarning = opening.add(monthlySum);
        BigDecimal bonusPercentage = record.getBonusPercentage() != null ? record.getBonusPercentage() : BigDecimal.ZERO;
        BigDecimal exGratiaPercentage = record.getExGratiaPercentage() != null ? record.getExGratiaPercentage() : BigDecimal.ZERO;

        BigDecimal bonusAmt = totalEarning.multiply(bonusPercentage)
                .divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
        BigDecimal exGratiaAmt = totalEarning.multiply(exGratiaPercentage)
                .divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
        BigDecimal paidAmt = bonusAmt.add(exGratiaAmt);

        record.setTotalEarningSalary(totalEarning);
        record.setBonusAmount(bonusAmt);
        record.setExGratiaAmount(exGratiaAmt);
        if (Boolean.TRUE.equals(record.getIsPaid())) {
            record.setPaidAmount(paidAmt);
        } else {
            record.setPaidAmount(BigDecimal.ZERO);
        }

        EmpBonusCalculation saved = bonusCalculationRepository.save(record);
        return mapToDetailResponse(saved);
    }

    @Override
    @Transactional
    public BonusCalculationResponse updateStatus(Long id, UpdateBonusStatusRequest request) {
        EmpBonusCalculation record = bonusCalculationRepository.findWithDetailsById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Bonus Calculation", "id", id));

        String status = request.getStatus() == null ? "" : request.getStatus().trim().toUpperCase();
        if (!ALLOWED_STATUSES.contains(status)) {
            throw new ValidationException("Status must be one of " + ALLOWED_STATUSES + ".");
        }
        if (request.getIsPaid() != null) {
            if (Boolean.TRUE.equals(request.getIsPaid())) {
                assertCanMarkPaid(List.of(record));
            } else if (Boolean.TRUE.equals(record.getIsPaid())) {
                assertNotDistributed(record.getCalculationYear(), List.of(record.getEmployee().getEmpNo()));
            }
        }

        record.setStatus(status);
        if (request.getIsPaid() != null) {
            record.setIsPaid(request.getIsPaid());
            if (Boolean.TRUE.equals(request.getIsPaid())) {
                record.setCalculationDate(LocalDateTime.now());
            }
        }

        EmpBonusCalculation saved = bonusCalculationRepository.save(record);
        log.warn("BONUS_STATUS id={} emp={} status={} paid={} by={}", id, record.getEmployee().getEmpNo(), status,
                record.getIsPaid(), currentUser());
        return mapToResponse(saved);
    }

    @Override
    @Transactional
    public List<BonusCalculationResponse> calculatePayout(BonusPayoutRequest request) {
        List<EmpBonusCalculation> records = bonusCalculationRepository.findByCalculationYearAndEmployee_EmpNoIn(
                request.getCalculationYear(), request.getEmpNos());
        assertCanMarkPaid(records);

        for (EmpBonusCalculation record : records) {
            BigDecimal bonusAmt = record.getBonusAmount() != null ? record.getBonusAmount() : BigDecimal.ZERO;
            BigDecimal exGratiaAmt = record.getExGratiaAmount() != null ? record.getExGratiaAmount() : BigDecimal.ZERO;
            BigDecimal totalPayout = bonusAmt.add(exGratiaAmt);

            record.setPaidAmount(totalPayout);
            record.setStatus("CALCULATED");
            record.setIsPaid(true);
            record.setCalculationDate(LocalDateTime.now());
        }

        List<EmpBonusCalculation> saved = bonusCalculationRepository.saveAll(records);
        log.warn("BONUS_PAYOUT year={} employees={} by={}", request.getCalculationYear(),
                saved.stream().map(b -> b.getEmployee().getEmpNo()).toList(), currentUser());
        return saved.stream().map(this::mapToResponse).collect(Collectors.toList());
    }

    @Override
    @Transactional
    public List<BonusCalculationResponse> resetPayout(BonusPayoutRequest request) {
        List<EmpBonusCalculation> records = bonusCalculationRepository.findByCalculationYearAndEmployee_EmpNoIn(
                request.getCalculationYear(), request.getEmpNos());
        assertNotDistributed(request.getCalculationYear(),
                records.stream().filter(r -> Boolean.TRUE.equals(r.getIsPaid())).map(r -> r.getEmployee().getEmpNo()).toList());

        for (EmpBonusCalculation record : records) {
            record.setPaidAmount(BigDecimal.ZERO);
            record.setStatus("PENDING");
            record.setIsPaid(false);
            record.setCalculationDate(null);
        }

        List<EmpBonusCalculation> saved = bonusCalculationRepository.saveAll(records);
        log.warn("BONUS_RESET year={} employees={} by={}", request.getCalculationYear(),
                saved.stream().map(b -> b.getEmployee().getEmpNo()).toList(), currentUser());
        return saved.stream().map(this::mapToResponse).collect(Collectors.toList());
    }

    @Override
    @Transactional(readOnly = true)
    public CompanyBonusConfigResponse getCompanyBonusConfig(Integer companyId, Integer year) {
        MasterCompany company = companyRepository.findById(companyId)
                .orElseThrow(() -> new ResourceNotFoundException("Company", "companyId", companyId));

        if (year == null) {
            year = YearMonth.now().getYear();
        }

        List<BonusMaster> bonusMasters = mastersForYear(bonusMasterRepository.findByBranch_Company_CompanyId(companyId), year);
        boolean configured = !bonusMasters.isEmpty();
        String fromMonth = configured ? bonusMasters.get(0).getFromMonth() : String.format("%04d-04", year);
        String toMonth = configured ? bonusMasters.get(0).getToMonth() : String.format("%04d-03", year + 1);

        List<String> monthNames = generate12Months(fromMonth);

        return CompanyBonusConfigResponse.builder()
                .companyId(companyId)
                .companyName(company.getCompanyName())
                .calculationYear(year)
                .fromMonth(fromMonth)
                .toMonth(toMonth)
                .configured(configured)
                .monthNames(monthNames)
                .build();
    }

    /**
     * A branch/category can have one bonus master per bonus period, so the selected calculation year
     * picks which periods apply. The year the period ENDS in wins (the live data calculates
     * 2025-10 to 2026-09 under 2026); if nothing ends in that year, periods that START in it apply.
     */
    private List<BonusMaster> mastersForYear(List<BonusMaster> all, Integer year) {
        if (year == null) return all;
        String y = String.valueOf(year);
        List<BonusMaster> byEnd = all.stream()
                .filter(bm -> bm.getToMonth() != null && bm.getToMonth().startsWith(y))
                .collect(Collectors.toList());
        if (!byEnd.isEmpty()) return byEnd;
        return all.stream()
                .filter(bm -> bm.getFromMonth() != null && bm.getFromMonth().startsWith(y))
                .collect(Collectors.toList());
    }

    private List<String> generate12Months(String fromMonthStr) {
        List<String> months = new ArrayList<>(12);
        try {
            YearMonth ym = YearMonth.parse(fromMonthStr);
            for (int i = 0; i < 12; i++) {
                months.add(ym.plusMonths(i).format(DateTimeFormatter.ofPattern("yyyy-MM")));
            }
        } catch (Exception e) {
            int currentYear = YearMonth.now().getYear();
            for (int i = 0; i < 12; i++) {
                months.add(String.format("%04d-%02d", currentYear, i + 1));
            }
        }
        return months;
    }

    /**
     * Why no opening salary can be added for this employee, or null when one can. The opening month is
     * the month of the first payroll run; an employee who joined after it has no earnings outside the system.
     */
    private String openingNotAllowedReason(EmpMaster emp, String openingMonth) {
        if (emp == null || openingMonth == null || emp.getJobDetail() == null
                || emp.getJobDetail().getDateOfJoining() == null) {
            return null;
        }
        try {
            if (YearMonth.from(emp.getJobDetail().getDateOfJoining()).isAfter(YearMonth.parse(openingMonth))) {
                return "Opening salary can be added only for employees who were in the system in the opening month ("
                        + openingMonth + "). This employee joined later.";
            }
        } catch (Exception e) {
            log.warn("Could not compare joining date with opening month {}: {}", openingMonth, e.getMessage());
        }
        return null;
    }

    private BonusCalculationResponse mapToResponse(EmpBonusCalculation entity) {
        return mapToResponse(entity, null);
    }

    /** openingMonth is passed in so a page of rows asks for it once; null leaves the lock fields unset. */
    private BonusCalculationResponse mapToResponse(EmpBonusCalculation entity, String openingMonth) {
        String notAllowed = openingNotAllowedReason(entity.getEmployee(), openingMonth);
        EmpMaster emp = entity.getEmployee();
        String empName = emp != null ? (emp.getFirstName() != null ? emp.getFirstName() : "") + " " + (emp.getLastName() != null ? emp.getLastName() : "") : "";
        String doj = (emp != null && emp.getJobDetail() != null && emp.getJobDetail().getDateOfJoining() != null) ? emp.getJobDetail().getDateOfJoining().toString() : "-";
        String dept = (emp != null && emp.getJobDetail() != null && emp.getJobDetail().getDepartment() != null) ? emp.getJobDetail().getDepartment().getLookupValue() : "-";
        String desig = (emp != null && emp.getJobDetail() != null && emp.getJobDetail().getDesignation() != null) ? emp.getJobDetail().getDesignation().getLookupValue() : "-";
        String branch = (emp != null && emp.getJobDetail() != null && emp.getJobDetail().getBranch() != null) ? emp.getJobDetail().getBranch().getBranchName() : "-";
        String scName = (emp != null && emp.getJobDetail() != null && emp.getJobDetail().getSalaryCategory() != null) ? emp.getJobDetail().getSalaryCategory().getCategoryName() : "-";
        String compName = entity.getCompany() != null ? entity.getCompany().getCompanyName() : "-";

        return BonusCalculationResponse.builder()
                .id(entity.getId())
                .empNo(emp != null ? emp.getEmpNo() : "")
                .empName(empName.trim())
                .dateOfJoining(doj)
                .department(dept)
                .designation(desig)
                .branchName(branch)
                .companyName(compName)
                .companyId(entity.getCompany() != null ? entity.getCompany().getCompanyId() : null)
                .salaryCategoryName(scName)
                .calculationYear(entity.getCalculationYear())
                .fromMonth(entity.getFromMonth())
                .toMonth(entity.getToMonth())
                .openingEarningSalary(entity.getOpeningEarningSalary())
                .totalEarningSalary(entity.getTotalEarningSalary())
                .totalWorkedDays(entity.getTotalWorkedDays())
                .bonusPercentage(entity.getBonusPercentage())
                .exGratiaPercentage(entity.getExGratiaPercentage())
                .bonusAmount(entity.getBonusAmount())
                .exGratiaAmount(entity.getExGratiaAmount())
                .paidAmount(entity.getPaidAmount())
                .status(entity.getStatus())
                .isPaid(entity.getIsPaid())
                .calculationDate(entity.getCalculationDate())
                .isManuallyEdited(entity.getIsManuallyEdited())
                .remarks(entity.getRemarks())
                .openingNotAllowed(notAllowed != null)
                .openingNotAllowedReason(notAllowed)
                .build();
    }

    private BonusCalculationDetailResponse mapToDetailResponse(EmpBonusCalculation entity) {
        BonusCalculationResponse base = mapToResponse(entity);

        List<MonthEarning> monthlyEarnings = new ArrayList<>(12);
        monthlyEarnings.add(MonthEarning.builder().monthIndex(1).monthName(entity.getMonth1Name()).amount(entity.getMonth1Amount()).build());
        monthlyEarnings.add(MonthEarning.builder().monthIndex(2).monthName(entity.getMonth2Name()).amount(entity.getMonth2Amount()).build());
        monthlyEarnings.add(MonthEarning.builder().monthIndex(3).monthName(entity.getMonth3Name()).amount(entity.getMonth3Amount()).build());
        monthlyEarnings.add(MonthEarning.builder().monthIndex(4).monthName(entity.getMonth4Name()).amount(entity.getMonth4Amount()).build());
        monthlyEarnings.add(MonthEarning.builder().monthIndex(5).monthName(entity.getMonth5Name()).amount(entity.getMonth5Amount()).build());
        monthlyEarnings.add(MonthEarning.builder().monthIndex(6).monthName(entity.getMonth6Name()).amount(entity.getMonth6Amount()).build());
        monthlyEarnings.add(MonthEarning.builder().monthIndex(7).monthName(entity.getMonth7Name()).amount(entity.getMonth7Amount()).build());
        monthlyEarnings.add(MonthEarning.builder().monthIndex(8).monthName(entity.getMonth8Name()).amount(entity.getMonth8Amount()).build());
        monthlyEarnings.add(MonthEarning.builder().monthIndex(9).monthName(entity.getMonth9Name()).amount(entity.getMonth9Amount()).build());
        monthlyEarnings.add(MonthEarning.builder().monthIndex(10).monthName(entity.getMonth10Name()).amount(entity.getMonth10Amount()).build());
        monthlyEarnings.add(MonthEarning.builder().monthIndex(11).monthName(entity.getMonth11Name()).amount(entity.getMonth11Amount()).build());
        monthlyEarnings.add(MonthEarning.builder().monthIndex(12).monthName(entity.getMonth12Name()).amount(entity.getMonth12Amount()).build());

        return BonusCalculationDetailResponse.builder()
                .id(base.getId())
                .empNo(base.getEmpNo())
                .empName(base.getEmpName())
                .dateOfJoining(base.getDateOfJoining())
                .department(base.getDepartment())
                .designation(base.getDesignation())
                .branchName(base.getBranchName())
                .companyName(base.getCompanyName())
                .companyId(base.getCompanyId())
                .salaryCategoryName(base.getSalaryCategoryName())
                .calculationYear(base.getCalculationYear())
                .fromMonth(base.getFromMonth())
                .toMonth(base.getToMonth())
                .openingEarningSalary(base.getOpeningEarningSalary())
                .totalEarningSalary(base.getTotalEarningSalary())
                .totalWorkedDays(base.getTotalWorkedDays())
                .bonusPercentage(base.getBonusPercentage())
                .exGratiaPercentage(base.getExGratiaPercentage())
                .bonusAmount(base.getBonusAmount())
                .exGratiaAmount(base.getExGratiaAmount())
                .paidAmount(base.getPaidAmount())
                .status(base.getStatus())
                .isPaid(base.getIsPaid())
                .calculationDate(base.getCalculationDate())
                .isManuallyEdited(base.getIsManuallyEdited())
                .remarks(base.getRemarks())
                .monthlyEarnings(monthlyEarnings)
                .build();
    }

    private static final java.util.Set<String> ALLOWED_STATUSES = java.util.Set.of("PENDING", "CALCULATED", "PAID");

    private static String currentUser() {
        var auth = org.springframework.security.core.context.SecurityContextHolder.getContext().getAuthentication();
        return auth != null ? auth.getName() : "SYSTEM";
    }

    /**
     * A bonus can be marked paid only once: it must have an amount (bonus + ex-gratia, worked out from
     * published payroll), and must not already be paid or recorded in Payment Distribution.
     */
    private void assertCanMarkPaid(List<EmpBonusCalculation> records) {
        List<String> noAmount = new ArrayList<>();
        List<String> already = new ArrayList<>();
        for (EmpBonusCalculation r : records) {
            BigDecimal total = (r.getBonusAmount() != null ? r.getBonusAmount() : BigDecimal.ZERO)
                    .add(r.getExGratiaAmount() != null ? r.getExGratiaAmount() : BigDecimal.ZERO);
            if (Boolean.TRUE.equals(r.getIsPaid())) already.add(r.getEmployee().getEmpNo());
            else if (total.signum() <= 0) noAmount.add(r.getEmployee().getEmpNo());
        }
        if (!already.isEmpty()) {
            throw new ValidationException("Bonus is already marked paid for: " + String.join(", ", already) + ".");
        }
        if (!noAmount.isEmpty()) {
            throw new ValidationException("There is no bonus amount to pay for: " + String.join(", ", noAmount)
                    + ". Sync and recalculate once their payroll for the bonus period is published.");
        }
        if (!records.isEmpty()) {
            assertNotDistributed(records.get(0).getCalculationYear(),
                    records.stream().map(r -> r.getEmployee().getEmpNo()).toList());
        }
    }

    /** A bonus already recorded in Payment Distribution cannot be paid again or taken back here. */
    private void assertNotDistributed(Integer year, List<String> empNos) {
        if (year == null || empNos == null || empNos.isEmpty()) return;
        List<String> hit = jdbc.queryForList(
                "SELECT DISTINCT emp_no FROM payment_distribution WHERE emp_no IN (:e) "
              + "AND UPPER(earnings_type) = 'BONUS' AND earning_period = :y",
                new org.springframework.jdbc.core.namedparam.MapSqlParameterSource("e", empNos)
                        .addValue("y", String.valueOf(year)), String.class);
        if (!hit.isEmpty()) {
            throw new ValidationException("Bonus for " + year + " is already recorded in Payment Distribution for: "
                    + String.join(", ", hit) + ". Delete that payment record first.");
        }
    }
}
