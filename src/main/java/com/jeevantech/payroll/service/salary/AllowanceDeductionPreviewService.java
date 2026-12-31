package com.jeevantech.payroll.service.salary;

import com.jeevantech.payroll.dto.request.employee.EmployeeSearchCriteria;
import com.jeevantech.payroll.dto.response.employee.EmployeeSummaryResponse;
import com.jeevantech.payroll.dto.response.salary.AllowanceDeductionPreviewResponse;
import com.jeevantech.payroll.entity.employee.EmpJobDetail;
import com.jeevantech.payroll.entity.employee.EmpMaster;
import com.jeevantech.payroll.entity.employee.EmpTravelDeductionAssignment;
import com.jeevantech.payroll.entity.master.MasterAttendanceReward;
import com.jeevantech.payroll.entity.master.MasterFoodDeduction;
import com.jeevantech.payroll.entity.master.MasterVariable;
import com.jeevantech.payroll.entity.tams.EmpAttendDailySummary;
import com.jeevantech.payroll.entity.tams.EmpAttendMonthlySummary;
import com.jeevantech.payroll.exception.ResourceNotFoundException;
import com.jeevantech.payroll.exception.ValidationException;
import com.jeevantech.payroll.repository.employee.EmpMasterRepository;
import com.jeevantech.payroll.repository.employee.EmpTravelDeductionAssignmentRepository;
import com.jeevantech.payroll.repository.master.MasterAttendanceRewardRepository;
import com.jeevantech.payroll.repository.master.MasterFoodDeductionRepository;
import com.jeevantech.payroll.repository.master.MasterVariableRepository;
import com.jeevantech.payroll.repository.tams.EmpAttendMonthlySummaryRepository;
import com.jeevantech.payroll.service.employee.EmployeeService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Sort;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Server-side calculation of the Assign Allowance &amp; Deductions preview.
 *
 * <p>History: the calculation lived in the browser (AssignAllowanceAndDeduction.tsx). The
 * employee-list API it consumed returns only display strings (no salary-category / accommodation
 * IDs), so the client-side rule matching silently failed — e.g. a Mess Fee rule storing
 * {@code accommodation_provided = 39} (a lookupId) was compared against a boolean derived from
 * the accommodation name, employees matched nothing, got amount 0 and were filtered out of the
 * list.</p>
 *
 * <p>This service re-runs the same calculation against the real job-detail graph and monthly
 * attendance summaries, mirroring the payroll engine ({@link SalaryCalculationService}):</p>
 * <ul>
 *   <li>Food / Mess Fee: matching active rule per salary category + accommodation;
 *       {@code deductDays = (deductOnPresent ? present : 0) + (deductOnAbsent ? absent : 0)},
 *       capped at the calendar length of the month. Holiday-worked days are NOT added (engine rule).</li>
 *   <li>Bus / Travel Fee: chargeable travel assignments ({@code status ACTIVE}, effective window
 *       covers the pay month); {@code days = present + holidayWorked}.</li>
 *   <li>Attendance Reward / Incentive: active reward rules of the category whose
 *       {@code [minLeaves, maxLeaves]} window contains {@code leaveDays + absentDays}.</li>
 * </ul>
 * Employees with no attendance summary for the month or a computed amount of 0 are excluded.
 * Pagination happens AFTER filtering, in memory, so page N always contains eligible rows.</p>
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class AllowanceDeductionPreviewService {

    /**
     * Employees are read in chunks of this size (one page at a time), so a large company is never
     * truncated to a single fixed-size fetch.
     */
    private static final int EMPLOYEE_SCAN_CHUNK = 500;

    /**
     * Sanity ceiling on the number of employees scanned for one preview. It is far above any real
     * headcount; if it is ever reached the result is flagged {@code truncated} so the UI can warn
     * instead of silently under-counting.
     */
    private static final int MAX_PREVIEW_EMPLOYEES = 50000;

    private final MasterVariableRepository variableRepository;
    private final EmployeeService employeeService;
    private final EmpMasterRepository empMasterRepository;
    private final EmpAttendMonthlySummaryRepository monthlySummaryRepository;
    private final MasterFoodDeductionRepository foodDeductionRepository;
    private final MasterAttendanceRewardRepository attendanceRewardRepository;
    private final EmpTravelDeductionAssignmentRepository travelAssignmentRepository;
    private final com.jeevantech.payroll.repository.tams.EmpAttendDailySummaryRepository dailySummaryRepository;
    private final com.jeevantech.payroll.repository.salary.EmpSalaryAssignmentRepository salaryAssignmentRepository;
    private final DeductionFilterService deductionFilterService;

    @Transactional(readOnly = true)
    public Map<String, Object> preview(EmployeeSearchCriteria criteria, Pageable pageable,
                                       Integer variableId, String payMonth,
                                       DeductionFilterService.Conditions conditions) {
        YearMonth ym = parsePayMonth(payMonth);
        MasterVariable variable = variableRepository.findById(variableId)
                .orElseThrow(() -> new ResourceNotFoundException("Variable", "id", variableId));

        String varName = variable.getVariableName() == null ? "" : variable.getVariableName().trim().toLowerCase();
        boolean isFood = varName.contains("mess fee") || varName.contains("food deduction");
        boolean isTravel = varName.contains("bus fee") || varName.contains("travel fee") || varName.contains("travel deduction");
        boolean isReward = varName.contains("attendance incentive") || varName.contains("attendance reward");
        if (!isFood && !isTravel && !isReward) {
            throw new ValidationException("Preview calculation is only available for mess fee, bus fee and attendance reward master variables.");
        }

        // 1. Employees matching the same filters as the employee list page, fetched unpaged.
        //    Sorting is pushed to the DB; pagination happens after the eligibility filter.
        Scan scan = scanEmployees(criteria, pageable);
        List<EmployeeSummaryResponse> employees = scan.employees();
        boolean truncated = scan.truncated();
        if (employees.isEmpty()) {
            return buildPage(List.of(), pageable, 0, false);
        }

        // Only employees whose salary is finalized can be given allowances/deductions.
        {
            List<String> all = employees.stream().map(EmployeeSummaryResponse::getEmpNo).collect(Collectors.toList());
            java.util.Set<String> finalized = new java.util.HashSet<>();
            for (int i = 0; i < all.size(); i += 1000) {
                finalized.addAll(salaryAssignmentRepository.findEmpNosWithFinalizedSalaryInPeriod(
                        all.subList(i, Math.min(i + 1000, all.size())), ym.atDay(1), ym.atEndOfMonth()));
            }
            employees.removeIf(e -> !finalized.contains(e.getEmpNo()));
            if (employees.isEmpty()) {
                return buildPage(List.of(), pageable, 0, truncated);
            }
        }

        keepMatching(employees, conditions, ym);
        if (employees.isEmpty()) {
            return buildPage(List.of(), pageable, 0, truncated);
        }

        List<String> empNos = employees.stream()
                .map(EmployeeSummaryResponse::getEmpNo)
                .collect(Collectors.toList());

        // 2. Job-detail graph (salary category id + accommodation lookupId), one query.
        Map<String, EmpJobDetail> jobDetailByEmp = new HashMap<>();
        for (EmpMaster emp : empMasterRepository.findAllByEmpNoInWithJobDetail(empNos)) {
            if (emp.getJobDetail() != null) {
                jobDetailByEmp.put(emp.getEmpNo(), emp.getJobDetail());
            }
        }

        // 3. Monthly attendance summaries for the pay month, one query.
        Map<String, EmpAttendMonthlySummary> attendanceByEmp = new HashMap<>();
        for (EmpAttendMonthlySummary s : monthlySummaryRepository
                .findByEmployeeEmpNoInAndYearAndMonth(empNos, ym.getYear(), ym.getMonthValue())) {
            attendanceByEmp.put(s.getEmployee().getEmpNo(), s);
        }

        // 4. Only the master rules needed for the selected variable kind.
        Map<Integer, List<MasterFoodDeduction>> foodByCategory = isFood
                ? groupFoodRules()
                : Map.of();
        Map<Integer, List<MasterAttendanceReward>> rewardByCategory = isReward
                ? groupRewardRules()
                : Map.of();
        Map<String, List<EmpTravelDeductionAssignment>> travelByEmp = isTravel
                ? groupTravelAssignments(empNos, ym)
                : Map.of();

        int calendarDays = ym.lengthOfMonth();
        Map<String, List<EmpAttendDailySummary>> travelDailyByEmp = partMonthTravelAttendance(travelByEmp, ym);

        // 5. Per-employee calculation, preserving the DB sort order.
        List<AllowanceDeductionPreviewResponse> eligible = new ArrayList<>();
        for (EmployeeSummaryResponse emp : employees) {
            EmpAttendMonthlySummary attend = attendanceByEmp.get(emp.getEmpNo());
            if (attend == null) {
                continue; // no attendance data for the month — nothing to charge
            }

            BigDecimal amount;
            String detail;
            if (isFood) {
                FoodResult r = calculateFood(emp.getEmpNo(), jobDetailByEmp.get(emp.getEmpNo()), attend,
                        foodByCategory, calendarDays);
                amount = r.amount;
                detail = r.detail;
            } else if (isTravel) {
                TravelResult r = calculateTravel(emp.getEmpNo(), attend, travelByEmp,
                        travelDailyByEmp.getOrDefault(emp.getEmpNo(), List.of()), ym);
                amount = r.amount;
                detail = r.detail;
            } else {
                RewardResult r = calculateReward(emp.getEmpNo(), jobDetailByEmp.get(emp.getEmpNo()), attend,
                        rewardByCategory, ym);
                amount = r.amount;
                detail = r.detail;
            }

            if (amount == null || amount.signum() <= 0) {
                continue;
            }

            eligible.add(AllowanceDeductionPreviewResponse.builder()
                    .empNo(emp.getEmpNo())
                    .empName(emp.getEmpName())
                    .department(emp.getDepartment())
                    .designation(emp.getDesignation())
                    .division(emp.getDivision())
                    .gender(emp.getGender())
                    .accommodation(emp.getAccommodation())
                    .branchName(emp.getBranchName())
                    .branchId(emp.getBranchId())
                    .salaryCategoryName(emp.getSalaryCategoryName())
                    .variableName(variable.getVariableName())
                    .variableId(variableId)
                    .amount(amount.setScale(2, RoundingMode.HALF_UP))
                    .calculationDetail(detail)
                    .payMonth(ym.toString())
                    .build());
        }

        // 6. Paginate AFTER filtering so every page holds eligible rows.
        return buildPage(withFacts(pageOf(eligible, pageable), ym), pageable, eligible.size(), truncated);
    }

    /**
     * Employees who can be given a deduction whose amount is typed in, narrowed by the working-days
     * and salary conditions. The employee filters, the caller's data scope and the already-assigned
     * exclusion are those of the employee search.
     */
    @Transactional(readOnly = true)
    public Map<String, Object> candidates(EmployeeSearchCriteria criteria, Pageable pageable, String payMonth,
                                          DeductionFilterService.Conditions conditions) {
        YearMonth ym = parsePayMonth(payMonth);
        if (!conditions.active()) {
            Page<EmployeeSummaryResponse> page = employeeService.searchEmployees(criteria, pageable);
            return buildPage(withFacts(page.getContent().stream().map(e -> toRow(e, ym)).toList(), ym),
                    pageable, page.getTotalElements(), false);
        }
        Scan scan = scanEmployees(criteria, pageable);
        List<EmployeeSummaryResponse> employees = scan.employees();
        keepMatching(employees, conditions, ym);
        List<AllowanceDeductionPreviewResponse> rows = pageOf(employees, pageable).stream()
                .map(e -> toRow(e, ym)).toList();
        return buildPage(withFacts(rows, ym), pageable, employees.size(), scan.truncated());
    }

    private AllowanceDeductionPreviewResponse toRow(EmployeeSummaryResponse emp, YearMonth ym) {
        return AllowanceDeductionPreviewResponse.builder()
                .empNo(emp.getEmpNo())
                .empName(emp.getEmpName())
                .department(emp.getDepartment())
                .designation(emp.getDesignation())
                .division(emp.getDivision())
                .gender(emp.getGender())
                .accommodation(emp.getAccommodation())
                .branchName(emp.getBranchName())
                .branchId(emp.getBranchId())
                .salaryCategoryName(emp.getSalaryCategoryName())
                .payMonth(ym.toString())
                .build();
    }

    private record Scan(List<EmployeeSummaryResponse> employees, boolean truncated) {}

    /** Every employee matching the criteria, read chunk by chunk in the requested order. */
    private Scan scanEmployees(EmployeeSearchCriteria criteria, Pageable pageable) {
        Sort scanSort = pageable.getSort().isSorted() ? pageable.getSort() : Sort.by("empNo").ascending();
        List<EmployeeSummaryResponse> employees = new ArrayList<>();
        for (int chunk = 0; ; chunk++) {
            Page<EmployeeSummaryResponse> batch = employeeService.searchEmployees(
                    criteria, PageRequest.of(chunk, EMPLOYEE_SCAN_CHUNK, scanSort));
            employees.addAll(batch.getContent());
            if (!batch.hasNext()) {
                return new Scan(employees, false);
            }
            if (employees.size() >= MAX_PREVIEW_EMPLOYEES) {
                log.warn("Allowance/deduction preview stopped after {} employees (ceiling reached)", employees.size());
                return new Scan(employees, true);
            }
        }
    }

    private void keepMatching(List<EmployeeSummaryResponse> employees,
                              DeductionFilterService.Conditions conditions, YearMonth ym) {
        if (!conditions.active() || employees.isEmpty()) return;
        Map<String, DeductionFilterService.Facts> facts = deductionFilterService.factsFor(
                employees.stream().map(EmployeeSummaryResponse::getEmpNo).toList(), ym);
        employees.removeIf(e -> !conditions.matches(facts.get(e.getEmpNo())));
    }

    /** Fills working days and salary on the rows of the page being returned. */
    private List<AllowanceDeductionPreviewResponse> withFacts(List<AllowanceDeductionPreviewResponse> rows,
                                                              YearMonth ym) {
        if (rows.isEmpty()) return rows;
        Map<String, DeductionFilterService.Facts> facts = deductionFilterService.factsFor(
                rows.stream().map(AllowanceDeductionPreviewResponse::getEmpNo).toList(), ym);
        for (AllowanceDeductionPreviewResponse row : rows) {
            DeductionFilterService.Facts f = facts.get(row.getEmpNo());
            row.setWorkingDays(f.workingDays());
            row.setSalary(f.salary());
            row.setSalaryType(f.salaryType());
        }
        return rows;
    }

    private static <T> List<T> pageOf(List<T> all, Pageable pageable) {
        int from = (int) Math.min(pageable.getOffset(), all.size());
        return all.subList(from, Math.min(from + pageable.getPageSize(), all.size()));
    }

    // ── Master-data grouping ──────────────────────────────────────────────────

    private Map<Integer, List<MasterFoodDeduction>> groupFoodRules() {
        Map<Integer, List<MasterFoodDeduction>> byCategory = new HashMap<>();
        for (MasterFoodDeduction fd : foodDeductionRepository.findAllActive()) {
            if (fd.getSalaryCategory() != null) {
                byCategory.computeIfAbsent(fd.getSalaryCategory().getId(), k -> new ArrayList<>()).add(fd);
            }
        }
        return byCategory;
    }

    private Map<Integer, List<MasterAttendanceReward>> groupRewardRules() {
        Map<Integer, List<MasterAttendanceReward>> byCategory = new HashMap<>();
        for (MasterAttendanceReward r : attendanceRewardRepository.findByStatus(1)) {
            if (r.getSalaryCategory() != null) {
                byCategory.computeIfAbsent(r.getSalaryCategory().getId(), k -> new ArrayList<>()).add(r);
            }
        }
        return byCategory;
    }

    private Map<String, List<EmpTravelDeductionAssignment>> groupTravelAssignments(List<String> empNos, YearMonth ym) {
        return travelAssignmentRepository.findChargeableForPeriod(empNos, "ACTIVE", ym.atDay(1), ym.atEndOfMonth())
                .stream()
                .collect(Collectors.groupingBy(a -> a.getEmployee().getEmpNo()));
    }

    /** Daily attendance, only for employees whose travel covers part of the month. */
    private Map<String, List<EmpAttendDailySummary>> partMonthTravelAttendance(
            Map<String, List<EmpTravelDeductionAssignment>> travelByEmp, YearMonth ym) {
        List<String> empNos = travelByEmp.entrySet().stream()
                .filter(e -> e.getValue().stream().anyMatch(
                        a -> !TravelChargeDays.coversWholePeriod(a, ym.atDay(1), ym.atEndOfMonth())))
                .map(Map.Entry::getKey)
                .toList();
        if (empNos.isEmpty()) {
            return Map.of();
        }
        return dailySummaryRepository.findByEmployeeInAndMonth(empNos, ym.getYear(), ym.getMonthValue())
                .stream()
                .collect(Collectors.groupingBy(s -> s.getEmployee().getEmpNo()));
    }

    // ── Calculation (mirrors SalaryCalculationService engine semantics) ──────

    /**
     * Food / Mess Fee.
     *
     * <p>The rule must match the employee's salary category AND accommodation. Accommodation
     * semantics follow the master-data convention: the column stores the accommodation
     * {@code lookupId} (e.g. 39 = Women-Hostel), with legacy values {@code 1} = "any hosteller"
     * and {@code 0} = "day scholar". When several rules of the category match, the first exact
     * lookupId match wins; otherwise the first legacy/any match.</p>
     */
    private FoodResult calculateFood(String empNo, EmpJobDetail job, EmpAttendMonthlySummary attend,
                                     Map<Integer, List<MasterFoodDeduction>> foodByCategory, int calendarDays) {
        Integer categoryId = job != null && job.getSalaryCategory() != null
                ? job.getSalaryCategory().getId()
                : null;
        Integer accomLookupId = job != null && job.getAccommodation() != null
                ? job.getAccommodation().getLookupId()
                : null;
        if (categoryId == null) {
            log.debug("assign-preview food: {} has no salary category — skipped", empNo);
            return new FoodResult(BigDecimal.ZERO, null);
        }

        MasterFoodDeduction rule = findMatchingFoodRule(foodByCategory.getOrDefault(categoryId, List.of()), accomLookupId);
        if (rule == null) {
            return new FoodResult(BigDecimal.ZERO, null);
        }
        BigDecimal rate = rule.getDeductionAmountPerDay();
        if (rate == null || rate.signum() <= 0) {
            return new FoodResult(BigDecimal.ZERO, null);
        }

        BigDecimal present = nz(attend.getPresentDays());
        // presentDays already includes on-duty days; adding onDutyDays again would charge them twice.
        BigDecimal holidayWorked = attend.getHolidayWorkedDays() != null
                ? BigDecimal.valueOf(attend.getHolidayWorkedDays())
                : BigDecimal.ZERO;

        // Mess Fee = chargeable days x the rule's amount per day. The chargeable days come from the
        // same class payroll uses: present days only when "deduct on present" is on, plus absent
        // days when "deduct on absent" is on.
        BigDecimal deductDays = FoodDeductionRules.chargeableDays(
                rule, present.add(holidayWorked), nz(attend.getAbsentDays()), calendarDays);

        BigDecimal amount = rate.multiply(deductDays);
        return new FoodResult(amount, deductDays.stripTrailingZeros().toPlainString() + " days × ₹" + rate.toPlainString() + "/day");
    }

    private MasterFoodDeduction findMatchingFoodRule(List<MasterFoodDeduction> rules, Integer accomLookupId) {
        // The same selector payroll uses, so preview and payroll cannot disagree.
        return FoodDeductionRules.select(rules, accomLookupId);
    }

    /**
     * Bus / Travel Fee: only employees with an ACTIVE route assignment covering the pay month.
     * Mirrors the engine: each assignment charges {@code present + holidayWorked} days that fall
     * inside its travel period.
     */
    private TravelResult calculateTravel(String empNo, EmpAttendMonthlySummary attend,
                                         Map<String, List<EmpTravelDeductionAssignment>> travelByEmp,
                                         List<EmpAttendDailySummary> daily, YearMonth ym) {
        BigDecimal worked = nz(attend.getPresentDays())
                .add(BigDecimal.valueOf(attend.getHolidayWorkedDays() == null ? 0 : attend.getHolidayWorkedDays()));

        BigDecimal amount = BigDecimal.ZERO;
        BigDecimal chargedDays = BigDecimal.ZERO;
        for (EmpTravelDeductionAssignment a : travelByEmp.getOrDefault(empNo, List.of())) {
            if (a.getTravelDeduction() != null && a.getTravelDeduction().getDeductionAmountPerDay() != null) {
                BigDecimal days = TravelChargeDays.chargeable(a, ym.atDay(1), ym.atEndOfMonth(), worked, daily);
                chargedDays = chargedDays.add(days);
                amount = amount.add(a.getTravelDeduction().getDeductionAmountPerDay().multiply(days));
            }
        }
        if (amount.signum() <= 0) {
            return new TravelResult(BigDecimal.ZERO, null);
        }
        return new TravelResult(amount, chargedDays.stripTrailingZeros().toPlainString() + " days × assigned route rate");
    }

    /**
     * Attendance Reward / Incentive: active rules of the category whose leave window contains
     * {@code leaveDays + absentDays + preJoiningDays}. Mirrors the engine's
     * {@code totalLeaves = paidLeave + absent} check.
     *
     * <p>Business rule: the days of the month BEFORE the date of joining count as absent (the
     * attendance summary leaves them out). Joining on the 2nd therefore costs one day and falls in
     * the 0.5-1 band; joining mid-month pushes the total past the top band, so no reward is paid.
     */
    RewardResult calculateReward(String empNo, EmpJobDetail job, EmpAttendMonthlySummary attend,
                                         Map<Integer, List<MasterAttendanceReward>> rewardByCategory,
                                         YearMonth payMonth) {
        Integer categoryId = job != null && job.getSalaryCategory() != null
                ? job.getSalaryCategory().getId()
                : null;
        if (categoryId == null) {
            log.debug("assign-preview reward: {} has no salary category — skipped", empNo);
            return new RewardResult(BigDecimal.ZERO, null);
        }

        BigDecimal totalLeaves = nz(attend.getLeaveDays()).add(nz(attend.getAbsentDays()));
        java.time.LocalDate doj = job != null ? job.getDateOfJoining() : null;
        if (doj != null && doj.isAfter(payMonth.atDay(1))) {
            // Joined after this month: nothing earned. Joined during it: days before joining are absent.
            long preJoining = doj.isAfter(payMonth.atEndOfMonth())
                    ? payMonth.lengthOfMonth()
                    : doj.getDayOfMonth() - 1L;
            totalLeaves = totalLeaves.add(BigDecimal.valueOf(preJoining));
        }
        BigDecimal amount = BigDecimal.ZERO;
        MasterAttendanceReward matched = null;
        for (MasterAttendanceReward r : rewardByCategory.getOrDefault(categoryId, List.of())) {
            if (r.getMinLeaves() != null && r.getMaxLeaves() != null
                    && totalLeaves.compareTo(r.getMinLeaves()) >= 0
                    && totalLeaves.compareTo(r.getMaxLeaves()) <= 0) {
                amount = amount.add(r.getRewardAmount() == null ? BigDecimal.ZERO : r.getRewardAmount());
                matched = r;
            }
        }
        if (amount.signum() <= 0) {
            return new RewardResult(BigDecimal.ZERO, null);
        }
        String detail = matched != null
                ? "Rule (" + matched.getMinLeaves().stripTrailingZeros().toPlainString() + "-"
                        + matched.getMaxLeaves().stripTrailingZeros().toPlainString()
                        + " leaves, emp had " + totalLeaves.stripTrailingZeros().toPlainString() + ")"
                : "Attendance reward for " + totalLeaves.stripTrailingZeros().toPlainString() + " leaves";
        return new RewardResult(amount, detail);
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    private YearMonth parsePayMonth(String payMonth) {
        if (payMonth == null || payMonth.isBlank()) {
            return YearMonth.now();
        }
        try {
            return YearMonth.parse(payMonth.trim(), DateTimeFormatter.ofPattern("yyyy-MM"));
        } catch (DateTimeParseException e) {
            throw new ValidationException("payMonth must be in yyyy-MM format");
        }
    }

    private BigDecimal nz(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value;
    }

    private Map<String, Object> buildPage(List<AllowanceDeductionPreviewResponse> content,
                                          Pageable pageable, long total, boolean truncated) {
        Map<String, Object> body = new HashMap<>();
        body.put("truncated", truncated);
        body.put("content", content);
        body.put("totalElements", total);
        body.put("totalPages", total == 0 ? 0 : (int) Math.ceil((double) total / pageable.getPageSize()));
        body.put("currentPage", pageable.getPageNumber());
        body.put("pageSize", pageable.getPageSize());
        return body;
    }

    // ── Internal result carriers ─────────────────────────────────────────────

    private record FoodResult(BigDecimal amount, String detail) {}
    private record TravelResult(BigDecimal amount, String detail) {}
    record RewardResult(BigDecimal amount, String detail) {}
}
