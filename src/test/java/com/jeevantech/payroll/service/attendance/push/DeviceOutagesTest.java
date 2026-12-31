package com.jeevantech.payroll.service.attendance.push;

import com.jeevantech.payroll.dto.response.tams.DeviceConnectivityResponse;
import com.jeevantech.payroll.entity.tams.AttendanceDeviceLog;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class DeviceOutagesTest {

    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 31, 18, 0);

    private static AttendanceDeviceLog event(String type, LocalDateTime at) {
        return AttendanceDeviceLog.builder().eventType(type).createdDateTime(at).build();
    }

    @Test
    void pairsEachOutageNewestFirstAndCountsTheMinutes() {
        DeviceConnectivityResponse r = DeviceOutages.build(List.of(
                event("WENT_OFFLINE", NOW.minusHours(5)), event("CAME_ONLINE", NOW.minusHours(4)),
                event("WENT_OFFLINE", NOW.minusMinutes(30))), true, 30, NOW);

        assertThat(r.getOutageCount()).isEqualTo(2);
        assertThat(r.getOfflineMinutes()).isEqualTo(90);
        assertThat(r.getOutages().get(0).isOngoing()).isTrue();
        assertThat(r.getOutages().get(1).getMinutes()).isEqualTo(60);
    }

    @Test
    void leavesOutOutagesThatEndedBeforeThePeriod() {
        DeviceConnectivityResponse r = DeviceOutages.build(List.of(
                event("WENT_OFFLINE", NOW.minusDays(10)), event("CAME_ONLINE", NOW.minusDays(9))), false, 7, NOW);

        assertThat(r.getOutages()).isEmpty();
    }

    @Test
    void doesNotCallAnOutageOngoingWhenTheMachineIsNotFlaggedOffline() {
        DeviceConnectivityResponse r = DeviceOutages.build(
                List.of(event("WENT_OFFLINE", NOW.minusHours(1))), false, 7, NOW);

        assertThat(r.getOutages().get(0).isOngoing()).isFalse();
        assertThat(r.getOutages().get(0).getMinutes()).isNull();
    }
}
