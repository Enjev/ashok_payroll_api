package com.jeevantech.payroll.dto.response.employee;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * One node of Division > Department > Shift. Divisions and departments carry {@code children};
 * the innermost (shift) groups carry the employee {@code rows}.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PerformanceGroup<T> {
    private String key;
    /** DIVISION, DEPARTMENT or SHIFT. */
    private String level;
    private String label;
    private PerformanceStats stats;
    private List<PerformanceGroup<T>> children;
    private List<T> rows;
}
