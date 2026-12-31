package com.jeevantech.payroll.dto.response.salary;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

/**
 * One row of the Assign Allowance &amp; Deductions preview.
 *
 * <p>The amount is computed <b>server-side</b> from the master rules (food / travel / attendance
 * reward) and the employee's monthly attendance summary — the frontend only renders these rows.
 * Employees whose calculated amount is 0 are excluded here, so every row is assignable.</p>
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AllowanceDeductionPreviewResponse {

    private String empNo;
    private String empName;
    private String department;
    private String designation;
    private String division;
    private String gender;
    private String accommodation;
    private String branchName;
    private Integer branchId;
    private String salaryCategoryName;

    private String variableName;
    private Integer variableId;
    private BigDecimal amount;
    private String calculationDetail;
    private String payMonth;

    /** Days present plus holidays worked, from the date of joining to the end of the pay month. */
    private BigDecimal workingDays;
    /** Contracted salary approved for the pay month; per month or per day, see {@link #salaryType}. */
    private BigDecimal salary;
    /** MONTHLY, DAILY or WEEKLY. */
    private String salaryType;
}
