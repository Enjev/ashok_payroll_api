package com.jeevantech.payroll.dto.response.tams;

import com.fasterxml.jackson.annotation.JsonInclude;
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
@JsonInclude(JsonInclude.Include.NON_NULL)
public class DeviceResponse {

    private Long deviceId;
    private Integer deviceNo;
    private String deviceName;
    private String deviceType;
    private String esslSerial;
    private String locationId;
    private String deviceUsername;
    private String androidDeviceId;
    private Boolean isActive;
    private Integer branchId;
    private String branchName;
    private ZonedDateTime lastLoginAt;
    private LocalDateTime createdDateTime;
    private LocalDateTime updatedDateTime;
}
