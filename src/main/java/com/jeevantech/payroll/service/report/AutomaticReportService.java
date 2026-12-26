package com.jeevantech.payroll.service.report;

import com.jeevantech.payroll.dto.response.report.AutomaticReportResponse;
import com.jeevantech.payroll.dto.response.report.ReportDeviceOption;

import java.time.LocalDate;
import java.util.List;

public interface AutomaticReportService {

    /** @param deviceId optional machine (attendance_devices row id): only its punches */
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
            String searchTerm,
            Long deviceId);

    /** Machines the report can be filtered by: every one ever in use, not those never approved. */
    List<ReportDeviceOption> deviceOptions();
}
