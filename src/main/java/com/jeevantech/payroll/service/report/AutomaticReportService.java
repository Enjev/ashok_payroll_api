package com.jeevantech.payroll.service.report;

import com.jeevantech.payroll.dto.response.report.AutomaticReportResponse;

import java.time.LocalDate;
import java.util.List;

public interface AutomaticReportService {

    List<AutomaticReportResponse> getAutomaticReport(
            LocalDate startDate,
            LocalDate endDate,
            Integer branchId,
            Integer divisionId,
            Integer departmentId,
            Integer designationId,
            Integer salaryCategoryId,
            Integer shiftId,
            String punchDirection,
            String searchTerm);
}
