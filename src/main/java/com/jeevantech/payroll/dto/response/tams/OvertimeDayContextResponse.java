package com.jeevantech.payroll.dto.response.tams;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "What the manual overtime form needs to know about an employee's day")
public class OvertimeDayContextResponse {

    private String empNo;
    private LocalDate date;

    @Schema(description = "Attendance status already on the day, null when there is none")
    private String dayStatus;

    private String shiftName;
    private LocalTime shiftStart;
    private LocalTime shiftEnd;

    @Schema(description = "First punch of the day, null when none")
    private LocalTime firstIn;

    @Schema(description = "Last punch of the day, null when none")
    private LocalTime lastOut;

    @Schema(description = "False when the employee's salary category earns no overtime on this day")
    private boolean eligible;

    @Schema(description = "Why the employee is not eligible, null when eligible")
    private String notEligibleMessage;

    @Schema(description = "Overtime already requested or approved for the day (rejected and withdrawn excluded)")
    private List<ExistingOvertime> existing;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class ExistingOvertime {
        private LocalTime startTime;
        private LocalTime endTime;
        private Integer minutes;
        private String status;
    }
}
