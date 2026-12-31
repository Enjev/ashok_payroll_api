package com.jeevantech.payroll.service.salary;

import com.jeevantech.payroll.entity.master.MasterCommonLookup;
import com.jeevantech.payroll.entity.master.MasterSalaryCalculationSetting;
import com.jeevantech.payroll.exception.ValidationException;
import com.jeevantech.payroll.repository.master.MasterCommonLookupRepository;
import com.jeevantech.payroll.repository.master.MasterSalaryCalculationSettingRepository;
import com.jeevantech.payroll.repository.salary.EmpSalaryAssignmentRepository;
import com.jeevantech.payroll.repository.tams.EmpAttendDailySummaryRepository;
import com.jeevantech.payroll.service.salary.engine.SalaryType;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.YearMonth;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * The working-days and salary conditions of the Assign Allowance &amp; Deductions screen.
 *
 * <ul>
 *   <li><b>Working days</b>: days present plus holidays worked, from the date of joining to the end
 *       of the pay month. Counted from the daily records, so someone who joined ten days ago has a
 *       figure before their month is consolidated. Day values are those of monthly consolidation.</li>
 *   <li><b>Salary</b>: the contracted figure approved for the pay month, which is per month or per
 *       day depending on the salary category. After a mid-month revision the latest one counts.</li>
 * </ul>
 */
@Service
@RequiredArgsConstructor
public class DeductionFilterService {

    private static final int CHUNK = 1000;

    private final EmpAttendDailySummaryRepository dailySummaryRepository;
    private final EmpSalaryAssignmentRepository salaryAssignmentRepository;
    private final MasterCommonLookupRepository lookupRepository;
    private final MasterSalaryCalculationSettingRepository calcSettingRepository;

    /**
     * Inclusive limits; a null limit is open. "At least" sets only the minimum, "at most" only the
     * maximum, "between" both.
     */
    public record Conditions(BigDecimal minWorkingDays, BigDecimal maxWorkingDays,
                             BigDecimal minSalary, BigDecimal maxSalary) {

        public static final Conditions NONE = new Conditions(null, null, null, null);

        public Conditions {
            check("Working days", minWorkingDays, maxWorkingDays);
            check("Salary", minSalary, maxSalary);
        }

        private static void check(String label, BigDecimal min, BigDecimal max) {
            if ((min != null && min.signum() < 0) || (max != null && max.signum() < 0)) {
                throw new ValidationException(label + " cannot be negative");
            }
            if (min != null && max != null && min.compareTo(max) > 0) {
                throw new ValidationException(label + ": the 'from' value cannot be more than the 'to' value");
            }
        }

        public boolean active() {
            return minWorkingDays != null || maxWorkingDays != null || minSalary != null || maxSalary != null;
        }

        /** An employee without an approved salary for the month never matches a salary condition. */
        public boolean matches(Facts facts) {
            return within(facts.workingDays(), minWorkingDays, maxWorkingDays)
                    && within(facts.salary(), minSalary, maxSalary);
        }

        private static boolean within(BigDecimal value, BigDecimal min, BigDecimal max) {
            if (min == null && max == null) return true;
            return value != null
                    && (min == null || value.compareTo(min) >= 0)
                    && (max == null || value.compareTo(max) <= 0);
        }
    }

    /** @param salaryType MONTHLY, DAILY or WEEKLY; null when the category has none configured */
    public record Facts(BigDecimal workingDays, BigDecimal salary, String salaryType) {}

    /** Working days and salary for every given employee; each one has an entry. */
    @Transactional(readOnly = true)
    public Map<String, Facts> factsFor(List<String> empNos, YearMonth payMonth) {
        Map<String, BigDecimal> days = new HashMap<>();
        Map<String, BigDecimal> salary = new HashMap<>();
        Map<String, Integer> category = new HashMap<>();
        Map<Integer, Integer> typeIdByCategory = new HashMap<>();

        for (int i = 0; i < empNos.size(); i += CHUNK) {
            List<String> chunk = empNos.subList(i, Math.min(i + CHUNK, empNos.size()));
            for (Object[] row : dailySummaryRepository
                    .countDaysByStatusSinceJoining(chunk, payMonth.atEndOfMonth())) {
                BigDecimal value = TravelChargeDays.workedValue((String) row[1])
                        .multiply(BigDecimal.valueOf(((Number) row[2]).longValue()));
                days.merge((String) row[0], value, BigDecimal::add);
            }
            // Oldest first, so the assignment in force last is the one that stays.
            for (Object[] row : salaryAssignmentRepository
                    .findSalariesInPeriod(chunk, payMonth.atDay(1), payMonth.atEndOfMonth())) {
                salary.put((String) row[0], (BigDecimal) row[1]);
                category.put((String) row[0], (Integer) row[2]);
                typeIdByCategory.put((Integer) row[2], (Integer) row[3]);
            }
        }

        Map<Integer, String> typeByCategory = salaryTypes(typeIdByCategory);
        Map<String, Facts> facts = new HashMap<>();
        for (String empNo : empNos) {
            facts.put(empNo, new Facts(days.getOrDefault(empNo, BigDecimal.ZERO), salary.get(empNo),
                    typeByCategory.get(category.get(empNo))));
        }
        return facts;
    }

    /** Resolved the way payroll does: the category's own salary type, then its calculation setting. */
    private Map<Integer, String> salaryTypes(Map<Integer, Integer> typeIdByCategory) {
        if (typeIdByCategory.isEmpty()) return Map.of();
        Map<Integer, String> labels = new HashMap<>();
        for (MasterCommonLookup l : lookupRepository.findByCategoryCode("SALARY_TYPE")) {
            labels.put(l.getLookupId(), l.getLookupValue());
        }
        Map<Integer, String> settings = new HashMap<>();
        for (MasterSalaryCalculationSetting s : calcSettingRepository.findActiveByCategoryIdIn(
                typeIdByCategory.keySet().stream().filter(Objects::nonNull).toList())) {
            settings.put(s.getSalaryCategory().getId(), s.getSalaryType());
        }
        Map<Integer, String> out = new HashMap<>();
        typeIdByCategory.forEach((categoryId, typeId) -> {
            String label = typeId != null ? labels.get(typeId) : settings.get(categoryId);
            if (label != null && !label.isBlank()) {
                out.put(categoryId, SalaryType.fromLabel(label).name());
            }
        });
        return out;
    }
}
