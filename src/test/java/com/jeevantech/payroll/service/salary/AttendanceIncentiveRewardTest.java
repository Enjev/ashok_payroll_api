package com.jeevantech.payroll.service.salary;

import com.jeevantech.payroll.entity.employee.EmpJobDetail;
import com.jeevantech.payroll.entity.master.MasterAttendanceReward;
import com.jeevantech.payroll.entity.master.MasterSalaryCategory;
import com.jeevantech.payroll.entity.tams.EmpAttendMonthlySummary;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Attendance incentive bands, using the live staging rules for the Worker category (id 2):
 * 0 leaves = 1000, 0.5-1 = 700, 1.5-2 = 400, anything above 2 = nothing.
 *
 * <p>Business rule under test: leaves move in half-day steps; the days of the month BEFORE the
 * date of joining count as absent. Holidays do not enter the count. Every joining day of
 * September 2026 (30 days) and October 2026 (31 days) is crossed with every leave value from 0 to 3.
 */
class AttendanceIncentiveRewardTest {

    private static final int WORKER = 2;
    private static final int STAFF = 1;

    private final AllowanceDeductionPreviewService service =
            new AllowanceDeductionPreviewService(null, null, null, null, null, null, null, null, null, null);

    private static MasterAttendanceReward band(String min, String max, String amount) {
        MasterSalaryCategory cat = new MasterSalaryCategory();
        cat.setId(WORKER);
        MasterAttendanceReward r = new MasterAttendanceReward();
        r.setSalaryCategory(cat);
        r.setMinLeaves(new BigDecimal(min));
        r.setMaxLeaves(new BigDecimal(max));
        r.setRewardAmount(new BigDecimal(amount));
        r.setStatus(1);
        return r;
    }

    private static final Map<Integer, List<MasterAttendanceReward>> RULES = Map.of(WORKER, List.of(
            band("0", "0", "1000"),
            band("0.5", "1", "700"),
            band("1.5", "2", "400")));

    /** Independent oracle: the amount for a total leave count, per the business table. */
    private static int expected(double totalLeaves) {
        if (totalLeaves == 0) return 1000;
        if (totalLeaves >= 0.5 && totalLeaves <= 1) return 700;
        if (totalLeaves >= 1.5 && totalLeaves <= 2) return 400;
        return 0;
    }

    private EmpJobDetail job(int category, LocalDate doj) {
        MasterSalaryCategory cat = new MasterSalaryCategory();
        cat.setId(category);
        EmpJobDetail j = new EmpJobDetail();
        j.setSalaryCategory(cat);
        j.setDateOfJoining(doj);
        return j;
    }

    private EmpAttendMonthlySummary attendance(double leave, double absent) {
        return EmpAttendMonthlySummary.builder()
                .leaveDays(BigDecimal.valueOf(leave))
                .absentDays(BigDecimal.valueOf(absent))
                .build();
    }

    private BigDecimal reward(EmpJobDetail job, EmpAttendMonthlySummary a, YearMonth ym) {
        return service.calculateReward("E1", job, a, RULES, ym).amount();
    }

    @Test
    @DisplayName("Every joining day x every half-day leave value, September and October 2026")
    void everyJoiningDayAndLeaveValue() {
        int cases = 0;
        for (YearMonth ym : List.of(YearMonth.of(2026, 9), YearMonth.of(2026, 10))) {
            // Joined well before the month, on each day of it, on the 1st of next month, and later.
            List<LocalDate> joinDates = new java.util.ArrayList<>();
            joinDates.add(ym.atDay(1).minusMonths(6));
            for (int d = 1; d <= ym.lengthOfMonth(); d++) joinDates.add(ym.atDay(d));
            joinDates.add(ym.plusMonths(1).atDay(1));
            joinDates.add(ym.plusMonths(2).atDay(15));

            for (LocalDate doj : joinDates) {
                final long preJoining = doj.isBefore(ym.atDay(1)) ? 0
                        : doj.isAfter(ym.atEndOfMonth()) ? ym.lengthOfMonth()
                        : doj.getDayOfMonth() - 1L;

                for (int half = 0; half <= 6; half++) {
                    final double leave = half * 0.5;
                    // Same leaves split between leave and absent must give the same answer.
                    for (double absentShare : new double[]{0, leave}) {
                        final double absent = absentShare;
                        final double paidLeave = leave - absent;
                        final double total = leave + preJoining;
                        BigDecimal got = reward(job(WORKER, doj), attendance(paidLeave, absent), ym);
                        assertEquals(0, BigDecimal.valueOf(expected(total)).compareTo(got),
                                () -> "joined " + doj + " in " + ym + " leave " + leave
                                        + " expected " + expected(total) + " got " + got);
                        cases++;
                    }
                }
            }
        }
        assertEquals(true, cases > 700, "ran " + cases + " combinations");
    }

    @Test
    @DisplayName("Joining on the 1st is a full month: no leaves = 1000")
    void joinedOnFirstIsFullMonth() {
        YearMonth ym = YearMonth.of(2026, 10);
        assertEquals(0, new BigDecimal("1000").compareTo(
                reward(job(WORKER, ym.atDay(1)), attendance(0, 0), ym)));
    }

    @Test
    @DisplayName("Joining on the 2nd = 1 absent day = 700 band (employee 13272 in September)")
    void joinedOnSecondFallsInSeventyBand() {
        YearMonth ym = YearMonth.of(2026, 9);
        assertEquals(0, new BigDecimal("700").compareTo(
                reward(job(WORKER, LocalDate.of(2026, 9, 2)), attendance(0, 0), ym)));
    }

    @Test
    @DisplayName("Joining on the 4th (3 days before) or later in the month gets nothing")
    void midMonthJoinerGetsNothing() {
        YearMonth ym = YearMonth.of(2026, 9);
        assertEquals(0, BigDecimal.ZERO.compareTo(
                reward(job(WORKER, LocalDate.of(2026, 9, 4)), attendance(0, 0), ym)));
        assertEquals(0, BigDecimal.ZERO.compareTo(
                reward(job(WORKER, LocalDate.of(2026, 9, 16)), attendance(0, 0), ym)));
    }

    @Test
    @DisplayName("Joining after the month ends gets nothing")
    void futureJoinerGetsNothing() {
        YearMonth ym = YearMonth.of(2026, 9);
        assertEquals(0, BigDecimal.ZERO.compareTo(
                reward(job(WORKER, LocalDate.of(2026, 10, 1)), attendance(0, 0), ym)));
    }

    @Test
    @DisplayName("More than 2 leaves gets nothing, even for a full-month employee")
    void overTwoLeavesGetsNothing() {
        YearMonth ym = YearMonth.of(2026, 9);
        assertEquals(0, BigDecimal.ZERO.compareTo(
                reward(job(WORKER, LocalDate.of(2025, 1, 1)), attendance(0, 2.5), ym)));
    }

    @Test
    @DisplayName("A category with no rules (Staff) gets nothing")
    void categoryWithoutRulesGetsNothing() {
        YearMonth ym = YearMonth.of(2026, 9);
        assertEquals(0, BigDecimal.ZERO.compareTo(
                reward(job(STAFF, LocalDate.of(2025, 1, 1)), attendance(0, 0), ym)));
    }
}
