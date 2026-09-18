package com.jeevantech.payroll.dto.response.tams;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDate;
import java.util.List;

/**
 * Result of a rotation run — identical in shape whether it was a dry run or a commit, so the
 * preview an admin approves is literally the same list the commit then writes.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "Result of a shift rotation run")
public class ShiftRotationRunResponse {

    @Schema(description = "The date the rotation was resolved for", example = "2026-08-31")
    private LocalDate asOf;

    @Schema(description = "True if nothing was written", example = "true")
    private Boolean dryRun;

    @Schema(description = "False when the run was declined — wrong weekday, or the loop is not valid")
    private Boolean executed;

    @Schema(description = "Why it ran, or why it did not")
    private String message;

    @Schema(description = "Employees whose shift changed")
    private List<Move> moved;

    @Schema(description = "Employees deliberately left alone, each with the reason")
    private List<Skip> skipped;

    private Integer movedCount;
    private Integer skippedCount;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Move {
        private String empNo;
        private String empName;
        private Integer fromShiftId;
        private String fromShiftCode;
        private String fromShiftName;
        private Integer toShiftId;
        private String toShiftCode;
        private String toShiftName;

        @Schema(description = "First day on the new shift", example = "2026-08-31")
        private LocalDate effectiveFrom;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Skip {
        private String empNo;
        private String empName;
        private String shiftCode;
        private String reason;
    }
}
