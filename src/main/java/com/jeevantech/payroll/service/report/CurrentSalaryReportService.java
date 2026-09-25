package com.jeevantech.payroll.service.report;

import com.jeevantech.payroll.dto.response.report.CurrentSalaryReportResponse;

public interface CurrentSalaryReportService {

    CurrentSalaryReportResponse getCurrentSalaryReport(
            Integer branchId,
            Integer divisionId,
            Integer departmentId,
            Integer designationId,
            Integer salaryCategoryId,
            String grade,
            String searchTerm);
}
