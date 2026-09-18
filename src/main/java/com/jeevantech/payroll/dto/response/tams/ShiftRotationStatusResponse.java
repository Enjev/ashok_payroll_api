package com.jeevantech.payroll.dto.response.tams;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalTime;
import java.util.List;

/**
 * Health of the shift rotation loop, as shown in the banner on the shift list.
 *
 * <p>The loop is only {@code ACTIVE} when following {@code passesOnToShiftId} from any
 * rotational shift returns to the start having visited every rotational shift exactly once.
 * Anything short of that is {@code PENDING}: the rotation job does nothing and {@link #problems}
 * names each shift that has to be fixed, so an admin can build the loop up over several saves
 * without the schedule ever being half-applied.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "Health of the shift rotation loop")
public class ShiftRotationStatusResponse {

    public static final String STATE_NO_ROTATION = "NO_ROTATION";
    public static final String STATE_PENDING     = "PENDING";
    public static final String STATE_ACTIVE      = "ACTIVE";

    @Schema(description = "NO_ROTATION, PENDING or ACTIVE", example = "ACTIVE")
    private String state;

    @Schema(description = "True only when the loop closes over every rotational shift", example = "true")
    private Boolean valid;

    @Schema(description = "The shared rotation weekday, once one has been set", example = "MONDAY")
    private String rotationWeekday;

    @Schema(description = "One-line summary for the banner")
    private String message;

    @Schema(description = "Everything blocking the loop from closing. Empty when valid.")
    private List<String> problems;

    @Schema(description = "The loop in handover order, starting from the lowest shift id. Empty unless valid.")
    private List<LoopStep> loop;

    @Schema(description = "How many active shifts are marked rotational", example = "3")
    private Integer rotationalShiftCount;

    @Schema(description = "How many active shifts exist in total", example = "5")
    private Integer totalActiveShiftCount;

    /**
     * False while only one shift exists: rotation needs a second shift to pass employees on to,
     * which is why the toggle is disabled on the very first shift an org creates.
     */
    @Schema(description = "False when there are too few shifts for rotation to be possible", example = "true")
    private Boolean canEnableRotation;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @Schema(description = "One shift's place in the rotation loop")
    public static class LoopStep {
        private Integer shiftId;
        private String shiftCode;
        private String shiftName;
        private LocalTime startTime;
        private LocalTime endTime;
        private Boolean isNextDay;
        private Integer passesOnToShiftId;
        private String passesOnToShiftCode;
        private String passesOnToShiftName;

        @Schema(description = "Employees currently rostered on this shift", example = "42")
        private Long employeeCount;
    }
}
