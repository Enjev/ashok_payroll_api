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

    // ── machines that connect to us ──
    /** DISCOVERED, APPROVED, SUSPENDED, REJECTED or ARCHIVED. */
    private String status;
    /** KIOSK or ESSL. */
    private String deviceKind;
    private String model;
    private String firmware;
    private String deviceTimezone;
    private ZonedDateTime firstSeenAt;
    private String firstSeenIp;
    private ZonedDateTime lastSeenAt;
    private String lastSeenIp;
    private String knownIp;
    /** True when the machine is calling from a different address than the one it was approved at. */
    private Boolean ipChanged;
    private LocalDateTime lastPunchAt;
    private Integer clockDriftSeconds;
    private Integer userCount;
    private Integer logCount;
    private Integer fingerprintCount;
    private Integer faceCount;
    private String fingerprintAlgorithm;
    private String faceAlgorithm;
    private String approvedBy;
    private ZonedDateTime approvedAt;
    private String statusReason;
    private Boolean pushProcessingEnabled;
    private java.time.LocalDate pushCountFrom;
    /** ONLINE, OFFLINE or NEVER_CONNECTED for a machine in use; null otherwise. */
    private String connectionState;
}
