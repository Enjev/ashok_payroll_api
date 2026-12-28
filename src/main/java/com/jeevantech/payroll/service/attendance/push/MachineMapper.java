package com.jeevantech.payroll.service.attendance.push;

import com.jeevantech.payroll.dto.response.tams.DeviceResponse;
import com.jeevantech.payroll.entity.tams.AttendanceDevice;

import java.time.ZonedDateTime;

/** Builds the device response, including the two derived fields: connection state and IP-changed. */
public final class MachineMapper {

    public static final String ONLINE = "ONLINE";
    public static final String OFFLINE = "OFFLINE";
    public static final String NEVER_CONNECTED = "NEVER_CONNECTED";

    private MachineMapper() {
    }

    /**
     * ONLINE when the machine called within {@code offlineMinutes}, OFFLINE when it has called before
     * but not lately, NEVER_CONNECTED when it never has. Null for machines that are not in use
     * (waiting, rejected, archived) and for kiosks, which this does not track.
     */
    public static String connectionState(AttendanceDevice d, int offlineMinutes, ZonedDateTime now) {
        if (!AttendanceDevice.Kind.ESSL.equals(d.getDeviceKind()) || !d.acceptsPunches()) {
            return null;
        }
        if (d.getLastSeenAt() == null) {
            return NEVER_CONNECTED;
        }
        return d.getLastSeenAt().isBefore(now.minusMinutes(offlineMinutes)) ? OFFLINE : ONLINE;
    }

    public static boolean ipChanged(AttendanceDevice d) {
        return d.getKnownIp() != null && d.getLastSeenIp() != null && !d.getKnownIp().equals(d.getLastSeenIp());
    }

    public static DeviceResponse toResponse(AttendanceDevice d, int offlineMinutes) {
        return DeviceResponse.builder()
                .deviceId(d.getDeviceId())
                .deviceNo(d.getDeviceNo())
                .deviceName(d.getDeviceName())
                .deviceType(d.getDeviceType())
                .esslSerial(d.getEsslSerial())
                .locationId(d.getLocationId())
                .deviceUsername(d.getDeviceUsername())
                .androidDeviceId(d.getAndroidDeviceId())
                .isActive(d.getIsActive())
                .branchId(d.getBranch() != null ? d.getBranch().getBranchId() : null)
                .branchName(d.getBranch() != null ? d.getBranch().getBranchName() : null)
                .lastLoginAt(d.getLastLoginAt())
                .createdDateTime(d.getCreatedDateTime())
                .updatedDateTime(d.getUpdatedDateTime())
                .status(d.getStatus())
                .deviceKind(d.getDeviceKind())
                .model(d.getModel())
                .firmware(d.getFirmware())
                .deviceTimezone(d.getDeviceTimezone())
                .firstSeenAt(d.getFirstSeenAt())
                .firstSeenIp(d.getFirstSeenIp())
                .lastSeenAt(d.getLastSeenAt())
                .lastSeenIp(d.getLastSeenIp())
                .knownIp(d.getKnownIp())
                .ipChanged(ipChanged(d))
                .lastPunchAt(d.getLastPunchAt())
                .clockDriftSeconds(d.getClockDriftSeconds())
                .userCount(d.getUserCount())
                .logCount(d.getLogCount())
                .fingerprintCount(d.getFingerprintCount())
                .faceCount(d.getFaceCount())
                .fingerprintAlgorithm(d.getFingerprintAlgorithm())
                .faceAlgorithm(d.getFaceAlgorithm())
                .approvedBy(d.getApprovedBy())
                .approvedAt(d.getApprovedAt())
                .statusReason(d.getStatusReason())
                .pushProcessingEnabled(d.getPushProcessingEnabled()).pushCountFrom(d.getPushCountFrom())
                .connectionState(connectionState(d, offlineMinutes, ZonedDateTime.now()))
                .build();
    }
}
