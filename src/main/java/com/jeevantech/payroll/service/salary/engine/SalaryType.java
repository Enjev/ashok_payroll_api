package com.jeevantech.payroll.service.salary.engine;

/**
 * How an employee's contracted salary is expressed, which decides <em>which formula applies</em> —
 * not merely which numbers go into one shared formula.
 *
 * <p>The difference is real and it is the single biggest behavioural split in the engine:</p>
 * <pre>
 *   MONTHLY  contracted salary is a monthly amount.  Rest days and holidays are inclusive.
 *            paid weight P = W + O + H + 2*H_dw + L        earned = contracted * (P / D)
 *
 *   DAILY    contracted salary is a per-day rate.    Week-offs are NOT paid at all.
 *            paid weight P = W +     H + 2*H_dw + L        earned = contracted * P
 * </pre>
 *
 * <p>A monthly salary is understood to already cover Sundays; a daily wage is not. Holidays and
 * paid leave <em>are</em> paid for daily workers — only week-offs are absent from their model.</p>
 */
public enum SalaryType {

    /** Contracted as a monthly amount. Week-offs, holidays and paid leave are all paid. */
    MONTHLY,

    /**
     * Contracted as a per-day rate. Holidays and paid leave are paid; <b>week-offs are not</b>,
     * and daily workers have no week-off concept at all.
     */
    DAILY,

    /**
     * Reserved. Not implemented — {@code SalaryFormula} rejects it rather than silently falling
     * back to MONTHLY and paying the wrong amount.
     */
    WEEKLY;

    /** Strict parse for the save path: only MONTHLY, DAILY or WEEKLY (any case) are accepted. */
    public static SalaryType parseStrict(String label) {
        if (label == null || label.isBlank()) {
            throw new com.jeevantech.payroll.exception.ValidationException("Salary type is required");
        }
        return switch (label.trim().toUpperCase()) {
            case "MONTHLY" -> MONTHLY;
            case "DAILY" -> DAILY;
            case "WEEKLY" -> WEEKLY;
            default -> throw new com.jeevantech.payroll.exception.ValidationException(
                    "Unknown salary type '" + label.trim() + "'. Allowed: MONTHLY, DAILY, WEEKLY");
        };
    }

    /** Lenient parse used when READING stored rows: unknown or blank text means MONTHLY. */
    public static SalaryType fromLabel(String label) {
        if (label == null) return MONTHLY;
        return switch (label.trim().toUpperCase()) {
            case "DAILY"  -> DAILY;
            case "WEEKLY" -> WEEKLY;
            default       -> MONTHLY;
        };
    }
}
