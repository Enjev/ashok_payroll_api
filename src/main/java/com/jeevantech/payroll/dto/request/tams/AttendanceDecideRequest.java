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

    /** Admin-overwritten status (nullable = keep original) */
    private String decidedStatus;

    /** Optional remarks from HR admin */
    private String adminRemarks;
}
