package com.jeevantech.payroll.service.salary.impl;

import com.jeevantech.payroll.dto.response.PagedResponse;
import com.jeevantech.payroll.dto.salary.overtime.*;
import com.jeevantech.payroll.entity.employee.EmpJobDetail;
import com.jeevantech.payroll.entity.employee.EmpMaster;
import com.jeevantech.payroll.entity.master.MasterCompany;
import com.jeevantech.payroll.entity.master.MasterRateMultiplier;
import com.jeevantech.payroll.entity.master.MasterSalaryCategory;
import com.jeevantech.payroll.entity.salary.EmpOvertimeCalculation;
import com.jeevantech.payroll.entity.salary.EmpSalaryAssignment;
import com.jeevantech.payroll.entity.tams.EmpAttendDailySummary;
import com.jeevantech.payroll.entity.tams.EmpOvertime;
import com.jeevantech.payroll.exception.ResourceNotFoundException;
import com.jeevantech.payroll.exception.ValidationException;
import com.jeevantech.payroll.repository.employee.EmpMasterRepository;
import com.jeevantech.payroll.repository.master.MasterCompanyRepository;
import com.jeevantech.payroll.repository.master.MasterRateMultiplierRepository;
import com.jeevantech.payroll.repository.salary.EmpOvertimeCalculationRepository;
import com.jeevantech.payroll.repository.salary.EmpSalaryAssignmentRepository;
import com.jeevantech.payroll.repository.tams.EmpAttendDailySummaryRepository;
import com.jeevantech.payroll.repository.tams.EmpOvertimeRepository;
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
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.*;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Slf4j
public class OvertimeCalculationServiceImpl implements com.jeevantech.payroll.service.salary.OvertimeCalculationService {

    private final EmpOvertimeCalculationRepository overtimeCalculationRepository;
    private final EmpMasterRepository empMasterRepository;
    private final MasterCompanyRepository companyRepository;
    private final EmpSalaryAssignmentRepository salaryAssignmentRepository;
    private final MasterRateMultiplierRepository rateMultiplierRepository;
    private final EmpAttendDailySummaryRepository dailySummaryRepository;
    private final EmpOvertimeRepository empOvertimeRepository;
    private final com.jeevantech.payroll.service.attendance.OvertimeEligibilityPolicy overtimeEligibility;
    /** Overtime pay is only worked out on attendance that has been finalized (guided payroll process). */
    private final com.jeevantech.payroll.service.process.PayrollPrerequisiteGuard prerequisiteGuard;

    @Override
    @Transactional
    public PagedResponse<OvertimeCalculationResponse> getOvertimeList(
            Integer companyId,
            Integer calculationYear,
            Integer calculationMonth,
            Integer branchId,
            Integer divisionId,
            Integer departmentId,
            Integer designationId,
            Integer salaryCategoryId,
            String gender,
            Integer accommodationId,
            String searchTerm,
            String status,
            BigDecimal minOvertimeHours,
            Pageable pageable) {

        if (companyId == null) {
            List<MasterCompany> allCompanies = companyRepository.findAll();
            if (!allCompanies.isEmpty()) {
                companyId = allCompanies.get(0).getCompanyId();
            } else {
                throw new ValidationException("Company ID is required");
            }
        }

        YearMonth now = YearMonth.now();
        if (calculationYear == null) {
            calculationYear = now.getYear();
        }
        if (calculationMonth == null) {
            calculationMonth = now.getMonthValue();
        }

        // Always sync overtime calculations directly with emp_attend_daily_summary table
        try {
            calculateOrSyncOvertime(OvertimeCalculationRequest.builder()
                    .companyId(companyId)
                    .calculationYear(calculationYear)
                    .calculationMonth(calculationMonth)
                    .build());
        } catch (Exception e) {
            log.warn("Auto-sync overtime from emp_attend_daily_summary failed for company {} year {} month {}: {}",
                    companyId, calculationYear, calculationMonth, e.getMessage());
        }

        final Integer finalCompanyId = companyId;
        final Integer finalYear = calculationYear;
        final Integer finalMonth = calculationMonth;

        Specification<EmpOvertimeCalculation> spec = (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();

            predicates.add(cb.equal(root.get("company").get("companyId"), finalCompanyId));
            predicates.add(cb.equal(root.get("calculationYear"), finalYear));
            predicates.add(cb.equal(root.get("calculationMonth"), finalMonth));
            predicates.add(cb.isFalse(root.get("isRemoved")));

            Join<EmpOvertimeCalculation, EmpMaster> empJoin = root.join("employee", JoinType.INNER);
            Join<EmpMaster, EmpJobDetail> jobJoin = empJoin.join("jobDetail", JoinType.LEFT);

            if (branchId != null) {
                predicates.add(cb.equal(jobJoin.join("branch", JoinType.LEFT).get("branchId"), branchId));
            }
            if (divisionId != null) {
                predicates.add(cb.equal(jobJoin.join("division", JoinType.LEFT).get("lookupId"), divisionId));
            }
            if (departmentId != null) {
                predicates.add(cb.equal(jobJoin.join("department", JoinType.LEFT).get("lookupId"), departmentId));
            }
            if (designationId != null) {
                predicates.add(cb.equal(jobJoin.join("designation", JoinType.LEFT).get("lookupId"), designationId));
            }
            if (salaryCategoryId != null) {
                predicates.add(cb.equal(root.get("salaryCategory").get("id"), salaryCategoryId));
            }
            com.jeevantech.payroll.util.EmployeeFilterPredicates.addGender(predicates, cb, empJoin, gender);
            com.jeevantech.payroll.util.EmployeeFilterPredicates.addAccommodation(predicates, cb, jobJoin, accommodationId);
            if (status != null && !status.isBlank()) {
                predicates.add(cb.equal(cb.upper(root.get("status")), status.trim().toUpperCase()));
            }
            if (minOvertimeHours != null && minOvertimeHours.compareTo(BigDecimal.ZERO) > 0) {
                // If filtering by default 1.0 hour, include records with ~1 hour (55+ mins / 0.90 hrs) so 59-min records are included
                BigDecimal filterThreshold = minOvertimeHours.compareTo(BigDecimal.ONE) == 0
                        ? new BigDecimal("0.90")
                        : minOvertimeHours;
                predicates.add(cb.greaterThanOrEqualTo(root.get("overtimeHours"), filterThreshold));
            }
            if (searchTerm != null && !searchTerm.isBlank()) {
                String likeTerm = "%" + searchTerm.trim().toLowerCase() + "%";
                Predicate nameLike = cb.like(cb.lower(empJoin.get("empName")), likeTerm);
                Predicate noLike = cb.like(cb.lower(empJoin.get("empNo")), likeTerm);
                predicates.add(cb.or(nameLike, noLike));
            }

            return cb.and(predicates.toArray(new Predicate[0]));
        };

        Page<EmpOvertimeCalculation> pageData = overtimeCalculationRepository.findAll(spec, pageable);
        List<OvertimeCalculationResponse> content = pageData.getContent().stream()
                .map(this::mapToResponse)
                .collect(Collectors.toList());

        return PagedResponse.from(pageData, content);
    }

    @Override
    @Transactional
    public int calculateOrSyncOvertime(OvertimeCalculationRequest request) {
        Integer companyId = request.getCompanyId();
        Integer year = request.getCalculationYear();
        Integer month = request.getCalculationMonth();

        log.info("Starting Overtime Calculation sync for companyId: {}, year: {}, month: {}", companyId, year, month);

        MasterCompany company = companyRepository.findById(companyId)
                .orElseThrow(() -> new ResourceNotFoundException("Company", "companyId", companyId));

        List<EmpMaster> employees = empMasterRepository.findActiveByCompanyIdForBonus(companyId);
        if (request.getEmpNos() != null && !request.getEmpNos().isEmpty()) {
            Set<String> filter = new HashSet<>(request.getEmpNos());
            employees = employees.stream().filter(e -> filter.contains(e.getEmpNo())).collect(Collectors.toList());
        }

        if (employees.isEmpty()) {
            log.info("No active employees found for company {} overtime calculation", companyId);
            return 0;
        }

        List<String> empNos = employees.stream().map(EmpMaster::getEmpNo).collect(Collectors.toList());
        LocalDate startDate = LocalDate.of(year, month, 1);
        LocalDate endDate = startDate.plusMonths(1).minusDays(1);

        // 1. Fetch active salary assignments
        List<EmpSalaryAssignment> assignments = salaryAssignmentRepository.findActiveForPayroll(empNos, "ACTIVE");
        Map<String, EmpSalaryAssignment> assignmentMap = assignments.stream()
                .collect(Collectors.toMap(a -> a.getEmployee().getEmpNo(), a -> a, (a, b) -> a));

        // 2. Fetch Rate Multipliers configured for Overtime
        List<MasterRateMultiplier> otMultipliers = rateMultiplierRepository.findBySalaryCategoryAndStatus("Overtime", 1);
        Map<Integer, String> catMultiplierMap = new HashMap<>();
        String fallbackMultiplier = "1X";
        for (MasterRateMultiplier m : otMultipliers) {
            if (m.getMultiplier() != null && !m.getMultiplier().isBlank()) {
                if (m.getMasterSalaryCategory() != null) {
                    catMultiplierMap.put(m.getMasterSalaryCategory().getId(), m.getMultiplier());
                } else {
                    fallbackMultiplier = m.getMultiplier();
                }
            }
        }

        // 3. Fetch day-wise attendance summaries for overtime minutes
        List<EmpAttendDailySummary> dailySummaries = dailySummaryRepository.findByEmployeeInAndMonth(empNos, year, month);
        Map<String, List<EmpAttendDailySummary>> dailyMap = dailySummaries.stream()
                .collect(Collectors.groupingBy(s -> s.getEmployee().getEmpNo()));

        // Approved extra for task and machine work is not on the daily summary; it is merged in per day.
        Map<String, Map<LocalDate, Integer>> workMinutes = approvedWorkMinutes(empNos, startDate, endDate);

        // 4. Load existing calculation records
        List<EmpOvertimeCalculation> existingList = overtimeCalculationRepository
                .findByCompany_CompanyIdAndCalculationYearAndCalculationMonth(companyId, year, month);
        Map<String, EmpOvertimeCalculation> existingMap = existingList.stream()
                .collect(Collectors.toMap(c -> c.getEmployee().getEmpNo(), c -> c, (a, b) -> a));

        List<EmpOvertimeCalculation> toSave = new ArrayList<>();
        Set<String> inRun = prerequisiteGuard.inPayrollRun(String.format("%04d-%02d", year, month), empNos);

        for (EmpMaster emp : employees) {
            String empNo = emp.getEmpNo();
            // A saved payment is what the employee signs for and is paid: nothing recalculates it.
            if (inRun.contains(empNo) || isLocked(existingMap.get(empNo))) {
                continue;
            }
            EmpSalaryAssignment assignment = assignmentMap.get(empNo);
            EmpJobDetail job = emp.getJobDetail();

            MasterSalaryCategory salaryCat = assignment != null && assignment.getSalaryCategory() != null
                    ? assignment.getSalaryCategory()
                    : (job != null ? job.getSalaryCategory() : null);

            String catName = salaryCat != null ? salaryCat.getCategoryName() : "Worker";
            boolean isStaff = catName != null && catName.trim().toLowerCase().contains("staff");

            // Base Salary
            BigDecimal baseSalary = BigDecimal.ZERO;
            if (assignment != null && assignment.getBasicSalary() != null) {
                baseSalary = assignment.getBasicSalary();
            } else if (job != null && job.getBasicSalary() != null) {
                baseSalary = job.getBasicSalary();
            } else if (job != null && job.getCtc() != null) {
                baseSalary = job.getCtc();
            }

            // Daily Salary:
            // For Worker: baseSalary is day-wise salary
            // For Staff: one-day salary = monthly salary / 30
            BigDecimal dailySalary;
            if (isStaff) {
                dailySalary = baseSalary.divide(BigDecimal.valueOf(30), 2, RoundingMode.HALF_UP);
            } else {
                dailySalary = baseSalary;
            }

            // Working Hours Per Day (from MasterSalaryCategory or default to 8.00)
            BigDecimal workingHours = (salaryCat != null && salaryCat.getWorkingHours() != null && salaryCat.getWorkingHours().compareTo(BigDecimal.ZERO) > 0)
                    ? salaryCat.getWorkingHours()
                    : BigDecimal.valueOf(8.00);

            // 1-Hour Salary = Daily Salary / Working Hours
            BigDecimal hourlySalary = workingHours.compareTo(BigDecimal.ZERO) > 0
                    ? dailySalary.divide(workingHours, 2, RoundingMode.HALF_UP)
                    : BigDecimal.ZERO;

            // Overtime is the daily summary's overtime_mins, or a day's approved work extra where that is more
            Map<LocalDate, Integer> dayMinutes = new HashMap<>();
            for (EmpAttendDailySummary ds : dailyMap.getOrDefault(empNo, Collections.<EmpAttendDailySummary>emptyList())) {
                if (ds != null && ds.getOvertimeMins() != null && ds.getOvertimeMins() > 0) {
                    // The engine and the corrections already keep it off a Staff or Trainee working
                    // day; this is the last line, so a day not yet recomputed is not paid either.
                    if (overtimeEligibility != null
                            && !overtimeEligibility.earnsOvertime(salaryCat, ds.getAttendDate(), ds.getStatus())) {
                        continue;
                    }
                    dayMinutes.merge(ds.getAttendDate(), ds.getOvertimeMins(), Integer::sum);
                }
            }
            workMinutes.getOrDefault(empNo, Map.of())
                    .forEach((date, mins) -> dayMinutes.merge(date, mins, Math::max));
            int totalOtMins = dayMinutes.values().stream().mapToInt(Integer::intValue).sum();

            BigDecimal otHours = BigDecimal.valueOf(totalOtMins)
                    .divide(BigDecimal.valueOf(60), 2, RoundingMode.HALF_UP);

            // Rate Multiplier
            String rateMultiplierStr = request.getRateMultiplierOverride();
            if (rateMultiplierStr == null || rateMultiplierStr.isBlank()) {
                Integer catId = salaryCat != null ? salaryCat.getId() : null;
                rateMultiplierStr = catId != null && catMultiplierMap.containsKey(catId)
                        ? catMultiplierMap.get(catId)
                        : fallbackMultiplier;
            }
            if (rateMultiplierStr == null || rateMultiplierStr.isBlank()) {
                rateMultiplierStr = "1X";
            }
            rateMultiplierStr = rateMultiplierStr.toUpperCase();

            BigDecimal multiplierValue = BigDecimal.ONE;
            try {
                String clean = rateMultiplierStr.replaceAll("[^0-9.]", "");
                multiplierValue = new BigDecimal(clean);
            } catch (Exception ex) {
                multiplierValue = BigDecimal.ONE;
            }

            // Calculated Overtime Amount = Hourly Salary * OT Hours * Multiplier
            BigDecimal otAmount = hourlySalary.multiply(otHours).multiply(multiplierValue).setScale(2, RoundingMode.HALF_UP);

            EmpOvertimeCalculation record = existingMap.get(empNo);
            if (record == null) {
                record = EmpOvertimeCalculation.builder()
                        .employee(emp)
                        .company(company)
                        .calculationYear(year)
                        .calculationMonth(month)
                        .status("PENDING")
                        .isSaved(false)
                        .paidAmount(BigDecimal.ZERO)
                        .build();
            }

            record.setSalaryCategory(salaryCat);
            record.setSalaryCategoryName(catName);
            record.setSalaryType(isStaff ? "STAFF" : "WORKER");
            record.setBaseSalary(baseSalary);
            record.setDailySalary(dailySalary);
            record.setWorkingHoursPerDay(workingHours);
            record.setHourlySalary(hourlySalary);
            record.setOvertimeMinutes(totalOtMins);
            record.setOvertimeHours(otHours);
            record.setRateMultiplier(rateMultiplierStr);
            record.setMultiplierValue(multiplierValue);
            record.setOvertimeAmount(otAmount);

            toSave.add(record);
        }

        overtimeCalculationRepository.saveAll(toSave);
        log.info("Saved/updated {} overtime calculation records", toSave.size());
        return toSave.size();
    }

    @Override
    @Transactional
    public List<OvertimeCalculationResponse> calculateSelectedPayout(OvertimePayoutRequest request) {
        prerequisiteGuard.assertNotInPayrollRun(request.getCalculationYear(), request.getCalculationMonth(),
                request.getEmpNos(), "overtime pay");
        prerequisiteGuard.assertAttendanceFinalized(request.getCalculationYear(), request.getCalculationMonth(),
                request.getEmpNos(), "overtime pay");
        List<EmpOvertimeCalculation> records = overtimeCalculationRepository
                .findDetailedByCompanyAndYearAndMonthAndEmpNos(
                        request.getCompanyId(),
                        request.getCalculationYear(),
                        request.getCalculationMonth(),
                        request.getEmpNos())
                .stream()
                .filter(rec -> !isLocked(rec))
                .collect(Collectors.toList());

        for (EmpOvertimeCalculation rec : records) {
            if (request.getRateMultiplier() != null && !request.getRateMultiplier().isBlank()) {
                String multStr = request.getRateMultiplier().toUpperCase();
                rec.setRateMultiplier(multStr);
                try {
                    rec.setMultiplierValue(new BigDecimal(multStr.replaceAll("[^0-9.]", "")));
                } catch (Exception ignored) {
                    rec.setMultiplierValue(BigDecimal.ONE);
                }
            }

            BigDecimal hourly = rec.getHourlySalary() != null ? rec.getHourlySalary() : BigDecimal.ZERO;
            BigDecimal otHours = rec.getOvertimeHours() != null ? rec.getOvertimeHours() : BigDecimal.ZERO;
            BigDecimal mult = rec.getMultiplierValue() != null ? rec.getMultiplierValue() : BigDecimal.ONE;

            BigDecimal calcAmt = hourly.multiply(otHours).multiply(mult).setScale(2, RoundingMode.HALF_UP);
            rec.setOvertimeAmount(calcAmt);
            rec.setStatus("CALCULATED");
            rec.setCalculationDate(LocalDateTime.now());
        }

        List<EmpOvertimeCalculation> saved = overtimeCalculationRepository.saveAll(records);
        return saved.stream().map(this::mapToResponse).collect(Collectors.toList());
    }

    @Override
    @Transactional
    public List<OvertimeCalculationResponse> saveCalculatedOvertime(OvertimeSaveRequest request) {
        prerequisiteGuard.assertNotInPayrollRun(request.getCalculationYear(), request.getCalculationMonth(),
                request.getEmpNos(), "overtime pay");
        prerequisiteGuard.assertAttendanceFinalized(request.getCalculationYear(), request.getCalculationMonth(),
                request.getEmpNos(), "overtime pay");
        List<EmpOvertimeCalculation> records = overtimeCalculationRepository
                .findDetailedByCompanyAndYearAndMonthAndEmpNos(
                        request.getCompanyId(),
                        request.getCalculationYear(),
                        request.getCalculationMonth(),
                        request.getEmpNos())
                .stream()
                .filter(rec -> !isLocked(rec))
                .collect(Collectors.toList());

        for (EmpOvertimeCalculation rec : records) {
            BigDecimal amt = rec.getOvertimeAmount() != null ? rec.getOvertimeAmount() : BigDecimal.ZERO;
            rec.setPaidAmount(amt);
            rec.setIsSaved(true);
            rec.setStatus("SAVED");
            rec.setCalculationDate(LocalDateTime.now());
        }

        List<EmpOvertimeCalculation> saved = overtimeCalculationRepository.saveAll(records);
        return saved.stream().map(this::mapToResponse).collect(Collectors.toList());
    }

    @Override
    @Transactional
    public List<OvertimeCalculationResponse> resetPayout(OvertimePayoutRequest request) {
        prerequisiteGuard.assertNotInPayrollRun(request.getCalculationYear(), request.getCalculationMonth(),
                request.getEmpNos(), "overtime pay");
        List<EmpOvertimeCalculation> records = overtimeCalculationRepository
                .findDetailedByCompanyAndYearAndMonthAndEmpNos(
                        request.getCompanyId(),
                        request.getCalculationYear(),
                        request.getCalculationMonth(),
                        request.getEmpNos());

        for (EmpOvertimeCalculation rec : records) {
            rec.setPaidAmount(BigDecimal.ZERO);
            rec.setIsSaved(false);
            rec.setStatus("PENDING");
            rec.setCalculationDate(null);
        }

        List<EmpOvertimeCalculation> saved = overtimeCalculationRepository.saveAll(records);
        return saved.stream().map(this::mapToResponse).collect(Collectors.toList());
    }

    @Override
    @Transactional
    public void deleteOvertimeCalculation(Long id) {
        EmpOvertimeCalculation rec = overtimeCalculationRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("EmpOvertimeCalculation", "id", id));
        prerequisiteGuard.assertNotInPayrollRun(rec.getCalculationYear(), rec.getCalculationMonth(),
                java.util.List.of(rec.getEmployee().getEmpNo()), "overtime pay");
        assertNoneLocked(List.of(rec));
        rec.setIsRemoved(true);
        overtimeCalculationRepository.save(rec);
        log.info("Deleted overtime calculation record id: {}", id);
    }

    @Override
    @Transactional
    public int deleteOvertimeCalculationsBatch(OvertimeDeleteRequest request) {
        if (request.getIds() != null && !request.getIds().isEmpty()) {
            List<EmpOvertimeCalculation> records = overtimeCalculationRepository.findAllById(request.getIds());
            for (EmpOvertimeCalculation r : records) {
                prerequisiteGuard.assertNotInPayrollRun(r.getCalculationYear(), r.getCalculationMonth(),
                        java.util.List.of(r.getEmployee().getEmpNo()), "overtime pay");
            }
            assertNoneLocked(records);
            remove(records);
            log.info("Batch deleted {} overtime calculation records by IDs", records.size());
            return records.size();
        }
        if (request.getEmpNos() != null && !request.getEmpNos().isEmpty()
                && request.getCompanyId() != null && request.getCalculationYear() != null && request.getCalculationMonth() != null) {
            List<EmpOvertimeCalculation> records = overtimeCalculationRepository
                    .findDetailedByCompanyAndYearAndMonthAndEmpNos(
                            request.getCompanyId(), request.getCalculationYear(), request.getCalculationMonth(), request.getEmpNos());
            prerequisiteGuard.assertNotInPayrollRun(request.getCalculationYear(), request.getCalculationMonth(),
                    request.getEmpNos(), "overtime pay");
            assertNoneLocked(records);
            remove(records);
            log.info("Batch deleted {} overtime calculation records by empNos", records.size());
            return records.size();
        }
        return 0;
    }

    @Override
    @Transactional(readOnly = true)
    public OvertimeDaywiseDetailResponse getDaywiseOvertimeDetails(Long id) {
        EmpOvertimeCalculation calc = overtimeCalculationRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Overtime Calculation", "id", id));

        EmpMaster emp = calc.getEmployee();
        String empNo = emp.getEmpNo();
        Integer year = calc.getCalculationYear();
        Integer month = calc.getCalculationMonth();

        LocalDate startDate = LocalDate.of(year, month, 1);
        int daysInMonth = startDate.lengthOfMonth();
        LocalDate endDate = LocalDate.of(year, month, daysInMonth);

        List<EmpAttendDailySummary> dailies = dailySummaryRepository.findByEmployeeAndMonth(empNo, year, month);
        Map<LocalDate, EmpAttendDailySummary> dailyMap = dailies.stream()
                .collect(Collectors.toMap(EmpAttendDailySummary::getAttendDate, d -> d, (a, b) -> a));

        List<EmpOvertime> otRequests = empOvertimeRepository.findByEmployeeAndDateRange(empNo, startDate, endDate);
        Map<LocalDate, EmpOvertime> otReqMap = otRequests.stream()
                .collect(Collectors.toMap(EmpOvertime::getOvertimeDate, o -> o, (a, b) -> a));

        Map<LocalDate, Integer> workMinutes = approvedWorkMinutes(List.of(empNo), startDate, endDate)
                .getOrDefault(empNo, Map.of());

        BigDecimal hourlyRate = calc.getHourlySalary() != null ? calc.getHourlySalary() : BigDecimal.ZERO;
        BigDecimal multVal = calc.getMultiplierValue() != null ? calc.getMultiplierValue() : BigDecimal.ONE;

        List<OvertimeDaywiseDetailResponse.DayRecord> dayRecords = new ArrayList<>();
        BigDecimal totalDayOtHours = BigDecimal.ZERO;
        BigDecimal totalDayOtAmt = BigDecimal.ZERO;
        int totalMonthOtMins = 0;

        BigDecimal stdHours = (calc.getWorkingHoursPerDay() != null && calc.getWorkingHoursPerDay().compareTo(BigDecimal.ZERO) > 0)
                ? calc.getWorkingHoursPerDay()
                : BigDecimal.valueOf(8.00);

        for (int d = 1; d <= daysInMonth; d++) {
            LocalDate date = LocalDate.of(year, month, d);
            EmpAttendDailySummary ds = dailyMap.get(date);

            BigDecimal workHours = BigDecimal.ZERO;
            if (ds != null && ds.getTotalWorkHours() != null && ds.getTotalWorkHours().compareTo(BigDecimal.ZERO) > 0) {
                workHours = ds.getTotalWorkHours();
            } else if (ds != null && ds.getFirstInTime() != null && ds.getLastOutTime() != null) {
                long mins = java.time.temporal.ChronoUnit.MINUTES.between(ds.getFirstInTime(), ds.getLastOutTime());
                if (mins < 0) mins += 24 * 60;
                workHours = BigDecimal.valueOf(mins).divide(BigDecimal.valueOf(60), 2, RoundingMode.HALF_UP);
            }

            // The daily summary's overtime_mins, or the approved work extra where that is more
            int otMins = Math.max(
                    ds != null && ds.getOvertimeMins() != null ? Math.max(0, ds.getOvertimeMins()) : 0,
                    workMinutes.getOrDefault(date, 0));
            BigDecimal otHrs = BigDecimal.valueOf(otMins).divide(BigDecimal.valueOf(60), 2, RoundingMode.HALF_UP);

            BigDecimal dayAmt = hourlyRate.multiply(otHrs).multiply(multVal).setScale(2, RoundingMode.HALF_UP);

            totalMonthOtMins += otMins;
            totalDayOtHours = totalDayOtHours.add(otHrs);
            totalDayOtAmt = totalDayOtAmt.add(dayAmt);

            dayRecords.add(OvertimeDaywiseDetailResponse.DayRecord.builder()
                    .date(date)
                    .dayOfWeek(date.getDayOfWeek().toString())
                    .shiftCode(ds != null && ds.getShift() != null ? ds.getShift().getShiftCode() : "-")
                    .shiftName(ds != null && ds.getShift() != null ? ds.getShift().getShiftName() : "-")
                    .inTime(ds != null ? ds.getFirstInTime() : null)
                    .outTime(ds != null ? ds.getLastOutTime() : null)
                    .totalWorkHours(workHours)
                    .overtimeMinutes(otMins)
                    .overtimeHours(otHrs)
                    .rateMultiplier(calc.getRateMultiplier())
                    .dailyOvertimeAmount(dayAmt)
                    .attendanceStatus(ds != null && ds.getStatus() != null ? ds.getStatus() : null)
                    .build());
        }

        EmpJobDetail job = emp.getJobDetail();
        return OvertimeDaywiseDetailResponse.builder()
                .empNo(empNo)
                .empName(emp.getEmpName())
                .department(job != null && job.getDepartment() != null ? job.getDepartment().getLookupValue() : "-")
                .designation(job != null && job.getDesignation() != null ? job.getDesignation().getLookupValue() : "-")
                .branchName(job != null && job.getBranch() != null ? job.getBranch().getBranchName() : "-")
                .salaryCategoryName(calc.getSalaryCategoryName())
                .salaryType(calc.getSalaryType())
                .year(year)
                .month(month)
                .baseSalary(calc.getBaseSalary())
                .dailySalary(calc.getDailySalary())
                .workingHoursPerDay(calc.getWorkingHoursPerDay())
                .hourlySalary(hourlyRate)
                .totalOvertimeHours(BigDecimal.valueOf(totalMonthOtMins).divide(BigDecimal.valueOf(60), 2, RoundingMode.HALF_UP))
                .rateMultiplier(calc.getRateMultiplier())
                .multiplierValue(multVal)
                .totalOvertimeAmount(totalDayOtAmt)
                .dayRecords(dayRecords)
                .build();
    }

    @Override
    @Transactional
    public void restoreRemoved(Integer companyId, Integer year, Integer month) {
        List<EmpOvertimeCalculation> removed = overtimeCalculationRepository
                .findByCompany_CompanyIdAndCalculationYearAndCalculationMonth(companyId, year, month)
                .stream()
                .filter(r -> Boolean.TRUE.equals(r.getIsRemoved()))
                .collect(Collectors.toList());
        removed.forEach(r -> r.setIsRemoved(false));
        overtimeCalculationRepository.saveAll(removed);
    }

    /** The row is kept, so that the next sync does not create it again. */
    private void remove(List<EmpOvertimeCalculation> records) {
        records.forEach(r -> r.setIsRemoved(true));
        overtimeCalculationRepository.saveAll(records);
    }

    /** A saved payment stays as it is until it is reset. */
    private Map<String, Map<LocalDate, Integer>> approvedWorkMinutes(List<String> empNos, LocalDate from, LocalDate to) {
        Map<String, Map<LocalDate, Integer>> byEmp = new HashMap<>();
        for (Object[] row : empOvertimeRepository.findApprovedWorkMinutes(empNos, from, to)) {
            byEmp.computeIfAbsent((String) row[0], k -> new HashMap<>())
                    .merge((LocalDate) row[1], ((Number) row[2]).intValue(), Integer::sum);
        }
        return byEmp;
    }

    private static boolean isLocked(EmpOvertimeCalculation record) {
        return record != null && Boolean.TRUE.equals(record.getIsSaved());
    }

    private static void assertNoneLocked(List<EmpOvertimeCalculation> records) {
        String saved = records.stream()
                .filter(OvertimeCalculationServiceImpl::isLocked)
                .map(r -> r.getEmployee().getEmpNo())
                .collect(Collectors.joining(", "));
        if (!saved.isEmpty()) {
            throw new ValidationException("Overtime payment is already saved for " + saved + ". It cannot be deleted.");
        }
    }

    private OvertimeCalculationResponse mapToResponse(EmpOvertimeCalculation entity) {
        EmpMaster emp = entity.getEmployee();
        EmpJobDetail job = emp != null ? emp.getJobDetail() : null;

        return OvertimeCalculationResponse.builder()
                .id(entity.getId())
                .empNo(emp != null ? emp.getEmpNo() : null)
                .empName(emp != null ? emp.getEmpName() : null)
                .division(job != null && job.getDivision() != null ? job.getDivision().getLookupValue() : "-")
                .department(job != null && job.getDepartment() != null ? job.getDepartment().getLookupValue() : "-")
                .designation(job != null && job.getDesignation() != null ? job.getDesignation().getLookupValue() : "-")
                .branchName(job != null && job.getBranch() != null ? job.getBranch().getBranchName() : "-")
                .companyName(entity.getCompany() != null ? entity.getCompany().getCompanyName() : null)
                .companyId(entity.getCompany() != null ? entity.getCompany().getCompanyId() : null)
                .salaryCategoryId(entity.getSalaryCategory() != null ? entity.getSalaryCategory().getId() : null)
                .salaryCategoryName(entity.getSalaryCategoryName())
                .salaryType(entity.getSalaryType())
                .calculationYear(entity.getCalculationYear())
                .calculationMonth(entity.getCalculationMonth())
                .baseSalary(entity.getBaseSalary())
                .dailySalary(entity.getDailySalary())
                .workingHoursPerDay(entity.getWorkingHoursPerDay())
                .hourlySalary(entity.getHourlySalary())
                .overtimeMinutes(entity.getOvertimeMinutes())
                .overtimeHours(entity.getOvertimeHours())
                .rateMultiplier(entity.getRateMultiplier())
                .multiplierValue(entity.getMultiplierValue())
                .overtimeAmount(entity.getOvertimeAmount())
                .paidAmount(entity.getPaidAmount())
                .status(entity.getStatus())
                .isSaved(entity.getIsSaved())
                .calculationDate(entity.getCalculationDate())
                .remarks(entity.getRemarks())
                .build();
    }
}
