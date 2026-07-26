package com.jeevantech.payroll.dto.response.salary;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AssignmentHistoryResponse {

    private Long id;
    private Long assignmentId;
    private String empNo;
    private String calculationName;
    private String action; // CREATED, UPDATED, DELETED
    private String oldValue;
    private String newValue;
    private String changedBy;
    private LocalDateTime changedDateTime;
}
