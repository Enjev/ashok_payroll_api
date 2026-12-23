package com.jeevantech.payroll.dto.response.tams;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.time.ZonedDateTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class InboxPunchResponse {
    private Long inboxId;
    private Long deviceId;
    private String deviceName;
    private String pin;
    private LocalDateTime punchTime;
    private LocalDateTime deviceTime;
    private String statusCode;
    private String processingStatus;
    private String message;
    private ZonedDateTime receivedAt;
}
