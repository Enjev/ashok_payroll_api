package com.jeevantech.payroll.service.attendance.push;

import com.jeevantech.payroll.entity.tams.AttendanceDevice;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.ZonedDateTime;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("Machine state shown to administrators")
class MachineMapperTest {

    private static AttendanceDevice device(String status, String kind, ZonedDateTime lastSeen) {
        return AttendanceDevice.builder().status(status).deviceKind(kind).lastSeenAt(lastSeen).build();
    }

    @Test
    @DisplayName("online within the window, offline after it, never-connected when it has never called")
    void states() {
        ZonedDateTime now = ZonedDateTime.now();
        assertEquals("ONLINE", MachineMapper.connectionState(
                device("APPROVED", "ESSL", now.minusMinutes(2)), 5, now));
        assertEquals("OFFLINE", MachineMapper.connectionState(
                device("APPROVED", "ESSL", now.minusMinutes(6)), 5, now));
        assertEquals("NEVER_CONNECTED", MachineMapper.connectionState(
                device("APPROVED", "ESSL", null), 5, now));
        assertEquals("OFFLINE", MachineMapper.connectionState(
                device("SUSPENDED", "ESSL", now.minusHours(1)), 5, now));
    }

    @Test
    @DisplayName("machines not in use, and kiosks, have no connection state")
    void notTracked() {
        ZonedDateTime now = ZonedDateTime.now();
        assertNull(MachineMapper.connectionState(device("DISCOVERED", "ESSL", now), 5, now));
        assertNull(MachineMapper.connectionState(device("REJECTED", "ESSL", now), 5, now));
        assertNull(MachineMapper.connectionState(device("ARCHIVED", "ESSL", now), 5, now));
        assertNull(MachineMapper.connectionState(device("APPROVED", "KIOSK", now), 5, now));
    }

    @Test
    @DisplayName("the address-changed flag needs both addresses and a difference")
    void ipChanged() {
        AttendanceDevice d = AttendanceDevice.builder().knownIp("1.1.1.1").lastSeenIp("1.1.1.1").build();
        assertFalse(MachineMapper.ipChanged(d));
        d.setLastSeenIp("2.2.2.2");
        assertTrue(MachineMapper.ipChanged(d));
        d.setKnownIp(null);
        assertFalse(MachineMapper.ipChanged(d));
    }
}
