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
    /** STARTED (in progress while anyone is active) or COMPLETED. */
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
    /** Everyone who has worked on the task (distinct people). */
    private Integer noOfPersons;
    /** People on the task right now. */
    private Integer activeMemberCount;
    private BigDecimal teamRating;
    private String remarks;
    /** Every stint, active or finished, oldest first. */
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
        private String joinedAt;
        /** Null while the person is still on the task. */
        private String leftAt;
        private boolean active;
        /** Hours of this stint (so far, for an active one). */
        private BigDecimal taskHours;
        /** The person's task hours across all tasks that day. */
        private BigDecimal totalTaskHoursToday;
        /** Shift hours not yet used by tasks; null when the shift hours are unknown. */
        private BigDecimal remainingShiftHours;
    }
}
