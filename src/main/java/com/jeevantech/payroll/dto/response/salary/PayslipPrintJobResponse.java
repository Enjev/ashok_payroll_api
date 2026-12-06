package com.jeevantech.payroll.dto.response.salary;

import lombok.Builder;
import lombok.Data;

import java.time.LocalDateTime;

/** Progress of a bulk payslip PDF job; counts are payslips. */
@Data
@Builder
public class PayslipPrintJobResponse {
    private Long jobId;
    /** RUNNING, COMPLETED or FAILED. */
    private String status;
    private int total;
    private int ok;
    private int failed;
    private LocalDateTime startedAt;
    private LocalDateTime finishedAt;
    /** Which payslips could not be produced; null when none failed. */
    private String remarks;
    /** True once the PDF is stored and can be downloaded. */
    private boolean ready;
}
