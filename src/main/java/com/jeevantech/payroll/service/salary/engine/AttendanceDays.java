package com.jeevantech.payroll.service.salary.engine;

import java.math.BigDecimal;

/**
 * The day buckets for one employee for one pay period — STEP 1 of the formula.
 *
 * <p>Every calendar day in the employee's active window belongs to <b>exactly one</b> bucket. That
 * is not an aspiration; it is enforced. If the buckets do not reconcile to the calendar, the per-day
 * rate is silently wrong, so the engine refuses rather than producing a plausible bad number.</p>
 *
 * <h2>Absence is DERIVED, never read</h2>
 * <pre>
 *   A = calendarDaysInPeriod - (W + O + H + H_dw + L)
 * </pre>
 * <p>The business stated the rule directly: <em>"week off + worked + paid leave + holiday should be
 * the calendar days, else we need to calculate those as absent."</em> Deriving absence as the
 * leftover makes reconciliation automatic — there is no way for the buckets to disagree with the
 * calendar, because absence is defined as whatever is left.</p>
 *
 * <p>A negative residual means more days were allocated than the period contains. That is a data
 * fault (double-counted day, bad half-day arithmetic, overlapping leave), and
 * {@link #reconcile} throws rather than letting it become a pay decision.</p>
 *
 * <h2>Operational dependency worth knowing about</h2>
 * <p>What makes the residual rule sound is the nightly {@code ATTENDANCE_DAILY} job (07:05), which
 * creates {@code ABSENT} rows for employees who did not punch. <b>If that job misses a day</b> —
 * server down, deploy window — no employee has a row for that date, and the residual silently
 * absorbs it as absence <em>for the whole workforce</em>. The rule hides the fault instead of
 * exposing it. Guard it by asserting the job succeeded for every date in the period before running
 * payroll; the {@code JobRun} table already records that.</p>
 *
 * @param worked              W — {@code PRESENT} + {@code ON_DUTY}; a half-day contributes 0.5
 * @param weekOff             O — week-off days, already adjusted by the attendance engine (STEP 3).
 *                            Forced to zero for {@link SalaryType#DAILY}.
 * @param holiday             H — holiday not worked; paid 1x
 * @param holidayWorked       H_dw — holiday WORKED; paid <b>2x</b>. Detected upstream via the
 *                            {@code HOLIDAY_PUNCH} flag and HR approval.
 * @param paidLeave           L — approved paid leave (EL / CL); paid 1x
 * @param absent              A — absent / LOP; paid 0x. <b>Derived</b>, see above.
 * @param calendarDaysInPeriod number of calendar days in the employee's active window (STEP 0)
 * @param calendarDaysInMonth  length of the pay month (28-31). The divisor for
 *                            {@link CalculationType#ACTUAL_MONTH_DAYS}: a mid-month joiner or leaver is
 *                            paid for the days they were on the rolls out of the WHOLE month.
 */
public record AttendanceDays(
        BigDecimal worked,
        BigDecimal weekOff,
        BigDecimal holiday,
        BigDecimal holidayWorked,
        BigDecimal paidLeave,
        BigDecimal absent,
        int calendarDaysInPeriod,
        int calendarDaysInMonth
) {

    /** Month length defaults to the window, i.e. a full-month employee. */
    public AttendanceDays(BigDecimal worked, BigDecimal weekOff, BigDecimal holiday, BigDecimal holidayWorked,
                          BigDecimal paidLeave, BigDecimal absent, int calendarDaysInPeriod) {
        this(worked, weekOff, holiday, holidayWorked, paidLeave, absent, calendarDaysInPeriod, calendarDaysInPeriod);
    }

    /**
     * Build the buckets and derive {@code absent} as the residual.
     *
     * @throws IllegalArgumentException if the allocated buckets exceed the calendar days available,
     *         which is always a data fault and never a pay decision
     */
    public static AttendanceDays reconcile(BigDecimal worked,
                                           BigDecimal weekOff,
                                           BigDecimal holiday,
                                           BigDecimal holidayWorked,
                                           BigDecimal paidLeave,
                                           int calendarDaysInPeriod) {
        return reconcile(worked, weekOff, holiday, holidayWorked, paidLeave, calendarDaysInPeriod, calendarDaysInPeriod);
    }

    /** As above, with the pay month's length for the proration divisor (see {@code calendarDaysInMonth}). */
    public static AttendanceDays reconcile(BigDecimal worked,
                                           BigDecimal weekOff,
                                           BigDecimal holiday,
                                           BigDecimal holidayWorked,
                                           BigDecimal paidLeave,
                                           int calendarDaysInPeriod,
                                           int calendarDaysInMonth) {
        BigDecimal w  = nz(worked);
        BigDecimal o  = nz(weekOff);
        BigDecimal h  = nz(holiday);
        BigDecimal hd = nz(holidayWorked);
        BigDecimal l  = nz(paidLeave);

        BigDecimal allocated = w.add(o).add(h).add(hd).add(l);
        BigDecimal residual  = BigDecimal.valueOf(calendarDaysInPeriod).subtract(allocated);

        if (residual.signum() < 0) {
            throw new IllegalArgumentException(
                    "Attendance buckets do not reconcile to the calendar: allocated " + allocated
                    + " day(s) but the period has only " + calendarDaysInPeriod
                    + " (worked=" + w + ", weekOff=" + o + ", holiday=" + h
                    + ", holidayWorked=" + hd + ", paidLeave=" + l + "). "
                    + "This is a data fault — refusing to compute salary on inconsistent days.");
        }
        return new AttendanceDays(w, o, h, hd, l, residual, calendarDaysInPeriod, calendarDaysInMonth);
    }

    /**
     * The paid-day <b>weight</b> {@code P} — STEP 4.
     *
     * <p>Not a count. A worked holiday contributes <b>2.0</b>, because working a holiday earns
     * double wages. Week-offs contribute only for {@link SalaryType#MONTHLY}: a daily wage does not
     * cover rest days, and daily workers have no week-off concept at all.</p>
     *
     * <pre>
     *   MONTHLY:  P = W + O + H + 2*H_dw + L
     *   DAILY:    P = W +     H + 2*H_dw + L
     * </pre>
     */
    public BigDecimal paidWeight(SalaryType salaryType, BigDecimal holidayMultiplier) {
        return paidWeight(salaryType, CalculationType.ACTUAL_MONTH_DAYS, holidayMultiplier);
    }

    public BigDecimal paidWeight(SalaryType salaryType, CalculationType calculationType, BigDecimal holidayMultiplier) {
        BigDecimal p = worked
                .add(holiday)
                .add(holidayWorked.multiply(holidayMultiplier))   // double wages
                .add(paidLeave);
        if (salaryType == SalaryType.MONTHLY) {
            p = p.add(weekOff);
        } else if (salaryType == SalaryType.WEEKLY && (calculationType == CalculationType.DAYS_7 || calculationType == null)) {
            p = p.add(weekOff);
        }
        return p;
    }

    /** Total days accounted for. Always equals {@link #calendarDaysInPeriod} by construction. */
    public BigDecimal totalAllocated() {
        return worked.add(weekOff).add(holiday).add(holidayWorked).add(paidLeave).add(absent);
    }

    private static BigDecimal nz(BigDecimal v) {
        return v == null ? BigDecimal.ZERO : v;
    }
}

