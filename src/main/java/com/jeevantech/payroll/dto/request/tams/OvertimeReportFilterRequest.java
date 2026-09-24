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
@Schema(description = "Request object for filtering overtime reports")
public class OvertimeReportFilterRequest {

    @Schema(description = "Filter by overtime status (e.g., PENDING, APPROVED, REJECTED, WITHDRAWN)")
    private String status;

    @Schema(description = "Filter by branch ID")
    private Integer branchId;

    @Schema(description = "Filter by department ID")
    private Integer divisionId;

    @Schema(description = "Filter by department ID")
    private Integer departmentId;

    @Schema(description = "Filter by designation ID")
    private Integer designationId;

    @Schema(description = "Start date for overtime period (yyyy-MM-dd)")
    private LocalDate startDate;

    @Schema(description = "End date for overtime period (yyyy-MM-dd)")
    private LocalDate endDate;

    @Schema(description = "Search term for employee name or employee number")
    private String search;
}
