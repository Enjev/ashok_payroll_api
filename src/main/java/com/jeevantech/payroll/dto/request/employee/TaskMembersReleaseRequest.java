package com.jeevantech.payroll.dto.request.employee;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalTime;
import java.util.List;

/**
 * Taking people off a running task, optionally moving them to another one. Each person is rated for
 * their stint as they leave. Releasing the last active member closes the task and needs
 * {@code confirmClose}.
 *
 * <p>To move people, set exactly one of {@code targetAssignmentId} (join a running task) or
 * {@code newTask} (start a new team with them). The new team's date comes from the source task and
 * its start time is {@code leaveTime}.</p>
 */
@Data
public class TaskMembersReleaseRequest {

    @NotNull(message = "Leave time is required")
    private LocalTime leaveTime;

    @NotEmpty(message = "Select at least one employee")
    @Valid
    private List<TaskCompletionRequest.MemberRating> members;

    private boolean confirmClose;

    /** Move to this running task. */
    private Long targetAssignmentId;

    /** Or start this new task with the moved people. */
    @Valid
    private NewTask newTask;

    @Data
    public static class NewTask {
        private Long divisionId;
        private Long departmentId;
        private List<Integer> machineIds;

        @NotEmpty(message = "Select at least one task")
        private List<Integer> taskIds;

        @NotNull(message = "Estimated hours is required")
        @DecimalMin(value = "0.01", message = "Estimated hours must be greater than 0")
        @DecimalMax(value = "24.0", message = "Estimated hours cannot exceed 24")
        private BigDecimal estimatedHours;
    }
}
