package com.jeevantech.payroll.service.attendance;

import com.jeevantech.payroll.entity.master.MasterSalaryCategory;
import com.jeevantech.payroll.service.attendance.OvertimeEligibilityPolicyFixtures.Emp;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Which days may carry overtime. Staff and Trainees are salaried for the day; from 1 September 2026
 * their working days earn none, while weekly-off and holiday work stay as they always were.
 */
@DisplayName("Overtime by salary category — the rule")
class OvertimeEligibilityPolicyTest {

    private static final LocalDate SEPT = LocalDate.of(2026, 9, 14);
    private static final LocalDate AUG = LocalDate.of(2026, 8, 31);

    private final OvertimeEligibilityPolicy policy = OvertimeEligibilityPolicyFixtures.fromSeptember(
            Emp.staff("11511"), Emp.trainee("13300"), Emp.worker("10388"));

    @Test
    @DisplayName("a Staff or Trainee working day earns no overtime; a Worker's does")
    void onlyWorkersEarnOvertimeOnAWorkingDay() {
        assertThat(policy.earnsOvertime("11511", SEPT, "PRESENT")).isFalse();
        assertThat(policy.earnsOvertime("13300", SEPT, "HALF_DAY")).isFalse();
        assertThat(policy.earnsOvertime("10388", SEPT, "PRESENT")).isTrue();
    }

    @Test
    @DisplayName("weekly-off and holiday work are not the category's to refuse")
    void calendarDaysAreUnchanged() {
        assertThat(policy.earnsOvertime("11511", SEPT, "WEEK_OFF")).isTrue();
        assertThat(policy.earnsOvertime("11511", SEPT, "HOLIDAY")).isTrue();
        assertThat(policy.earnsOvertime("11511", SEPT, "HOLIDAY_WORKED")).isTrue();
    }

    @Test
    @DisplayName("days before 1 September keep the overtime they were paid with")
    void earlierDaysAreUntouched() {
        assertThat(policy.earnsOvertime("11511", AUG, "PRESENT")).isTrue();
    }

    @Test
    @DisplayName("an employee with no salary category earns overtime, as everyone did before")
    void anUnassignedEmployeeEarnsOvertime() {
        assertThat(policy.earnsOvertime("99999", SEPT, "PRESENT")).isTrue();
    }

    @Test
    @DisplayName("a blank or broken cutover date turns the rule off rather than rewriting history")
    void noDateNoRule() {
        var repository = OvertimeEligibilityPolicyFixtures.repositoryOf(Emp.staff("11511"));
        assertThat(new OvertimeEligibilityPolicy(repository, "").earnsOvertime("11511", SEPT, "PRESENT")).isTrue();
        assertThat(new OvertimeEligibilityPolicy(repository, "1-9-2026").earnsOvertime("11511", SEPT, "PRESENT")).isTrue();
    }

    @Test
    @DisplayName("the payout's check reads the category it already holds")
    void theCategoryOnHand() {
        MasterSalaryCategory staff = MasterSalaryCategory.builder().categoryName("Staff").otEligible(false).build();
        MasterSalaryCategory worker = MasterSalaryCategory.builder().categoryName("Worker").build();

        assertThat(policy.earnsOvertime(staff, SEPT, "PRESENT")).isFalse();
        assertThat(policy.earnsOvertime(staff, SEPT, "WEEK_OFF")).isTrue();
        assertThat(policy.earnsOvertime(worker, SEPT, "PRESENT")).as("defaults to earning").isTrue();
    }

    @Test
    @DisplayName("the refusal names the category")
    void theMessageNamesTheCategory() {
        assertThat(policy.notApplicableMessage("11511"))
                .isEqualTo("Overtime is not applicable for the Staff salary category.");
    }
}
