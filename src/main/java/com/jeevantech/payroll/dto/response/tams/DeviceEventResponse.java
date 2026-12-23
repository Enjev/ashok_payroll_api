package com.jeevantech.payroll.dto.response.tams;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class DeviceEventResponse {
    private Long logId;
    private String eventType;
    /** The event's details as JSON text. */
    private String eventData;
    private LocalDateTime createdDateTime;
}
