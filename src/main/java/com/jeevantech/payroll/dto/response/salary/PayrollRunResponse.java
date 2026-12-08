package com.jeevantech.payroll.dto.response.salary;

import lombok.Builder;
import lombok.Data;

import java.time.LocalDateTime;
import java.util.List;

@Data
@Builder
public class PayrollRunResponse {
    private Long id;
    private String payMonth;
    private String runType;
    private String status;
    private String remarks;
    
    private String triggeredBy;
    private String triggeredByName;
    private LocalDateTime triggeredAt;

    private String approvedBy;
    private String approvedByName;
    private LocalDateTime approvedAt;

    private String publishedBy;
    private String publishedByName;
    private LocalDateTime publishedAt;
    
    private String revertedBy;
    private String revertedByName;
    private LocalDateTime revertedAt;

    /**
     * Which attempt of the month this is. A rerun creates a new attempt rather than editing the
     * previous one, so the UI can show a month's full history.
     */
    private Integer attemptNo;

    /**
     * Whether this is the LIVE run for the month. Exactly one active run per (payMonth, runType)
     * exists, enforced by a partial unique index. Recalled, discarded and superseded attempts are
     * retained but inactive.
     */
    private Boolean isActive;

    private List<Integer> branchIds;
    private List<Integer> categoryIds;
    private Integer employeeCount;
    private List<Integer> divisionIds;
    private List<Integer> departmentIds;
    private List<Integer> designationIds;
    private String employeeSearch;
}
