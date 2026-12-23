package com.jeevantech.payroll.service.attendance.push;

import com.jeevantech.payroll.entity.tams.AttendanceDevice;
import com.jeevantech.payroll.entity.tams.DeviceCommand;
import com.jeevantech.payroll.repository.tams.AttendanceDeviceRepository;
import com.jeevantech.payroll.repository.tams.DeviceCommandRepository;
import com.jeevantech.payroll.repository.tams.DeviceHeartbeatRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.Map;

/** The routine upkeep that keeps the machine picture honest. Called by the scheduler. */
@Slf4j
@Service
@RequiredArgsConstructor
public class DeviceMaintenanceService {

    private static final int RESYNC_DAYS = 3;
    private static final int COMMAND_TIMEOUT_MINUTES = 15;
    private static final int HEARTBEAT_KEEP_DAYS = 14;

    private final AttendanceDeviceRepository deviceRepository;
    private final DeviceCommandRepository commandRepository;
    private final DeviceHeartbeatRepository heartbeatRepository;
    private final DeviceEventLog eventLog;

    @Value("${biometric.push.offline-minutes:5}")
    private int offlineMinutes = 5;

    /** Flags machines that have gone quiet. One event per outage; the next call clears it. */
    @Transactional
    public int flagOfflineMachines() {
        List<AttendanceDevice> quiet = deviceRepository.findNewlyOffline(ZonedDateTime.now().minusMinutes(offlineMinutes));
        for (AttendanceDevice d : quiet) {
            d.setOfflineAlerted(true);
            deviceRepository.save(d);
            eventLog.record(d, "WENT_OFFLINE", Map.of("lastSeen", String.valueOf(d.getLastSeenAt())));
            log.warn("Machine offline: {} (serial {}), last seen {}", d.getDeviceName(), d.getEsslSerial(), d.getLastSeenAt());
        }
        return quiet.size();
    }

    /**
     * Asks every approved machine that has been in touch to resend the last few days of punches.
     * Anything we already hold is ignored on arrival; anything we missed is filled in. This is what
     * turns "almost never loses a punch" into a check rather than a hope.
     */
    @Transactional
    public int queueNightlyResync() {
        LocalDateTime now = LocalDateTime.now();
        String payload = DevicePushProtocol.syncLogsPayload(now.minusDays(RESYNC_DAYS), now);
        int queued = 0;
        for (AttendanceDevice d : deviceRepository.findRecentlySeenApproved(ZonedDateTime.now().minusHours(48))) {
            boolean waiting = commandRepository.existsByDeviceDeviceIdAndCommandTypeAndStatusIn(
                    d.getDeviceId(), DeviceCommand.SYNC_LOGS, List.of(DeviceCommand.QUEUED, DeviceCommand.SENT));
            if (waiting) {
                continue;
            }
            commandRepository.save(DeviceCommand.builder()
                    .device(d).commandType(DeviceCommand.SYNC_LOGS).payload(payload).createdBy("system").build());
            queued++;
        }
        return queued;
    }

    /** A command the machine took but never reported on is marked failed rather than left "sent". */
    @Transactional
    public int expireStaleCommands() {
        List<DeviceCommand> stale = commandRepository.findSentBefore(
                ZonedDateTime.now().minusMinutes(COMMAND_TIMEOUT_MINUTES));
        for (DeviceCommand c : stale) {
            c.setStatus(DeviceCommand.FAILED);
            c.setCompletedAt(ZonedDateTime.now());
            c.setResultText("The machine did not report back");
        }
        commandRepository.saveAll(stale);
        return stale.size();
    }

    @Transactional
    public int purgeOldHeartbeats() {
        return heartbeatRepository.deleteOlderThan(ZonedDateTime.now().minusDays(HEARTBEAT_KEEP_DAYS));
    }
}
