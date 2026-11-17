package com.jeevantech.payroll.dto.response.employee;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * One node of the report tree (Division > Department > Shift, or a single level such as Grade, Machine,
 * Salary Category, or Employee > Shift). Outer groups carry {@code children}; the innermost groups carry the employee
 * {@code rows}.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PerformanceGroup<T> {
    private String key;
    /** DIVISION, DEPARTMENT, SHIFT, GRADE, MACHINE, CATEGORY or EMPLOYEE. */
    private String level;
    private String label;
    private PerformanceStats stats;
    private List<PerformanceGroup<T>> children;
    private List<T> rows;
}
