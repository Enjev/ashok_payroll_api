package com.jeevantech.payroll.service.attendance.impl;

import com.jeevantech.payroll.dto.request.leave.EarnedLeaveFilterRequest;
import com.jeevantech.payroll.dto.request.leave.EarnedLeavePayoutRequest;
import com.jeevantech.payroll.dto.request.leave.UpdateEarnedLeaveRequest;
import com.jeevantech.payroll.dto.response.PagedResponse;
import com.jeevantech.payroll.dto.response.leave.EarnedLeaveHistoryResponse;
import com.jeevantech.payroll.dto.response.leave.EarnedLeaveMonthDetailDTO;
import com.jeevantech.payroll.dto.response.leave.EarnedLeaveSummaryResponse;
import com.jeevantech.payroll.entity.employee.EmpContactDetail;
import com.jeevantech.payroll.entity.employee.EmpJobDetail;
import com.jeevantech.payroll.entity.employee.EmpMaster;
import com.jeevantech.payroll.entity.salary.EmpSalaryAssignment;
import com.jeevantech.payroll.entity.tams.EmpAttendDailySummary;
import com.jeevantech.payroll.entity.tams.EmpAttendMonthlySummary;
import com.jeevantech.payroll.repository.tams.EmpAttendDailySummaryRepository;
import com.jeevantech.payroll.entity.tams.EmpEarnedLeaveCalculation;
import com.jeevantech.payroll.exception.ResourceNotFoundException;
import com.jeevantech.payroll.repository.employee.EmpMasterRepository;
import com.jeevantech.payroll.repository.salary.EmpSalaryAssignmentRepository;
import com.jeevantech.payroll.repository.tams.EmpAttendMonthlySummaryRepository;
import com.jeevantech.payroll.repository.tams.EmpEarnedLeaveCalculationRepository;
import com.jeevantech.payroll.service.attendance.EarnedLeaveService;
import jakarta.persistence.criteria.Join;
import jakarta.persistence.criteria.JoinType;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import jakarta.persistence.criteria.Subquery;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Month;
import java.util.*;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Slf4j
public class EarnedLeaveServiceImpl implements EarnedLeaveService {

    private final EmpEarnedLeaveCalculationRepository calculationRepository;
    private final EmpAttendMonthlySummaryRepository monthlySummaryRepository;
    private final EmpMasterRepository empMasterRepository;
    private final EmpSalaryAssignmentRepository salaryAssignmentRepository;
    private final EmpAttendDailySummaryRepository dailySummaryRepository;

    private static final BigDecimal EL_FACTOR = BigDecimal.valueOf(20);
    private static final BigDecimal ELIGIBLE_PRESENT_DAYS_THRESHOLD = BigDecimal.valueOf(19);
    private static final BigDecimal WORKING_DAYS_THRESHOLD = BigDecimal.valueOf(240);

    @Override
    @Transactional
    public PagedResponse<EarnedLeaveSummaryResponse> getPagedEarnedLeaves(EarnedLeaveFilterRequest request) {
        Integer year = request.getYear();
        if (year == null) {
            year = java.time.LocalDate.now().getYear();
        }

        final Integer selectedYear = year;

        // Auto-seed/calculate if no records exist for this year yet (Batch: ~150ms)
        if (!calculationRepository.existsByCalculationYear(selectedYear)) {
            try {
                syncOrCalculateEarnedLeaves(selectedYear);
            } catch (Exception e) {
                log.warn("Auto-sync for EL year {} failed: {}", selectedYear, e.getMessage());
            }
        }

        Pageable pageable = PageRequest.of(
                Math.max(0, request.getPage()),
                request.getSize() > 0 ? request.getSize() : 10,
                Sort.by(Sort.Direction.ASC, "employee.empNo")
        );

        Specification<EmpEarnedLeaveCalculation> spec = (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            predicates.add(cb.equal(root.get("calculationYear"), selectedYear));

            Join<EmpEarnedLeaveCalculation, EmpMaster> empJoin = root.join("employee", JoinType.INNER);

            if (request.getSearchTerm() != null && !request.getSearchTerm().trim().isEmpty()) {
                String term = "%" + request.getSearchTerm().trim().toLowerCase() + "%";
                Predicate empNoMatch = cb.like(cb.lower(empJoin.get("empNo")), term);
                Predicate empNameMatch = cb.like(cb.lower(empJoin.get("empName")), term);
                predicates.add(cb.or(empNoMatch, empNameMatch));
            }

            // Join jobDetail for branch, division, department, designation, category filters
            Integer catFilterId = request.getEffectiveCategoryId();
            com.jeevantech.payroll.util.EmployeeFilterPredicates.addGender(predicates, cb, empJoin, request.getGender());
            if (request.getBranchId() != null || request.getDivisionId() != null
                    || request.getDepartmentId() != null || request.getDesignationId() != null
                    || request.getAccommodationId() != null
                    || catFilterId != null) {
                Join<EmpMaster, EmpJobDetail> jobJoin = empJoin.join("jobDetail", JoinType.LEFT);
                com.jeevantech.payroll.util.EmployeeFilterPredicates.addAccommodation(predicates, cb, jobJoin, request.getAccommodationId());
                if (request.getBranchId() != null) {
                    predicates.add(cb.equal(jobJoin.join("branch", JoinType.LEFT).get("branchId"), request.getBranchId()));
                }
                if (request.getDivisionId() != null) {
                    predicates.add(cb.equal(jobJoin.join("division", JoinType.LEFT).get("lookupId"), request.getDivisionId()));
                }
                if (request.getDepartmentId() != null) {
                    predicates.add(cb.equal(jobJoin.join("department", JoinType.LEFT).get("lookupId"), request.getDepartmentId()));
                }
                if (request.getDesignationId() != null) {
                    predicates.add(cb.equal(jobJoin.join("designation", JoinType.LEFT).get("lookupId"), request.getDesignationId()));
                }
                if (catFilterId != null) {
                    Subquery<String> saSubquery = query.subquery(String.class);
                    Root<EmpSalaryAssignment> saRoot = saSubquery.from(EmpSalaryAssignment.class);
                    saSubquery.select(saRoot.get("employee").get("empNo"))
                            .where(
                                    cb.equal(saRoot.get("salaryCategory").get("id"), catFilterId),
                                    cb.equal(saRoot.get("status"), "ACTIVE"),
                                    cb.isNull(saRoot.get("effectiveTo"))
                            );
                    predicates.add(cb.or(
                            cb.equal(jobJoin.join("salaryCategory", JoinType.LEFT).get("id"), catFilterId),
                            empJoin.get("empNo").in(saSubquery)
                    ));
                }
            }

            if ("ELIGIBLE".equalsIgnoreCase(request.getEligibilityStatus())) {
                predicates.add(cb.greaterThanOrEqualTo(root.get("totalWorkingDays"), WORKING_DAYS_THRESHOLD));
            } else if ("INELIGIBLE".equalsIgnoreCase(request.getEligibilityStatus())) {
                predicates.add(cb.lessThan(root.get("totalWorkingDays"), WORKING_DAYS_THRESHOLD));
            }

            return cb.and(predicates.toArray(new Predicate[0]));
        };

        Page<EmpEarnedLeaveCalculation> page = calculationRepository.findAll(spec, pageable);
        List<EarnedLeaveSummaryResponse> responseList = page.getContent().stream()
                .map(this::mapToSummaryResponse)
                .collect(Collectors.toList());

        return PagedResponse.<EarnedLeaveSummaryResponse>builder()
                .content(responseList)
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
    @Transactional
    public int syncOrCalculateEarnedLeaves(Integer year) {
        log.info("Starting optimized Earned Leave calculation sync for year {}", year);
        List<EmpMaster> employees = empMasterRepository.findByStatus("ACTIVE");
        if (employees == null || employees.isEmpty()) {
            employees = empMasterRepository.findAll();
        }
        if (employees == null || employees.isEmpty()) {
            return 0;
        }

        List<String> empNos = employees.stream().map(EmpMaster::getEmpNo).collect(Collectors.toList());

        // 1. Batch load ALL monthly summaries for this entire year (Single Query!)
        List<EmpAttendMonthlySummary> allSummaries = monthlySummaryRepository.findBySummaryYear(year);
        Map<String, List<EmpAttendMonthlySummary>> summariesByEmp = allSummaries.stream()
                .filter(s -> s.getEmployee() != null && s.getEmployee().getEmpNo() != null)
                .collect(Collectors.groupingBy(s -> s.getEmployee().getEmpNo()));

        // 2. Batch load existing calculations for this year (Single Query!)
        Map<String, EmpEarnedLeaveCalculation> existingMap = calculationRepository.findByCalculationYear(year).stream()
                .filter(c -> c.getEmployee() != null && c.getEmployee().getEmpNo() != null)
                .collect(Collectors.toMap(c -> c.getEmployee().getEmpNo(), c -> c, (a, b) -> a));

        // 3. Batch load previous year calculations for opening remaining days (Single Query!)
        Map<String, BigDecimal> previousRemainingDaysMap = calculationRepository.findByCalculationYear(year - 1).stream()
                .filter(c -> c.getEmployee() != null && c.getEmployee().getEmpNo() != null)
                .collect(Collectors.toMap(c -> c.getEmployee().getEmpNo(), EmpEarnedLeaveCalculation::getRemainingDays, (a, b) -> a));

        // 4. Batch load active salary assignments (Single Query!)
        Map<String, EmpSalaryAssignment> salaryMap = salaryAssignmentRepository
                .findByEmployee_EmpNoInAndStatusAndEffectiveToIsNull(empNos, "ACTIVE")
                .stream()
                .filter(s -> s.getEmployee() != null && s.getEmployee().getEmpNo() != null)
                .collect(Collectors.toMap(s -> s.getEmployee().getEmpNo(), s -> s, (a, b) -> a));

        List<EmpEarnedLeaveCalculation> toSave = new ArrayList<>();

        for (EmpMaster emp : employees) {
            String empNo = emp.getEmpNo();
            EmpEarnedLeaveCalculation existing = existingMap.get(empNo);

            // If manually edited, preserve the manual figures unless it's a new record
            if (existing != null && Boolean.TRUE.equals(existing.getIsManuallyEdited())) {
                continue;
            }

            // In-memory aggregation across 12 months for this employee (Present, On Duty, Holiday, Working, Half Day)
            List<EmpAttendMonthlySummary> empSummaries = summariesByEmp.getOrDefault(empNo, Collections.emptyList());

            BigDecimal totalWorkingDays = BigDecimal.ZERO;
            BigDecimal calendarWorkingDays = BigDecimal.ZERO;
            int eligibleMonths = 0;

            for (EmpAttendMonthlySummary s : empSummaries) {
                BigDecimal monthWorkedDays = calculateMonthEligibleDays(s);
                totalWorkingDays = totalWorkingDays.add(monthWorkedDays);

                if (monthWorkedDays.compareTo(ELIGIBLE_PRESENT_DAYS_THRESHOLD) >= 0) {
                    eligibleMonths++;
                    calendarWorkingDays = calendarWorkingDays.add(monthWorkedDays);
                }
            }

            // Opening remaining days from previous year (Days-Open)
            BigDecimal openingRemaining = previousRemainingDaysMap.getOrDefault(empNo, BigDecimal.ZERO);
            BigDecimal totalEligibleDays = totalWorkingDays.add(openingRemaining);

            // EL Days = floor(Total Eligible Days / 20)
            BigDecimal elDays = totalEligibleDays.divide(EL_FACTOR, 0, RoundingMode.FLOOR);

            // Remaining Days = Total Eligible Days - (EL Days * 20)
            BigDecimal remainingDays = totalEligibleDays.subtract(elDays.multiply(EL_FACTOR));

            BigDecimal elTakenDays;
            if (existing != null && Boolean.TRUE.equals(existing.getIsManuallyEdited()) && existing.getElTakenDays() != null) {
                elTakenDays = existing.getElTakenDays();
            } else {
                elTakenDays = empSummaries.stream()
                        .map(s -> s.getElDays() != null ? s.getElDays() : BigDecimal.ZERO)
                        .reduce(BigDecimal.ZERO, BigDecimal::add);
            }
            BigDecimal elAvailableDays = elDays.subtract(elTakenDays);
            if (elAvailableDays.compareTo(BigDecimal.ZERO) < 0) elAvailableDays = BigDecimal.ZERO;

            BigDecimal elPaidDays = (existing != null && existing.getElPaidDays() != null) ? existing.getElPaidDays() : BigDecimal.ZERO;
            BigDecimal elBalanceDays = elAvailableDays.subtract(elPaidDays);
            if (elBalanceDays.compareTo(BigDecimal.ZERO) < 0) elBalanceDays = BigDecimal.ZERO;

            // Salary Rate calculation
            BigDecimal salaryRate = calculateSalaryRate(emp, salaryMap.get(empNo));
            BigDecimal elPaidAmount = (existing != null && Boolean.TRUE.equals(existing.getIsPaid()) && existing.getElPaidAmount() != null)
                    ? existing.getElPaidAmount()
                    : BigDecimal.ZERO;

            if (existing == null) {
                existing = EmpEarnedLeaveCalculation.builder()
                        .employee(emp)
                        .calculationYear(year)
                        .totalWorkingDays(totalWorkingDays)
                        .calendarYearWorkingDays(calendarWorkingDays)
                        .eligibleMonthsCount(eligibleMonths)
                        .openingRemainingDays(openingRemaining)
                        .totalEligibleDays(totalEligibleDays)
                        .elDays(elDays)
                        .remainingDays(remainingDays)
                        .elTakenDays(elTakenDays)
                        .elAvailableDays(elAvailableDays)
                        .elPaidDays(elPaidDays)
                        .elBalanceDays(elBalanceDays)
                        .salaryRate(salaryRate)
                        .elPaidAmount(BigDecimal.ZERO)
                        .isPaid(false)
                        .calculationDate(null)
                        .isManuallyEdited(false)
                        .build();
            } else {
                existing.setTotalWorkingDays(totalWorkingDays);
                existing.setCalendarYearWorkingDays(calendarWorkingDays);
                existing.setEligibleMonthsCount(eligibleMonths);
                existing.setOpeningRemainingDays(openingRemaining);
                existing.setTotalEligibleDays(totalEligibleDays);
                existing.setElDays(elDays);
                existing.setRemainingDays(remainingDays);
                existing.setElAvailableDays(elAvailableDays);
                existing.setElBalanceDays(elBalanceDays);
                existing.setSalaryRate(salaryRate);
                if (!Boolean.TRUE.equals(existing.getIsPaid())) {
                    existing.setElPaidAmount(BigDecimal.ZERO);
                }
            }

            toSave.add(existing);
        }

        calculationRepository.saveAll(toSave);
        log.info("Completed Earned Leave calculation sync for year {}. Processed {} employees in bulk.", year, toSave.size());
        return toSave.size();
    }

    /**
     * Calculates eligible working days for a month based on:
     * Present, On Duty, Holiday, Working (Holiday Worked), and Half Day values.
     */
    private BigDecimal calculateMonthEligibleDays(EmpAttendMonthlySummary s) {
        if (s == null) {
            return BigDecimal.ZERO;
        }
        BigDecimal present = s.getPresentDays() != null ? s.getPresentDays() : BigDecimal.ZERO;
        BigDecimal onDuty = s.getOnDutyDays() != null ? s.getOnDutyDays() : BigDecimal.ZERO;
        BigDecimal holiday = s.getHolidayDays() != null ? BigDecimal.valueOf(s.getHolidayDays()) : BigDecimal.ZERO;
        BigDecimal holidayWorked = s.getHolidayWorkedDays() != null ? BigDecimal.valueOf(s.getHolidayWorkedDays()) : BigDecimal.ZERO;
        BigDecimal halfDay = s.getHalfDayCount() != null ? BigDecimal.valueOf(s.getHalfDayCount()).multiply(new BigDecimal("0.5")) : BigDecimal.ZERO;

        // In MonthlyAttendanceConsolidationService, presentDays = actual_present + on_duty + 0.5 * half_days.
        // If presentDays already encapsulates onDuty and halfDay, add holiday and holidayWorked (Working).
        // If presentDays already encapsulates onDuty and halfDay, add only holidayWorked.
        if (present.compareTo(onDuty.add(halfDay)) >= 0) {
            return present.add(holidayWorked);
        } else {
            // If stored as pure present without onDuty or halfDay, add pure present + onDuty + halfDay + holidayWorked
            return present.add(onDuty).add(holidayWorked).add(halfDay);
        }
    }

    private BigDecimal calculateSalaryRate(EmpMaster emp, EmpSalaryAssignment salaryAssignment) {
        if (salaryAssignment == null || salaryAssignment.getBasicSalary() == null) {
            return BigDecimal.ZERO;
        }

        BigDecimal basicSalary = salaryAssignment.getBasicSalary();
        String categoryName = "";
        if (emp.getJobDetail() != null) {
            if (emp.getJobDetail().getSalaryCategory() != null) {
                categoryName = emp.getJobDetail().getSalaryCategory().getCategoryName();
            } else if (emp.getJobDetail().getCategory() != null) {
                categoryName = emp.getJobDetail().getCategory().getLookupValue();
            }
        }
        if ((categoryName == null || categoryName.isEmpty()) && salaryAssignment.getSalaryCategory() != null) {
            categoryName = salaryAssignment.getSalaryCategory().getCategoryName();
        }

        // Staff: 30% of monthly basic salary
        if (categoryName != null && categoryName.toUpperCase().contains("STAFF")) {
            return basicSalary.multiply(BigDecimal.valueOf(0.30)).setScale(2, RoundingMode.HALF_UP);
        }

        // Worker: 1-day wage (BA + DA / Basic daily wage)
        return basicSalary.setScale(2, RoundingMode.HALF_UP);
    }

    @Override
    @Transactional(readOnly = true)
    public EarnedLeaveHistoryResponse getEarnedLeaveHistory(String empNo, Integer year) {
        EmpMaster emp = empMasterRepository.findById(empNo)
                .orElseThrow(() -> new ResourceNotFoundException("Employee not found with id: " + empNo));

        EmpEarnedLeaveCalculation calc = calculationRepository
                .findByEmployee_EmpNoAndCalculationYear(empNo, year)
                .orElse(null);

        EarnedLeaveSummaryResponse summary;
        if (calc != null) {
            summary = mapToSummaryResponse(calc);
        } else {
            summary = EarnedLeaveSummaryResponse.builder()
                    .empNo(emp.getEmpNo())
                    .empName(emp.getEmpName())
                    .calculationYear(year)
                    .totalWorkingDays(BigDecimal.ZERO)
                    .calendarYearWorkingDays(BigDecimal.ZERO)
                    .elDays(BigDecimal.ZERO)
                    .remainingDays(BigDecimal.ZERO)
                    .elAvailableDays(BigDecimal.ZERO)
                    .elBalanceDays(BigDecimal.ZERO)
                    .elPaidAmount(BigDecimal.ZERO)
                    .build();
        }

        // Single query for all months of the employee
        List<EmpAttendMonthlySummary> summaries = monthlySummaryRepository
                .findByEmployee_EmpNoAndSummaryYearOrderBySummaryMonthAsc(empNo, year);
        Map<Integer, EmpAttendMonthlySummary> summaryByMonth = summaries.stream()
                .filter(s -> s.getSummaryMonth() != null)
                .collect(Collectors.toMap(EmpAttendMonthlySummary::getSummaryMonth, s -> s, (a, b) -> a));

        List<EarnedLeaveMonthDetailDTO> monthDetails = new ArrayList<>();
        for (int m = 1; m <= 12; m++) {
            String monthName = Month.of(m).name().substring(0, 3);
            EmpAttendMonthlySummary s = summaryByMonth.get(m);

            if (s != null) {
                BigDecimal present = s.getPresentDays() != null ? s.getPresentDays() : BigDecimal.ZERO;
                BigDecimal absent = s.getAbsentDays() != null ? s.getAbsentDays() : BigDecimal.ZERO;
                BigDecimal onDuty = s.getOnDutyDays() != null ? s.getOnDutyDays() : BigDecimal.ZERO;
                BigDecimal holiday = s.getHolidayDays() != null ? BigDecimal.valueOf(s.getHolidayDays()) : BigDecimal.ZERO;
                BigDecimal holidayWorked = s.getHolidayWorkedDays() != null ? BigDecimal.valueOf(s.getHolidayWorkedDays()) : BigDecimal.ZERO;
                BigDecimal halfDay = s.getHalfDayCount() != null ? BigDecimal.valueOf(s.getHalfDayCount()).multiply(new BigDecimal("0.5")) : BigDecimal.ZERO;

                BigDecimal monthEligibleDays = calculateMonthEligibleDays(s);
                Integer workingDays = s.getTotalWorkingDays() != null ? s.getTotalWorkingDays() : 0;
                boolean isEligible = monthEligibleDays.compareTo(ELIGIBLE_PRESENT_DAYS_THRESHOLD) >= 0;

                monthDetails.add(EarnedLeaveMonthDetailDTO.builder()
                        .monthNumber(m)
                        .monthName(monthName)
                        .presentDays(present)
                        .onDutyDays(onDuty)
                        .holidayDays(s.getHolidayDays() != null ? s.getHolidayDays() : 0)
                        .holidayWorkedDays(s.getHolidayWorkedDays() != null ? s.getHolidayWorkedDays() : 0)
                        .halfDays(halfDay)
                        .eligibleWorkingDays(monthEligibleDays)
                        .totalWorkingDays(workingDays)
                        .absentDays(absent)
                        .elDays(s.getElDays() != null ? s.getElDays() : BigDecimal.ZERO)
                        .isEligible(isEligible)
                        .build());
            } else {
                // Daily summary fallback
                List<EmpAttendDailySummary> dailyRows = dailySummaryRepository != null
                        ? dailySummaryRepository.findByEmployeeAndMonth(empNo, year, m)
                        : Collections.emptyList();
                if (dailyRows != null && !dailyRows.isEmpty()) {
                    BigDecimal pres = BigDecimal.ZERO;
                    BigDecimal od = BigDecimal.ZERO;
                    BigDecimal hol = BigDecimal.ZERO;
                    BigDecimal hw = BigDecimal.ZERO;
                    BigDecimal hd = BigDecimal.ZERO;
                    BigDecimal abs = BigDecimal.ZERO;

                    for (EmpAttendDailySummary d : dailyRows) {
                        String st = d.getStatus() != null ? d.getStatus().toUpperCase() : "";
                        switch (st) {
                            case "PRESENT" -> pres = pres.add(BigDecimal.ONE);
                            case "ON_DUTY" -> od = od.add(BigDecimal.ONE);
                            case "HOLIDAY" -> hol = hol.add(BigDecimal.ONE);
                            case "HOLIDAY_WORKED" -> hw = hw.add(BigDecimal.ONE);
                            case "HALF_DAY", "HALF_DAY_ON_DUTY", "HALF_DAY_LEAVE" -> hd = hd.add(new BigDecimal("0.5"));
                            case "HALF_DAY_PERMISSION" -> pres = pres.add(BigDecimal.ONE);
                            case "ABSENT" -> abs = abs.add(BigDecimal.ONE);
                        }
                    }
                    BigDecimal monthEligibleDays = pres.add(od).add(hw).add(hd);
                    boolean isEligible = monthEligibleDays.compareTo(ELIGIBLE_PRESENT_DAYS_THRESHOLD) >= 0;

                    monthDetails.add(EarnedLeaveMonthDetailDTO.builder()
                            .monthNumber(m)
                            .monthName(monthName)
                            .presentDays(pres)
                            .onDutyDays(od)
                            .holidayDays(hol.intValue())
                            .holidayWorkedDays(hw.intValue())
                            .halfDays(hd)
                            .eligibleWorkingDays(monthEligibleDays)
                            .totalWorkingDays(dailyRows.size())
                            .absentDays(abs)
                            .elDays(BigDecimal.ZERO)
                            .isEligible(isEligible)
                            .build());
                } else {
                    monthDetails.add(EarnedLeaveMonthDetailDTO.builder()
                            .monthNumber(m)
                            .monthName(monthName)
                            .presentDays(BigDecimal.ZERO)
                            .onDutyDays(BigDecimal.ZERO)
                            .holidayDays(0)
                            .holidayWorkedDays(0)
                            .halfDays(BigDecimal.ZERO)
                            .eligibleWorkingDays(BigDecimal.ZERO)
                            .totalWorkingDays(0)
                            .absentDays(BigDecimal.ZERO)
                            .elDays(BigDecimal.ZERO)
                            .isEligible(false)
                            .build());
                }
            }
        }

        return EarnedLeaveHistoryResponse.builder()
                .summary(summary)
                .monthlyDetails(monthDetails)
                .build();
    }

    @Override
    @Transactional
    public EarnedLeaveSummaryResponse updateEarnedLeave(Long id, UpdateEarnedLeaveRequest request) {
        EmpEarnedLeaveCalculation entity = calculationRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Earned Leave record not found with id: " + id));

        if (request.getTotalWorkingDays() != null) {
            entity.setTotalWorkingDays(request.getTotalWorkingDays());
        }
        if (request.getOpeningRemainingDays() != null) {
            entity.setOpeningRemainingDays(request.getOpeningRemainingDays());
        }
        if (request.getCalendarYearWorkingDays() != null) {
            entity.setCalendarYearWorkingDays(request.getCalendarYearWorkingDays());
        }

        // Recalculate total eligible days
        BigDecimal totalEligible = entity.getTotalWorkingDays().add(entity.getOpeningRemainingDays());
        entity.setTotalEligibleDays(totalEligible);

        if (request.getElDays() != null) {
            entity.setElDays(request.getElDays());
        } else {
            entity.setElDays(totalEligible.divide(EL_FACTOR, 0, RoundingMode.FLOOR));
        }

        if (request.getRemainingDays() != null) {
            entity.setRemainingDays(request.getRemainingDays());
        } else {
            entity.setRemainingDays(totalEligible.subtract(entity.getElDays().multiply(EL_FACTOR)));
        }

        if (request.getElPaidDays() != null) {
            entity.setElPaidDays(request.getElPaidDays());
        }

        if (request.getSalaryRate() != null) {
            entity.setSalaryRate(request.getSalaryRate());
        }

        // Available & Balance
        BigDecimal available = entity.getElDays().subtract(entity.getElTakenDays());
        entity.setElAvailableDays(available.compareTo(BigDecimal.ZERO) >= 0 ? available : BigDecimal.ZERO);

        BigDecimal balance = entity.getElAvailableDays().subtract(entity.getElPaidDays());
        entity.setElBalanceDays(balance.compareTo(BigDecimal.ZERO) >= 0 ? balance : BigDecimal.ZERO);

        // Paid Amount
        if (request.getElPaidAmount() != null) {
            entity.setElPaidAmount(request.getElPaidAmount());
        } else {
            entity.setElPaidAmount(entity.getElPaidDays().multiply(entity.getSalaryRate()).setScale(2, RoundingMode.HALF_UP));
        }

        if (request.getRemarks() != null) {
            entity.setRemarks(request.getRemarks());
        }

        entity.setIsManuallyEdited(true);

        EmpEarnedLeaveCalculation saved = calculationRepository.save(entity);
        return mapToSummaryResponse(saved);
    }

    private EarnedLeaveSummaryResponse mapToSummaryResponse(EmpEarnedLeaveCalculation calc) {
        EmpMaster emp = calc.getEmployee();
        EmpJobDetail job = emp != null ? emp.getJobDetail() : null;

        String email = "-";
        String phone = "-";
        if (emp != null) {
            EmpContactDetail primaryContact = emp.getPrimaryContact();
            if (primaryContact != null) {
                if (primaryContact.getEmailId() != null && !primaryContact.getEmailId().isEmpty()) {
                    email = primaryContact.getEmailId();
                }
                if (primaryContact.getMobileNo() != null && !primaryContact.getMobileNo().isEmpty()) {
                    phone = primaryContact.getMobileNo();
                }
            }
        }

        String department = "-";
        Integer departmentId = null;
        String designation = "-";
        Integer designationId = null;
        String branch = "-";
        Integer branchId = null;
        String category = "-";
        Integer categoryId = null;
        java.time.LocalDate doj = null;

        if (job != null) {
            if (job.getDepartment() != null) {
                department = job.getDepartment().getLookupValue();
                departmentId = job.getDepartment().getLookupId();
            }
            if (job.getDesignation() != null) {
                designation = job.getDesignation().getLookupValue();
                designationId = job.getDesignation().getLookupId();
            }
            if (job.getBranch() != null) {
                branch = job.getBranch().getBranchName();
                branchId = job.getBranch().getBranchId();
            }
            if (job.getSalaryCategory() != null) {
                category = job.getSalaryCategory().getCategoryName();
                categoryId = job.getSalaryCategory().getId();
            } else if (job.getCategory() != null) {
                category = job.getCategory().getLookupValue();
                categoryId = job.getCategory().getLookupId();
            }
            doj = job.getDateOfJoining();
        }

        if (("-".equals(category) || categoryId == null) && emp != null && emp.getEmpNo() != null) {
            java.util.Optional<EmpSalaryAssignment> activeSaOpt = salaryAssignmentRepository
                    .findFirstByEmployee_EmpNoAndStatusAndEffectiveToIsNull(emp.getEmpNo(), "ACTIVE");
            if (activeSaOpt.isPresent() && activeSaOpt.get().getSalaryCategory() != null) {
                category = activeSaOpt.get().getSalaryCategory().getCategoryName();
                categoryId = activeSaOpt.get().getSalaryCategory().getId();
            }
        }

        boolean isEligible = calc.getTotalWorkingDays() != null
                && calc.getTotalWorkingDays().compareTo(WORKING_DAYS_THRESHOLD) >= 0;

        return EarnedLeaveSummaryResponse.builder()
                .id(calc.getId())
                .empNo(emp != null ? emp.getEmpNo() : "-")
                .empName(emp != null ? emp.getEmpName() : "-")
                .email(email)
                .phone(phone)
                .department(department)
                .departmentId(departmentId)
                .designation(designation)
                .designationId(designationId)
                .branch(branch)
                .branchId(branchId)
                .category(category)
                .categoryId(categoryId)
                .dateOfJoining(doj)
                .calculationYear(calc.getCalculationYear())
                .totalWorkingDays(calc.getTotalWorkingDays())
                .calendarYearWorkingDays(calc.getCalendarYearWorkingDays())
                .eligibleMonthsCount(calc.getEligibleMonthsCount())
                .openingRemainingDays(calc.getOpeningRemainingDays())
                .totalEligibleDays(calc.getTotalEligibleDays())
                .elDays(calc.getElDays())
                .remainingDays(calc.getRemainingDays())
                .elAvailableDays(calc.getElAvailableDays())
                .elTakenDays(calc.getElTakenDays())
                .elPaidDays(calc.getElPaidDays())
                .elBalanceDays(calc.getElBalanceDays())
                .salaryRate(calc.getSalaryRate())
                .elPaidAmount(calc.getElPaidAmount())
                .isEligible(isEligible)
                .isManuallyEdited(calc.getIsManuallyEdited())
                .isPaid(calc.getIsPaid() != null ? calc.getIsPaid() : false)
                .calculationDate(calc.getCalculationDate())
                .remarks(calc.getRemarks())
                .build();
    }
    @Override
    @Transactional
    public List<EarnedLeaveSummaryResponse> calculatePayout(EarnedLeavePayoutRequest request) {
        Integer year = request.getCalculationYear();
        if (year == null) {
            year = java.time.LocalDate.now().getYear();
        }

        boolean selectAll = Boolean.TRUE.equals(request.getSelectAll());
        if (!selectAll && (request.getEmpNos() == null || request.getEmpNos().isEmpty())) {
            throw new com.jeevantech.payroll.exception.ValidationException(
                    "Select at least one employee, or send selectAll=true to calculate for everyone.");
        }

        List<EmpEarnedLeaveCalculation> records;
        if (selectAll) {
            log.warn("Earned leave payout requested for ALL employees, year {}", year);
            records = calculationRepository.findByCalculationYear(year);
        } else {
            records = calculationRepository.findByCalculationYearAndEmployee_EmpNoIn(year, request.getEmpNos());
        }

        if (records.isEmpty()) {
            return Collections.emptyList();
        }

        java.time.LocalDateTime now = java.time.LocalDateTime.now();
        for (EmpEarnedLeaveCalculation record : records) {
            BigDecimal balanceDays = record.getElBalanceDays() != null ? record.getElBalanceDays() : BigDecimal.ZERO;
            BigDecimal salaryRate = record.getSalaryRate() != null ? record.getSalaryRate() : BigDecimal.ZERO;

            // Paid Amount = EL Balance Days * Present Salary
            BigDecimal paidAmount = balanceDays.multiply(salaryRate).setScale(2, RoundingMode.HALF_UP);
            record.setElPaidAmount(paidAmount);
            record.setIsPaid(true);
            record.setCalculationDate(now);
        }

        List<EmpEarnedLeaveCalculation> saved = calculationRepository.saveAll(records);
        log.info("Calculated EL payout for {} employees in year {}", saved.size(), year);
        return saved.stream().map(this::mapToSummaryResponse).collect(Collectors.toList());
    }

    @Override
    @Transactional
    public int resetPayout(EarnedLeavePayoutRequest request) {
        Integer year = request.getCalculationYear();
        if (year == null) {
            year = java.time.LocalDate.now().getYear();
        }

        List<EmpEarnedLeaveCalculation> records;
        if (Boolean.TRUE.equals(request.getSelectAll()) || request.getEmpNos() == null || request.getEmpNos().isEmpty()) {
            records = calculationRepository.findByCalculationYear(year);
        } else {
            records = calculationRepository.findByCalculationYearAndEmployee_EmpNoIn(year, request.getEmpNos());
        }

        if (records.isEmpty()) {
            return 0;
        }

        for (EmpEarnedLeaveCalculation record : records) {
            record.setElPaidAmount(BigDecimal.ZERO);
            record.setIsPaid(false);
            record.setCalculationDate(null);
        }

        calculationRepository.saveAll(records);
        log.info("Reset EL payout for {} employees in year {}", records.size(), year);
        return records.size();
    }
}
