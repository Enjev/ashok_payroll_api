package com.jeevantech.payroll.dto.response.employee;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class TaskAssignmentResponse {
    private Long id;
    /** STARTED or COMPLETED. */
    private String status;
    private String date;
    private Long divisionId;
    private String divisionName;
    private Long departmentId;
    private String departmentName;
    private List<Integer> machineIds;
    private String machineNames;
    private List<Integer> taskIds;
    private String taskNames;
    private BigDecimal estimatedHours;
    private String startTime;
    private String endTime;
    private BigDecimal workedHours;
    private Integer noOfPersons;
    private BigDecimal teamRating;
    private String remarks;
    private List<Member> members;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Member {
        private String empNo;
        private String empName;
        private BigDecimal rating;
        private BigDecimal shiftWorkingHours;
    }
}
