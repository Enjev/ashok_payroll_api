package com.jeevantech.payroll.dto.request.tams;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalTime;
import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AttendanceDecideRequest {

    private Long decideId;

    /** For bulk operations */
    private List<Long> decideIds;

    /** Admin-overwritten punch-in time (nullable = keep original) */
    private LocalTime decidedInTime;

    /** Admin-overwritten punch-out time (nullable = keep original) */
    private LocalTime decidedOutTime;

    /** Admin-overwritten overtime minutes (0 = remove OT, null = keep original) */
    private Integer decidedOtMins;

    /**
     * Optional. Worked minutes the reviewer settled from the day's work sessions. When given, it is
     * the day's work hours instead of first-in to last-out, which would count a gap between two
     * stints as work.
     */
    private Integer decidedWorkMins;

    /**
     * Optional. The day's stints as HR settled them. When given, the day's in, out and work hours
     * come from the ticked ones and {@code decidedInTime}/{@code decidedOutTime} are ignored.
     */
    private List<com.jeevantech.payroll.service.attendance.AttendanceStint> decidedStints;

    /** Admin-overwritten status (nullable = keep original) */
    private String decidedStatus;

    /** Optional remarks from HR admin */
    private String adminRemarks;
}
