package com.jeevantech.payroll.service.report;

import com.jeevantech.payroll.dto.response.report.ManualAttendanceReportResponse;

import java.time.LocalDate;
import java.util.List;

public interface ManualAttendanceReportService {

    List<ManualAttendanceReportResponse> getManualAttendanceReport(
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
