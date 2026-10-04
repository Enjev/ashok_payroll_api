package com.jeevantech.payroll.service.report;

import com.jeevantech.payroll.dto.response.report.AbsenteeismReportResponse;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.time.LocalDate;
import java.util.List;

/**
 * Service contract for the Attendance and Exception Report.
 */
public interface AbsenteeismReportService {

    /**
     * Computes the attendance/exception report for the given parameters
     * and returns a paginated result.
     */
    Page<AbsenteeismReportResponse> getReport(
            String queryType,
            LocalDate startDate,
            LocalDate endDate,
            int threshold,
            Integer branchId,
            Integer divisionId,
            Integer departmentId,
            Integer designationId,
            Integer categoryId,
            Integer shiftId,
            String searchTerm,
            Pageable pageable
    );

    /**
     * Returns the full unpaginated list (used for PDF export internally).
     */
    List<AbsenteeismReportResponse> getReportAll(
            String queryType,
            LocalDate startDate,
            LocalDate endDate,
            int threshold,
            Integer branchId,
            Integer divisionId,
            Integer departmentId,
            Integer designationId,
            Integer categoryId,
            Integer shiftId,
            String searchTerm
    );
    
    /**
     * Exports the report as a PDF byte array.
     */
    byte[] exportToPdf(
            String queryType,
            LocalDate startDate,
            LocalDate endDate,
            int threshold,
            Integer branchId,
            Integer divisionId,
            Integer departmentId,
            Integer designationId,
            Integer categoryId,
            Integer shiftId,
            String searchTerm,
            String groupType
    );
}
