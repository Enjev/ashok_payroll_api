package com.jeevantech.payroll.dto.response.tams;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/**
 * <h1>Attendance register — one row per employee, one column per calendar day</h1>
 *
 * <p>For every day in the requested window this reports what the day WAS (present, absent, week
 * off, national holiday, leave, on duty) together with the first IN and last OUT punch times.</p>
 *
 * <h2>Why the day list is explicit</h2>
 *
 * <p>{@link #days} is the actual list of calendar dates in the window, built from the range itself
 * rather than assumed. That is what makes 28-, 29-, 30- and 31-day months all come out correct
 * without special cases: February 2028 produces 29 columns because the range genuinely contains 29
 * dates, not because anything counts months.</p>
 *
 * <p>Every employee's {@code cells} list is the SAME length as {@link #days} and in the same order,
 * including days with no attendance record at all. A renderer can therefore zip the two together
 * positionally and never has to reconcile a ragged grid — a missing day is an explicit cell with a
 * blank code, not an absent entry.</p>
 *
 * <h2>First IN and last OUT</h2>
 *
 * <p>These are read from {@code emp_attend_daily_summary}, which the attendance engine already
 * populates as the earliest IN and latest OUT of the day. The report does NOT re-derive them from
 * raw punches: doing so would risk the register disagreeing with the attendance the month was
 * finalized on, and therefore with the salary that was paid from it.</p>
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AttendanceRegisterResponse {

    private LocalDate fromDate;
    private LocalDate toDate;

    /** Human-readable window, e.g. "August 2026" or "01-08-2026 to 15-08-2026". */
    private String periodLabel;

    private String companyName;

    /** Every calendar date in the window, ascending. Drives the column count. */
    private List<LocalDate> days;

    /** Short day-of-month labels ("1".."31"), aligned with {@link #days}, for column headers. */
    private List<String> dayLabels;

    /** Weekday initials ("M","T","W"...) aligned with {@link #days}, so week-offs are readable. */
    private List<String> dayOfWeek;

    private List<EmployeeRow> employees;

    /** Code → meaning, so the legend is defined by the server and cannot drift per client. */
    private Map<String, String> legend;

    /** Employees asked for that had no attendance rows at all in the window. */
    private List<String> employeesWithNoData;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class EmployeeRow {
        private String empNo;
        private String empName;
        private String department;
        private String designation;

        /** One cell per entry in {@link AttendanceRegisterResponse#days}, same order. */
        private List<DayCell> cells;

        // ── Period totals, counted from the cells ────────────────────────────────────────────
        private BigDecimal presentDays;
        private BigDecimal halfDays;
        private BigDecimal absentDays;
        private BigDecimal weekOffDays;
        private BigDecimal holidayDays;
        private BigDecimal holidayWorkedDays;
        private BigDecimal leaveDays;
        private BigDecimal onDutyDays;

        /**
         * Days the attendance engine could not interpret — typically an IN punch with no matching
         * OUT.
         *
         * <p>These matter more than their count suggests. Consolidation treats an ANOMALY day as
         * absent WITH loss of pay, and the salary engine refuses to pay an employee whose period
         * contains an unresolved anomaly at all. So an anomaly day is frequently the whole reason a
         * person received nothing, which is exactly what someone reading this register is trying to
         * find out. It gets its own bucket and its own legend entry rather than being folded into
         * "absent", because the fix is different: an absence is a fact, an anomaly is a correction
         * waiting to be made in Attendance &gt; Correction.</p>
         */
        private BigDecimal anomalyDays;

        /** Days in the window with no attendance record of any kind. */
        private BigDecimal noRecordDays;

        private BigDecimal totalWorkHours;
        private BigDecimal totalOvertimeHours;

        /**
         * Days on which the employee actually rendered service: present + (half days x 0.5) +
         * holiday worked + on duty.
         *
         * <p><b>This is deliberately NOT a "payable days" figure, and must not be used as one.</b>
         * Whether a week off, a holiday or a leave day is PAID depends on the employee's salary
         * type — a monthly employee is paid for week offs, a daily-wage worker is not (the business
         * rule is that daily workers have no week-off concept at all). The register reads attendance
         * only; it has no access to salary type and therefore cannot decide what is payable.
         *
         * <p>An earlier version of this field did add week offs and holidays and called the result
         * "payable days". For employee 10063 in August 2026 it produced 20 while the payslip paid
         * 16 — a plausible-looking number that contradicted the actual pay. The counts for week
         * offs, holidays and leave are reported separately above so a reader can apply whichever
         * rule genuinely governs that employee.</p>
         */
        private BigDecimal attendedDays;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class DayCell {
        private LocalDate date;

        /** P, HD, A, WO, NH, HW, L, OD — or empty when there is no record for the day. */
        private String code;

        /** Earliest IN as HH:mm, or empty. */
        private String inTime;

        /** Latest OUT as HH:mm, or empty. */
        private String outTime;

        /** Hours worked, or empty. */
        private String workHours;

        /** True when the day falls outside any attendance record — shown distinctly from absent. */
        private boolean noRecord;
    }
}
