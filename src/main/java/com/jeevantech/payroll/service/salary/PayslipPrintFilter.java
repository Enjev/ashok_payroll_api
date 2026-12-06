package com.jeevantech.payroll.service.salary;

import java.util.Set;

/**
 * Which payslips a bulk print covers. {@code groups}, when not empty, keeps only those groups.
 */
public record PayslipPrintFilter(
        String payMonth,
        PayslipGrouping grouping,
        Integer branchId,
        Integer divisionId,
        Integer departmentId,
        Integer designationId,
        Integer salaryCategoryId,
        Integer accommodationId,
        String search,
        Set<String> groups) {
}
