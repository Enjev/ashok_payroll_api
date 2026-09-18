package com.jeevantech.payroll.service.salary.engine;

import java.math.BigDecimal;

/**
 * Proration for a <b>daily</b> wage.
 *
 * <pre>
 *   P = W + H + 2*H_dw + L        NO week-off term — see below
 *   f = P                          a day count, not a ratio
 *   earned[k] = contracted[k] * P
 * </pre>
 *
 * <p>Worked example — the golden WORKER case:</p>
 * <pre>
 *   rate 500/day (BASIC 175, DA 150, HRA 125, WA 25, SI 25), worked 25
 *   BASIC 175 * 25 = 4375     DA 150 * 25 = 3750     gross = 500 * 25 = 12,500
 * </pre>
 *
 * <h2>Two things that are easy to get wrong here</h2>
 *
 * <p><b>1. There is no denominator.</b> A daily wage is not a fraction of anything — you multiply
 * the rate by the days. The "month days = 31" figure that appears on the business team's sample
 * sheet for the daily worker is informational; it never enters the calculation. Hence
 * {@link #denominatorDays} returns 0.</p>
 *
 * <p><b>2. Week-offs are not paid, but holidays and paid leave are.</b> The sample sheet showed
 * {@code rate × worked} only, which reads as "nothing but worked days" — but that example simply
 * had no holidays and no paid leave. The business confirmed that daily workers do get holidays and
 * paid leave, with deviations marked absent explicitly, and that <em>daily workers have no week-off
 * concept at all</em>. So the general formula is wider than the sample revealed, and
 * {@link AttendanceDays#paidWeight} omits only the week-off term for DAILY.</p>
 */
public class DailyRateProration implements ProrationStrategy {

    @Override
    public SalaryType salaryType() {
        return SalaryType.DAILY;
    }

    /** A daily wage has no denominator — the factor is a day count, not a ratio. */
    @Override
    public int denominatorDays(AttendanceDays days, CalculationType calculationType) {
        return 0;
    }

    @Override
    public BigDecimal factor(AttendanceDays days, CalculationType calculationType, BigDecimal holidayMultiplier) {
        return days.paidWeight(SalaryType.DAILY, holidayMultiplier);
    }
}

