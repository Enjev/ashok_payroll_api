package com.jeevantech.payroll.dto.response.employee;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/** Totals for a group (or the whole report): how many people, how they performed, how loaded they were. */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PerformanceStats {
    private int total;
    private int better;
    private int good;
    private int bad;
    /** Machine work: assigned machines above / equal to / below the grade's capacity. */
    private int highCapacity;
    private int equalCapacity;
    private int lowCapacity;
    /** Mean of the rows that carry a numeric efficiency; null when none do. */
    private Double avgEfficiency;
}
