package com.jeevantech.payroll.service.process.readiness;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.function.Function;

/**
 * One rule of the Step 1 readiness check. Implementations look at the whole member list in bulk
 * (one or two queries, never one per employee) and return what is wrong.
 *
 * <p>To add a rule: register another {@code ReadinessCheck} bean (see {@link StandardReadinessChecks}).
 * The page, the report and the "must be clear before Step 2" gate pick it up with no other change.</p>
 */
public interface ReadinessCheck {

    /** Grouping shown to the user, e.g. "Attendance", "Bank & payment". */
    String area();

    List<ReadinessIssue> check(Context ctx);

    /** What a check is given. */
    record Context(String payMonth, List<String> empNos) {
        public YearMonth month() { return YearMonth.parse(payMonth); }
        public LocalDate monthStart() { return month().atDay(1); }
        public LocalDate monthEnd() { return month().atEndOfMonth(); }
    }

    static ReadinessCheck of(String area, Function<Context, List<ReadinessIssue>> fn) {
        return new ReadinessCheck() {
            @Override public String area() { return area; }
            @Override public List<ReadinessIssue> check(Context ctx) { return fn.apply(ctx); }
        };
    }
}
