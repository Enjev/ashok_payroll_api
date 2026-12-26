package com.jeevantech.payroll.dto.response.tams;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.ZonedDateTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class DeviceCommandResponse {
    private Long commandId;
    private String commandType;
    /** What the command does, in words. */
    private String label;
    private String payload;
    private String status;
    private String createdBy;
    private ZonedDateTime createdAt;
    private ZonedDateTime sentAt;
    private ZonedDateTime completedAt;
    private String resultCode;
    private String resultText;
}
