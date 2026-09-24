package com.jeevantech.payroll.service.report;

import com.jeevantech.payroll.dto.response.report.AllowanceDeductionReportResponse;

public interface AllowanceDeductionReportService {

    AllowanceDeductionReportResponse getAllowanceDeductionReport(
            String payMonth,
            Integer branchId,
            Integer divisionId,
            Integer departmentId,
            Integer designationId,
            String gender,
            String accommodation,
            Integer categoryId,
            String variableType,
            Integer variableId,
            String variableName,
            String searchTerm);
}
