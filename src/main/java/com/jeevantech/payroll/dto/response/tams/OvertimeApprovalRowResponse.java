package com.jeevantech.payroll.dto.response.tams;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;

/**
 * One line on the Overtime Approvals screen. It is either an overtime request or an attendance
 * correction that carries overtime; the screen shows both the same way, so the server hands them
 * over already merged.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "A row of the overtime approvals queue")
public class OvertimeApprovalRowResponse {

    @Schema(description = "Stable row key: the request id, or decide_<id> for a correction row")
    private String key;

    @Schema(description = "emp_overtime id for a request row, the decide id for a correction row")
    private Long overtimeId;

    @Schema(description = "Set only on a correction row")
    private Long decideId;

    @Schema(description = "The overtime request to act on. For a correction row, set only when the "
            + "correction is decided and just the request is awaiting approval")
    private Long otRequestId;

    private String empNo;
    private String empName;
    private String shift;
    private LocalDate overtimeDate;
    private LocalTime otStartTime;
    private LocalTime otEndTime;
    private Integer otMinutes;
    private BigDecimal otRateMultiplier;
    private String comments;
    private String reason;

    @Schema(description = "PENDING, APPROVED, REJECTED, or 'OT Above Threshold' for a correction awaiting decision")
    private String status;

    @Schema(description = "EMPLOYEE_REQUEST or ATTENDANCE_CORRECTION")
    private String source;

    @Schema(description = "The attendance flag a correction row came from; null on a request")
    private String flagType;

    private String createdDateTime;
    private Integer branchId;
    private Integer divisionId;
    private Integer departmentId;
    private Integer designationId;
    private Integer salaryCategoryId;
    private String gender;
    private Integer accommodationId;
}
