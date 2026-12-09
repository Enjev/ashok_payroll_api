package com.jeevantech.payroll.dto.response.report;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * Week Off report: the week off assigned to each active employee on the employee detail page,
 * with a head count per day. An employee whose week off covers several days (e.g. "Saturday,Sunday")
 * is counted under each of those days.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class WeekOffReportResponse {

    /** Number of active employees covered by the report (after filters). */
    private int totalEmployees;

    /** Employees with no week off assigned. */
    private int notAssigned;

    /** One entry per day, Monday to Sunday. */
    private List<DaySummary> summary;

    /** Every employee in the report, ordered by employee number. */
    private List<Row> employees;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class DaySummary {
        /** Upper-case day name, e.g. "SATURDAY". */
        private String day;
        private int count;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Row {
        private String empNo;
        private String empName;
        private String branchName;
        private String divisionName;
        private String departmentName;
        private String designationName;
        /** Salary category name (e.g. Staff, Worker). */
        private String categoryName;
        /** Assigned week off as stored, e.g. "Saturday,Sunday"; null when not assigned. */
        private String weekOff;
        /** The assigned days, upper-case, Monday to Sunday order. Empty when not assigned. */
        private List<String> weekOffDays;
    }
}
