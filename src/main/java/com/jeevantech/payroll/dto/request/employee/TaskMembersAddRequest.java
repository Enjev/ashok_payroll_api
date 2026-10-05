package com.jeevantech.payroll.dto.request.employee;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.time.LocalTime;
import java.util.List;

/** Adding people to a task that is already running. They join at {@code joinTime}. */
@Data
public class TaskMembersAddRequest {

    @NotNull(message = "Join time is required")
    private LocalTime joinTime;

    @NotEmpty(message = "Select at least one employee")
    @Valid
    private List<TaskAssignmentRequest.Member> members;
}
