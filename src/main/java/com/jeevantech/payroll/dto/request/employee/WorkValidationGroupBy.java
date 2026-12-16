package com.jeevantech.payroll.dto.request.employee;

/** How the Work Validation Report is grouped and ordered. */
public enum WorkValidationGroupBy {
    /** Division > Department > Shift. */
    OVERALL,
    /** Salary category. */
    CATEGORY,
    /** Shift. */
    SHIFT
}
