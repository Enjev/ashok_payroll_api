package com.jeevantech.payroll.service.process;

import java.util.List;

/**
 * The ordered list of steps in the monthly payroll process.
 *
 * <p>This is the only place that says what the steps are and in what order. Everything else (the
 * page, the gating, the audit log) reads it. To add a step, add one {@link Def} here and, if it can
 * be worked out from data, handle its key in {@code PayrollProcessService#evaluate}; a step with
 * {@link Kind#MANUAL} needs nothing more, it is confirmed by a person and recorded.</p>
 *
 * <ul>
 *   <li>{@code AUTO}: its state is read from data (summaries finalized, run approved ...) and cannot
 *       be ticked by hand, so it can never disagree with the system.</li>
 *   <li>{@code MANUAL}: nothing in the system can say it is done (reviewing the deductions, say), so
 *       a person confirms it, or marks it "not applicable" when it is optional. Both are recorded
 *       with who and when.</li>
 * </ul>
 */
public final class ProcessSteps {

    private ProcessSteps() {}

    public enum Kind { AUTO, MANUAL }

    public record Def(String key, String title, String description, boolean mandatory, Kind kind, String openPath) {}

    public static final String READINESS            = "READINESS";
    public static final String ATTENDANCE_SYNC      = "ATTENDANCE_SYNC";
    public static final String ATTENDANCE_FINALIZE  = "ATTENDANCE_FINALIZE";
    public static final String OVERTIME             = "OVERTIME";
    public static final String INCENTIVES           = "INCENTIVES";
    public static final String ALLOWANCE_DEDUCTION  = "ALLOWANCE_DEDUCTION";
    public static final String LOANS_EL             = "LOANS_EL";
    public static final String PREVIEW              = "PREVIEW";
    public static final String RUN_PAYROLL          = "RUN_PAYROLL";
    public static final String APPROVE              = "APPROVE";
    public static final String PUBLISH              = "PUBLISH";
    public static final String DISTRIBUTE           = "DISTRIBUTE";

    /** In process order. The position here is the step number shown to the user. */
    public static final List<Def> ALL = List.of(
            new Def(READINESS, "Readiness check",
                    "Find every problem that would stop this batch now: open attendance decisions, pending leave and "
                  + "overtime, missing bank or salary setup. Fix them, or hold the employee back for a later batch.",
                    true, Kind.AUTO, null),
            new Def(ATTENDANCE_SYNC, "Sync attendance",
                    "Bring every employee's monthly summary up to date with their daily attendance.",
                    true, Kind.AUTO, "/attendance/monthly-summary"),
            new Def(ATTENDANCE_FINALIZE, "Finalize attendance",
                    "Lock the attendance. After this nobody can change these days without reverting the summary.",
                    true, Kind.AUTO, "/attendance/monthly-summary"),
            new Def(OVERTIME, "Overtime payment",
                    "Calculate and review overtime pay for the month.",
                    false, Kind.MANUAL, "/overtime/payment"),
            // Bonus is NOT part of the salary process: it is always paid separately through Payment
            // Distribution and followed on the Payments Due page.
            new Def(INCENTIVES, "Incentives",
                    "Attendance rewards and any other incentives that go on this month's payslip.",
                    false, Kind.MANUAL, "/salary/allowance-deduction"),
            new Def(ALLOWANCE_DEDUCTION, "Allowances & deductions",
                    "Review the allowances and deductions that apply this month (food, travel and others).",
                    true, Kind.MANUAL, "/salary/allowance-deduction"),
            new Def(LOANS_EL, "Loans, advances & EL on payslip",
                    "Loan instalments, advances recovered, and Earned Leave granted to be paid on this month's payslip. "
                  + "EL paid separately is not part of the salary run: it is followed on the Payments Due page.",
                    false, Kind.MANUAL, "/salary/loans"),
            new Def(PREVIEW, "Salary preview",
                    "Check the projected salary for the batch before running payroll.",
                    true, Kind.MANUAL, "/salary/calculation"),
            new Def(RUN_PAYROLL, "Run payroll",
                    "Create and compute the payroll run for exactly the employees in this batch.",
                    true, Kind.AUTO, null),
            new Def(APPROVE, "Review & approve",
                    "A different person from whoever ran payroll reviews the totals and approves. "
                  + "From here the attendance is locked for good.",
                    true, Kind.AUTO, null),
            new Def(PUBLISH, "Publish payslips",
                    "Generate and publish the payslips.",
                    true, Kind.AUTO, null),
            new Def(DISTRIBUTE, "Payment distribution",
                    "Distribute the salary payments (bank / cash). The batch is closed after this.",
                    true, Kind.AUTO, "/salary/payment-distribution")
    );

    public static Def def(String key) {
        return ALL.stream().filter(d -> d.key().equals(key)).findFirst().orElse(null);
    }

    public static int indexOf(String key) {
        for (int i = 0; i < ALL.size(); i++) if (ALL.get(i).key().equals(key)) return i;
        return -1;
    }
}
