package com.jeevantech.payroll.dto.request.salary;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

import java.util.List;

/** What to print: a month, how to group it, and the same filters the list on screen uses. */
@Data
public class PayslipPrintExportRequest {

    @NotBlank
    private String payMonth;

    /** DIVISION (default), SALARY_CATEGORY or ACCOMMODATION. */
    private String groupBy;

    private Integer branchId;
    private Integer divisionId;
    private Integer departmentId;
    private Integer designationId;
    private Integer salaryCategoryId;
    private Integer accommodationId;
    private String search;

    /** Print only these groups (by name). Empty or missing means every group. */
    private List<String> groups;
}
