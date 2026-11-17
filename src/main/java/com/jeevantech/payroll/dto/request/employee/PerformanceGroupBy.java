package com.jeevantech.payroll.dto.request.employee;

/** How the Performance Reports tree is built. Missing means {@link #OVERALL}. */
public enum PerformanceGroupBy {
    /** Division > Department > Shift > employees. */
    OVERALL,
    /** Work grade > employees (machine work only). */
    GRADE,
    /** Machine > employees (machine work only). */
    MACHINE,
    /** Salary category > employees. */
    CATEGORY,
    /** Shift > employees, with no division or department levels. */
    SHIFT
}
