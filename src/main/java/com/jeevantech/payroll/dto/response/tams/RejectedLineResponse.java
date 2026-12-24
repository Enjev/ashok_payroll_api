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
public class RejectedLineResponse {
    private Long lineId;
    private Long deviceId;
    private String deviceName;
    private String rawLine;
    private ZonedDateTime receivedAt;
}
