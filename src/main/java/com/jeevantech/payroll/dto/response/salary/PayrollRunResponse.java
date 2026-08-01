package com.jeevantech.payroll.dto.response.salary;

import lombok.Builder;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@Builder
public class PayrollRunResponse {
    private Long id;
    private String payMonth;
    private String runType;
    private String status;
    private String remarks;
    
    private String triggeredBy;
    private LocalDateTime triggeredAt;
    
    private String approvedBy;
    private LocalDateTime approvedAt;
    
    private String publishedBy;
    private LocalDateTime publishedAt;
    
    private String revertedBy;
    private LocalDateTime revertedAt;
}
