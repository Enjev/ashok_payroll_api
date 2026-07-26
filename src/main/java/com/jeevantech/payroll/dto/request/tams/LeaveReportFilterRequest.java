package com.jeevantech.payroll.dto.request.tams;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDate;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "Request object for filtering leave reports")
public class LeaveReportFilterRequest {

    @Schema(description = "Filter by status (e.g., PENDING, APPROVED, REJECTED)")
    private String status;

    @Schema(description = "Filter by branch ID")
    private Integer branchId;

    @Schema(description = "Filter by department ID")
    private Integer departmentId;

    @Schema(description = "Start date for leave period (yyyy-MM-dd)")
    private LocalDate startDate;

    @Schema(description = "End date for leave period (yyyy-MM-dd)")
    private LocalDate endDate;

    @Schema(description = "Search term for employee name or number")
    private String search;
}
