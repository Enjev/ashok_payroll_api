package com.jeevantech.payroll.service.attendance;

import com.jeevantech.payroll.entity.master.MasterSalaryCategory;
import com.jeevantech.payroll.repository.master.MasterSalaryCategoryRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Whether an employee may earn overtime on a given day.
 *
 * <p>Overtime is paid to workers only; Staff and Trainees are salaried for the day however long it
 * runs. Which categories earn it is {@code master_salary_category.ot_eligible}, set from the Salary
 * Category page. Every place overtime can enter the register asks this one policy: the engine that
 * derives it from the punches, the correction that approves it, an employee's own overtime request,
 * the Overtime Approvals queue, and the payout calculation.
 *
 * <p>It decides overtime on working days only. A weekly-off or holiday worked is handled as it
 * always was — flagged for review, paid by the reviewer's decision or the holiday premium — for
 * every category.
 *
 * <p>Like {@link WorkSessionPolicy} it is dated: days before {@code effective-from} keep the
 * overtime they were paid with when they are recomputed.
 *
 * <pre>
 *   app.attendance.overtime-by-category.effective-from: yyyy-MM-dd
 * </pre>
 *
 * <p>An unset or unparseable date turns the rule off rather than applying it to all of history.
 */
@Slf4j
@Component
public class OvertimeEligibilityPolicy {

    /** Days on which overtime is not a category's to refuse. */
    private static final Set<String> CALENDAR_DAYS = Set.of("WEEK_OFF", "HOLIDAY", "HOLIDAY_WORKED");

    /** An employee's salary category, as far as overtime is concerned. */
    public record Category(String name, boolean earnsOvertime) {
        static final Category UNASSIGNED = new Category(null, true);
    }

    private final MasterSalaryCategoryRepository categoryRepository;
    private final LocalDate effectiveFrom;

    public OvertimeEligibilityPolicy(
            MasterSalaryCategoryRepository categoryRepository,
            @Value("${app.attendance.overtime-by-category.effective-from:}") String effectiveFromRaw) {
        this.categoryRepository = categoryRepository;

        LocalDate parsed = null;
        if (effectiveFromRaw != null && !effectiveFromRaw.isBlank()) {
            try {
                parsed = LocalDate.parse(effectiveFromRaw.trim());
            } catch (DateTimeParseException ex) {
                log.error("app.attendance.overtime-by-category.effective-from is not a valid yyyy-MM-dd date "
                        + "('{}'). Overtime is NOT restricted by salary category.", effectiveFromRaw);
            }
        }
        this.effectiveFrom = parsed;

        if (parsed != null) {
            log.info("Overtime restricted by salary category from {} onward.", parsed);
        } else {
            log.info("Overtime is not restricted by salary category.");
        }
    }

    /** True when the category rule governs this day at all. */
    public boolean governs(LocalDate date, String dayStatus) {
        return effectiveFrom != null && date != null && !date.isBefore(effectiveFrom)
                && (dayStatus == null || !CALENDAR_DAYS.contains(dayStatus));
    }

    /** Whether this employee may carry overtime on this day. */
    public boolean earnsOvertime(String empNo, LocalDate date, String dayStatus) {
        if (!governs(date, dayStatus) || empNo == null) return true;
        return categoryOf(empNo).earnsOvertime();
    }

    /** The same, for a caller that already holds the employee's category. */
    public boolean earnsOvertime(MasterSalaryCategory category, LocalDate date, String dayStatus) {
        if (!governs(date, dayStatus) || category == null) return true;
        return !Boolean.FALSE.equals(category.getOtEligible());
    }

    /**
     * Whether the category allows overtime on a working day of this date — the calendar-day exception
     * aside. What the correction page needs to know before the reviewer has picked a status.
     */
    public boolean categoryEarnsOvertime(Category category, LocalDate date) {
        return !governs(date, null) || category == null || category.earnsOvertime();
    }

    public Category categoryOf(String empNo) {
        return categoriesOf(List.of(empNo)).getOrDefault(empNo, Category.UNASSIGNED);
    }

    public Map<String, Category> categoriesOf(Collection<String> empNos) {
        Map<String, Category> out = new HashMap<>();
        if (empNos == null || empNos.isEmpty()) return out;
        for (MasterSalaryCategoryRepository.OvertimeCategoryRow row : categoryRepository.findOvertimeCategories(empNos)) {
            out.put(row.getEmpNo(), new Category(row.getCategoryName(), !Boolean.FALSE.equals(row.getOtEligible())));
        }
        return out;
    }

    /** What to tell someone who tried to put overtime on such a day. */
    public String notApplicableMessage(String empNo) {
        String name = categoryOf(empNo).name();
        return name != null
                ? "Overtime is not applicable for the " + name + " salary category."
                : "Overtime is not applicable for this employee's salary category.";
    }

    /** Null when the rule is off. */
    public LocalDate getEffectiveFrom() {
        return effectiveFrom;
    }
}
