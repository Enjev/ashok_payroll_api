package com.jeevantech.payroll.dto.response.tams;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.List;

/** How often a machine dropped off, and for how long. */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class DeviceConnectivityResponse {

    private int days;
    private boolean offlineNow;
    private int outageCount;
    private long offlineMinutes;
    /** Newest first. */
    private List<Outage> outages;

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Outage {
        /** The last call before the machine went quiet. */
        private LocalDateTime wentOffline;
        /** Null while the machine is still offline, or when its return was never recorded. */
        private LocalDateTime cameOnline;
        /** Null when the return was never recorded. */
        private Long minutes;
        private boolean ongoing;
    }
}
