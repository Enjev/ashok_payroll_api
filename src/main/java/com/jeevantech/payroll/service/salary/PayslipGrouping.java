package com.jeevantech.payroll.service.salary;

import com.jeevantech.payroll.exception.ValidationException;

/** What a bulk payslip print run is grouped by. Division is the default. */
public enum PayslipGrouping {

    DIVISION("Division"),
    SALARY_CATEGORY("Salary category"),
    ACCOMMODATION("Accommodation");

    private final String label;

    PayslipGrouping(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }

    /** Null or blank means the default, Division; anything else must be one of the constants. */
    public static PayslipGrouping parse(String value) {
        if (value == null || value.isBlank()) return DIVISION;
        try {
            return valueOf(value.trim().toUpperCase(java.util.Locale.ENGLISH));
        } catch (IllegalArgumentException e) {
            throw new ValidationException("Group by must be DIVISION, SALARY_CATEGORY or ACCOMMODATION");
        }
    }
}
