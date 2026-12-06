package com.jeevantech.payroll.dto.response.salary;

import java.math.BigDecimal;
import java.util.List;

/**
 * The payslips of one month as a bulk print run will lay them out: grouped, and in employee-number
 * order inside each group. Serves both the on-screen list and the PDF job, so what is shown is what
 * gets printed.
 *
 * @param excluded active payslips of the month that are not published (for example flagged for
 *                 review because the net pay is negative). They are left out of the run.
 */
public record PayslipPrintPlan(
        String payMonth,
        String payMonthLabel,
        String grouping,
        String groupingLabel,
        int total,
        int excluded,
        List<Group> groups) {

    public record Group(String name, int count, BigDecimal netTotal, List<Row> rows) {
    }

    public record Row(
            Long payslipId,
            String empNo,
            String empName,
            String designation,
            String division,
            String salaryCategory,
            String accommodation,
            BigDecimal paidDays,
            BigDecimal gross,
            BigDecimal deductions,
            BigDecimal net) {
    }
}
