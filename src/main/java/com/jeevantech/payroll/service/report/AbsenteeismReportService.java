package com.jeevantech.payroll.service.report;

import com.jeevantech.payroll.dto.response.report.AbsenteeismReportResponse;

import java.time.LocalDate;
import java.util.List;

/**
 * Service contract for the Attendance &amp; Exception Report.
 */
public interface AbsenteeismReportService {

    /**
     * Computes the attendance/exception report for the given parameters.
     *
     * @param queryType    one of CONTINUOUS, TOTAL_IN_PERIOD, LATE_IN, EARLY_OUT, LATE_OUT, EARLY_IN
     * @param startDate    range start (inclusive)
     * @param endDate      range end (inclusive)
     * @param threshold    minimum consecutive/total days for CONTINUOUS/TOTAL_IN_PERIOD;
     *                     ignored (treated as 1) for all other query types
     * @param branchId     optional branch filter
     * @param divisionId   optional division lookup id filter
     * @param departmentId optional department lookup id filter
     * @param designationId optional designation lookup id filter
     * @param categoryId   optional salary-category lookup id filter
     * @param shiftId      optional shift id filter
     * @return list of matching employee exception summaries, sorted by empNo
     */
    List<AbsenteeismReportResponse> getReport(
            String queryType,
            LocalDate startDate,
            LocalDate endDate,
            int threshold,
            Integer branchId,
            Integer divisionId,
            Integer departmentId,
            Integer designationId,
            Integer categoryId,
            Integer shiftId
    );
}
