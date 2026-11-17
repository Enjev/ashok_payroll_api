package com.jeevantech.payroll.dto.request.employee;

import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.time.LocalDate;
import java.util.List;

/**
 * Everything the Performance Reports filter bar can narrow by. Empty or missing lists mean "all".
 * Names (division, department, designation, machine) are matched ignoring case.
 */
@Data
public class PerformanceFilterRequest {
    @NotNull(message = "Start date is required")
    private LocalDate startDate;
    @NotNull(message = "End date is required")
    private LocalDate endDate;

    private List<Integer> branchIds;
    private List<String> divisions;
    private List<String> departments;
    private List<String> designations;
    private List<Integer> categoryIds;
    private List<Integer> shiftIds;

    // Machine work only
    private List<String> machines;
    private List<Integer> gradeIds;
    /** High, Equal or Low. */
    private List<String> workLoads;
    private Double effMin;
    private Double effMax;

    /** Matches employee number, name, and (machine work) machine or (task work) task name. */
    private String search;

    /** How to group and order the result; defaults to Division > Department > Shift. */
    private PerformanceGroupBy groupBy;
}
