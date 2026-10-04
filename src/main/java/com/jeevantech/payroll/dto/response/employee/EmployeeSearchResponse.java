package com.jeevantech.payroll.dto.response.employee;

import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Lightweight employee projection used by quick-search autocomplete and the
 * bulk-select picker. All fields are nullable — callers must null-check.
 *
 * <p>Two constructors exist intentionally:
 * <ul>
 *   <li>6-arg: used by the existing {@code searchQuick} JPQL query (no branchId).</li>
 *   <li>7-arg: used by the new {@code searchForBulkSelect} JPQL query (includes branchId).</li>
 * </ul>
 *
 * <p>NOTE: {@code @Builder} is intentionally absent. Lombok's @Builder generates an
 * all-args constructor in field-declaration order, which would conflict with the manually
 * defined 7-arg constructor that has a different parameter order. Use setters instead.
 */
@Data
@NoArgsConstructor
public class EmployeeSearchResponse {
    private String empNo;
    private String empName;
    private String departmentName;
    private String designationName;
    private String branchName;
    private String categoryName;
    /** Branch PK — populated only by the bulk-select query; null in quick-search results. */
    private Integer branchId;

    /**
     * 6-arg constructor for the existing {@code searchQuick} JPQL query.
     * Arg order must match the SELECT clause exactly.
     */
    public EmployeeSearchResponse(String empNo, String empName,
            String departmentName, String designationName,
            String branchName, String categoryName) {
        this.empNo           = empNo;
        this.empName         = empName;
        this.departmentName  = departmentName;
        this.designationName = designationName;
        this.branchName      = branchName;
        this.categoryName    = categoryName;
    }

    /**
     * 7-arg constructor for the new {@code searchForBulkSelect} JPQL query.
     * {@code branchId} comes last (after categoryName) to match field-declaration order,
     * avoiding any conflict with Lombok-generated constructors.
     */
    public EmployeeSearchResponse(String empNo, String empName,
            String departmentName, String designationName,
            String branchName, String categoryName, Integer branchId) {
        this(empNo, empName, departmentName, designationName, branchName, categoryName);
        this.branchId = branchId;
    }
}
