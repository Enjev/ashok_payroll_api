package com.jeevantech.payroll.dto.response.report;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * Response DTO for the Attendance &amp; Exception Report.
 * <p>
 * One record per employee summarising all exception occurrences within the
 * queried date range for the chosen query type.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AbsenteeismReportResponse {

    /** Employee identifier. */
    private String empNo;

    /** Full employee name. */
    private String empName;

    /** Salary category name (e.g. "Staff", "Worker"). */
    private String categoryName;

    /** Branch name. */
    private String branchName;

    /** Division name. */
    private String divisionName;

    /** Department name. */
    private String departmentName;

    /** Designation name. */
    private String designationName;

    /** Primary shift name assigned to the employee. */
    private String shiftName;

    /**
     * Total number of exceptional days/occurrences.
     * <ul>
     *   <li>CONTINUOUS / TOTAL_IN_PERIOD - total absent days</li>
     *   <li>LATE_IN / EARLY_OUT / LATE_OUT / EARLY_IN - count of occurrences</li>
     * </ul>
     */
    private int totalAbsentDays;

    /**
     * ISO-8601 dates (YYYY-MM-DD) on which the exception occurred.
     * For absent types these are the absent dates; for late/early types
     * these are the dates the employee was late/early.
     */
    private List<String> absentDates;

    /**
     * Populated only for CONTINUOUS query type.
     * Longest run of consecutive absent days within the period.
     */
    private Integer maxConsecutiveDays;
}
