package com.jeevantech.payroll.dto.response.tams;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "Detailed attendance status with grace period calculations")
public class DetailedAttendanceStatusDTO {

    @Schema(description = "Main attendance status (PRESENT, ABSENT, HALF_DAY, etc)", example = "PRESENT")
    private String mainStatus;

    @Schema(description = "Detailed status. Values: NORMAL | LATE_ENTRY | EARLY_PUNCH_IN | EARLY_PUNCH_IN_ALLOWED | EARLY_PUNCH_OUT | EARLY_PUNCH_OUT_ALLOWED | EARLY_PUNCH_IN_OUT | MISSED_OUT | MISSED_IN", example = "LATE_ENTRY")
    private String detailStatus;

    @Schema(description = "Whether employee punched in after grace-in time (late entry)", example = "false")
    private Boolean lateEntry;

    @Schema(description = "Whether employee punched in before shift start time", example = "false")
    private Boolean earlyPunchIn;

    @Schema(description = "Whether early punch-in is within the shift's allowed early-in window", example = "true")
    private Boolean earlyPunchInWithGrace;

    @Schema(description = "Whether employee punched out before shift end time", example = "false")
    private Boolean earlyPunchOut;

    @Schema(description = "Whether early punch-out is within the shift's allowed early-out window", example = "false")
    private Boolean earlyPunchOutWithGrace;

    @Schema(description = "Whether employee missed punch out (IN recorded but no OUT)", example = "false")
    private Boolean missedOut;

    @Schema(description = "Whether employee missed punch in (OUT recorded but no IN)", example = "false")
    private Boolean missedIn;

    @Schema(description = "Minutes early for IN punch", example = "10")
    private Integer minutesEarlyIn;

    @Schema(description = "Minutes early for OUT punch", example = "0")
    private Integer minutesEarlyOut;

    @Schema(description = "Minutes late for IN punch (after graceInTime)", example = "0")
    private Integer minutesLate;

    @Schema(description = "Human-readable description of the status")
    private String statusDescription;
}
