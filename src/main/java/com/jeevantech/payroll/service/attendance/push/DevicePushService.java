package com.jeevantech.payroll.service.attendance.push;

import com.jeevantech.payroll.entity.tams.AttendanceDevice;
import com.jeevantech.payroll.entity.tams.DeviceCommand;
import com.jeevantech.payroll.entity.tams.DeviceHeartbeat;
import com.jeevantech.payroll.entity.tams.DevicePunchInbox;
import com.jeevantech.payroll.repository.tams.AttendanceDeviceRepository;
import com.jeevantech.payroll.repository.tams.DeviceCommandRepository;
import com.jeevantech.payroll.repository.tams.DeviceHeartbeatRepository;
import com.jeevantech.payroll.service.attendance.push.DevicePushProtocol.AttLine;
import com.jeevantech.payroll.service.attendance.push.DevicePushProtocol.AttlogParse;
import com.jeevantech.payroll.service.attendance.push.DevicePushProtocol.CommandResult;
import com.jeevantech.payroll.service.attendance.push.DevicePushProtocol.DeviceInfo;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * What happens when a machine calls us.
 *
 * <p>The rules, in one place:
 * <ul>
 *   <li>A serial we have never seen becomes a DISCOVERED row. Nothing it sends is kept as a punch,
 *       and its uploads are <b>refused, not acknowledged</b>: a machine only forgets a punch once we
 *       say OK, so after an administrator approves it the whole backlog arrives.</li>
 *   <li>APPROVED and SUSPENDED machines have their punches stored in the inbox untouched. Turning
 *       them into attendance is a separate step, so a payroll-side fault cannot lose a punch.</li>
 *   <li>REJECTED and ARCHIVED machines are told no.</li>
 * </ul>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class DevicePushService {

    /** Status line meaning "I did not store this": the machine keeps the punch and tries again. */
    public static final int REFUSED = 403;

    private static final int MAX_DISCOVERED = 50;
    /** One address may not put more than this many unapproved machines on the list. */
    private static final int MAX_DISCOVERED_PER_IP = 10;
    /** An unapproved machine that has not called for this long no longer counts towards the limits. */
    private static final int DISCOVERED_STALE_DAYS = 7;
    private static final long TOUCH_EVERY_MS = 15_000L;
    private static final long HEARTBEAT_SAMPLE_EVERY_MS = 300_000L;
    private static final int MAX_COMMANDS_PER_CALL = 10;
    private static final SecureRandom RANDOM = new SecureRandom();

    private final AttendanceDeviceRepository deviceRepository;
    private final DeviceCommandRepository commandRepository;
    private final DeviceHeartbeatRepository heartbeatRepository;
    private final DeviceEventLog eventLog;
    private final JdbcTemplate jdbcTemplate;
    private final MachineUserService machineUserService;

    /** How far a punch time may differ from the server clock before it is held for review. */
    @Value("${biometric.push.clock-tolerance-minutes:10}")
    private int clockToleranceMinutes = 10;

    @Value("${biometric.push.heartbeat-seconds:10}")
    private int heartbeatSeconds = 10;

    /**
     * The TimeZone value sent to machines in the settings reply, for machines that set their clock
     * from the server. Empty (the default) sends no TimeZone line at all. eSSL has not confirmed the
     * format for India, so this is set per environment while it is tested on a real machine.
     */
    @Value("${biometric.push.timezone:}")
    private String machineTimeZone = "";

    private final Map<Long, Long> lastTouch = new ConcurrentHashMap<>();
    private final Map<Long, Long> lastHeartbeatSample = new ConcurrentHashMap<>();
    private final Map<Long, Long> lastSettingsLog = new ConcurrentHashMap<>();
    private final Map<Long, Long> lastForeignLog = new ConcurrentHashMap<>();

    /** A machine that keeps asking for its settings is logged once every ten minutes, not every call. */
    private boolean shouldLogSettings(Long deviceId) {
        long now = System.currentTimeMillis();
        Long before = lastSettingsLog.get(deviceId);
        if (before != null && now - before < 600_000L) {
            return false;
        }
        lastSettingsLog.put(deviceId, now);
        return true;
    }

    /** A reply for the controller to send: HTTP status and plain-text body. */
    public record Reply(int status, String body) {
        static Reply ok() {
            return new Reply(200, "OK");
        }

        static Reply text(String body) {
            return new Reply(200, body);
        }

        static Reply refused(String why) {
            return new Reply(REFUSED, why);
        }
    }

    // ── the calls a machine makes ────────────────────────────────────────────────────────────

    /** First request after power-on or a settings change: the machine asks how we want it to behave. */
    @Transactional
    public Reply handshake(String serial, String ip, String model) {
        AttendanceDevice device = contact(serial, ip);
        if (device == null) {
            return Reply.refused("TOO MANY UNAPPROVED MACHINES");
        }
        if (isClosed(device)) {
            return Reply.refused("NOT ACCEPTED");
        }
        if (!isForeign(device, ip) && model != null && !model.isBlank() && !model.strip().equals(device.getModel())) {
            device.setModel(model.strip().length() > 100 ? model.strip().substring(0, 100) : model.strip());
            deviceRepository.save(device);
        }
        if (shouldLogSettings(device.getDeviceId())) {
            log.info("Push: settings sent to serial={} model={} ip={} timezone={}", device.getEsslSerial(),
                    model, ip, machineTimeZone.isBlank() ? "(none)" : machineTimeZone);
        }
        return Reply.text(DevicePushProtocol.handshakeResponse(device.getEsslSerial(), heartbeatSeconds,
                machineTimeZone));
    }

    /** Newer firmware asks for settings this way instead of (or as well as) {@link #handshake}. */
    @Transactional
    public Reply pushConfig(String serial, String ip) {
        AttendanceDevice device = contact(serial, ip);
        if (device == null) {
            return Reply.refused("TOO MANY UNAPPROVED MACHINES");
        }
        if (isClosed(device)) {
            return Reply.refused("NOT ACCEPTED");
        }
        if (shouldLogSettings(device.getDeviceId())) {
            log.info("Push: push settings sent to serial={} ip={} timezone={}", device.getEsslSerial(), ip,
                    machineTimeZone.isBlank() ? "(none)" : machineTimeZone);
        }
        return Reply.text(DevicePushProtocol.pushConfigResponse(heartbeatSeconds, machineTimeZone));
    }

    @Transactional
    public Reply registry(String serial, String ip) {
        AttendanceDevice device = contact(serial, ip);
        if (device == null || isClosed(device)) {
            return Reply.refused("NOT ACCEPTED");
        }
        byte[] code = new byte[8];
        RANDOM.nextBytes(code);
        return Reply.text("RegistryCode=" + HexFormat.of().formatHex(code));
    }

    /**
     * The machine's regular "anything for me?" call. Doubles as its heartbeat. The answer is OK, or
     * the commands waiting for it.
     */
    @Transactional
    public Reply heartbeat(String serial, String ip, String info) {
        AttendanceDevice device = contact(serial, ip);
        if (device == null) {
            return Reply.refused("TOO MANY UNAPPROVED MACHINES");
        }
        if (isClosed(device)) {
            return Reply.refused("NOT ACCEPTED");
        }
        if (isForeign(device, ip)) {
            // Commands can carry fingerprints, faces and passwords, and a serial number is no secret.
            // They stay queued until someone accepts the new address.
            return Reply.ok();
        }
        logInfoOnce(device, info);
        applyInfo(device, DevicePushProtocol.parseInfo(info));

        if (!device.acceptsPunches()) {
            return Reply.ok();
        }
        // People being copied to this machine whose details have arrived from the other machine.
        machineUserService.releaseCopies(device);
        List<DeviceCommand> queued = commandRepository.findByDeviceDeviceIdAndStatusOrderByCommandIdAsc(
                device.getDeviceId(), DeviceCommand.QUEUED, PageRequest.of(0, MAX_COMMANDS_PER_CALL));
        if (queued.isEmpty()) {
            return Reply.ok();
        }
        StringBuilder out = new StringBuilder();
        for (DeviceCommand c : queued) {
            try {
                String line = switch (c.getCommandType()) {
                    case DeviceCommand.PUT_FINGERPRINT -> DevicePushProtocol.formatResolved(c.getCommandId(),
                            machineUserService.fingerprintCommandText(c.getPayload()));
                    case DeviceCommand.COPY_USER -> DevicePushProtocol.formatResolved(c.getCommandId(),
                            machineUserService.copyUserCommandText(c.getPayload()));
                    case DeviceCommand.PUT_FACE -> DevicePushProtocol.formatResolved(c.getCommandId(),
                            machineUserService.faceCommandText(c.getPayload()));
                    default -> DevicePushProtocol.formatCommand(c.getCommandId(), c.getCommandType(), c.getPayload());
                };
                out.append(line).append('\n');
                c.setStatus(DeviceCommand.SENT);
                c.setSentAt(ZonedDateTime.now());
            } catch (IllegalArgumentException e) {
                c.setStatus(DeviceCommand.FAILED);
                c.setCompletedAt(ZonedDateTime.now());
                c.setResultText(e.getMessage());
            }
        }
        commandRepository.saveAll(queued);
        return out.length() == 0 ? Reply.ok() : Reply.text(out.toString());
    }

    /**
     * A table upload. ATTLOG is punches; anything else may carry the people and fingerprints on the
     * machine (OPERLOG, USERINFO, FINGERTMP, BIODATA, ...), which are kept for approved machines.
     */
    @Transactional
    public Reply upload(String serial, String ip, String table, String body) {
        if (!"ATTLOG".equalsIgnoreCase(table)) {
            AttendanceDevice device = contact(serial, ip);
            if (device == null || isClosed(device)) {
                return Reply.refused("NOT ACCEPTED");
            }
            if (device.acceptsPunches() && !ignoredAsForeign(device, ip, table)) {
                machineUserService.ingest(device, table, body);
            }
            return Reply.ok();
        }
        return receiveAttlog(serial, ip, body);
    }

    /**
     * Newer firmware answers a query (the people on the machine, their fingerprints) here instead of
     * as a table upload. The reply names the table and how many lines were received.
     */
    @Transactional
    public Reply queryData(String serial, String ip, String tableName, String body) {
        AttendanceDevice device = contact(serial, ip);
        if (device == null || isClosed(device)) {
            return Reply.refused("NOT ACCEPTED");
        }
        if (!device.acceptsPunches()) {
            return Reply.refused("NOT APPROVED");
        }
        int lines = ignoredAsForeign(device, ip, tableName) ? 0 : machineUserService.ingest(device, tableName, body);
        String table = tableName == null || !tableName.matches("[A-Za-z_]{1,30}") ? "data" : tableName;
        return Reply.text(table + "=" + lines);
    }

    /** The machine reporting how a command went. */
    @Transactional
    public Reply commandResult(String serial, String ip, String body) {
        AttendanceDevice device = contact(serial, ip);
        if (device == null || isClosed(device)) {
            return Reply.refused("NOT ACCEPTED");
        }
        if (ignoredAsForeign(device, ip, "devicecmd")) {
            return Reply.ok();
        }
        for (CommandResult r : DevicePushProtocol.parseCommandResults(body)) {
            commandRepository.findById(r.commandId())
                    .filter(c -> c.getDevice().getDeviceId().equals(device.getDeviceId()))
                    .ifPresent(c -> {
                        boolean ok = r.returnCode() >= 0;
                        c.setStatus(ok ? DeviceCommand.DONE : DeviceCommand.FAILED);
                        c.setCompletedAt(ZonedDateTime.now());
                        c.setResultCode(String.valueOf(r.returnCode()));
                        c.setResultText(r.command());
                        commandRepository.save(c);
                        if (!ok) {
                            log.info("Push: command refused by serial={} id={} type={} return={}",
                                    device.getEsslSerial(), c.getCommandId(), c.getCommandType(), r.returnCode());
                        }
                        machineUserService.onResult(device, c, ok);
                    });
        }
        // Some firmware puts the answer to a query in the same message as the result.
        if (body != null && (body.contains("PIN=") || body.contains("pin=") || body.contains("Pin="))) {
            machineUserService.ingest(device, "devicecmd", body);
        }
        return Reply.ok();
    }

    // ── punches ──────────────────────────────────────────────────────────────────────────────

    private Reply receiveAttlog(String serial, String ip, String body) {
        AttendanceDevice device = contact(serial, ip);
        if (device == null) {
            return Reply.refused("TOO MANY UNAPPROVED MACHINES");
        }
        if (!device.acceptsPunches()) {
            // Not acknowledged on purpose: the machine keeps these punches and resends once approved.
            return Reply.refused("NOT APPROVED");
        }

        AttlogParse parsed = DevicePushProtocol.parseAttlog(body);
        ZoneId deviceZone = zoneOf(device);
        ZoneId serverZone = ZoneId.systemDefault();
        LocalDateTime now = LocalDateTime.now();

        // A punch from an address other than the approved one is kept but not counted until a person
        // accepts that address. The machine is still told OK: holding must not make it resend forever.
        String known = device.getKnownIp();
        boolean foreign = isForeign(device, ip);
        // A late punch says nothing about the clock when the machine could not reach us in between.
        boolean lateBecauseOffline = false;
        int heldForAddress = 0;
        int stored = 0;
        int late = 0;
        LocalDateTime newest = null;
        LocalDateTime newestOfLastLine = null;
        for (AttLine line : parsed.lines()) {
            LocalDateTime punchTime = line.deviceTime().atZone(deviceZone)
                    .withZoneSameInstant(serverZone).toLocalDateTime();
            String hold = clockHold(punchTime, now, parsed.lines().size() == 1);
            if (hold != null && punchTime.isBefore(now) && wasOutOfContact(device, punchTime, now)) {
                hold = null;
                lateBecauseOffline = true;
            }
            boolean future = hold != null;
            boolean beforeCountFrom = !future && !foreign && device.getPushCountFrom() != null
                    && punchTime.isBefore(device.getPushCountFrom().atStartOfDay());
            int rows = jdbcTemplate.update(
                    "INSERT INTO device_punch_inbox (device_id, pin, device_time, punch_time, status_code, "
                            + "verify_code, work_code, raw_line, source_ip, processing_status, message) "
                            + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?) "
                            + "ON CONFLICT (device_id, pin, device_time) DO NOTHING",
                    device.getDeviceId(), line.pin(), line.deviceTime(), punchTime, line.status(),
                    line.verify(), line.workCode(), line.raw(), ip,
                    future || foreign ? "REVIEW" : (beforeCountFrom ? "SKIPPED" : "PENDING"),
                    future ? hold
                            : foreign ? DevicePunchInbox.UNKNOWN_ADDRESS_PREFIX + " " + ip + " (approved address is " + known + ")"
                            : (beforeCountFrom ? "Before the count-from date" : null));
            if (rows > 0) {
                stored++;
                if (foreign) {
                    heldForAddress++;
                }
                if (punchTime.isBefore(now.minusMinutes(30))) {
                    late++;
                }
                if (newest == null || punchTime.isAfter(newest)) {
                    newest = punchTime;
                }
                newestOfLastLine = punchTime;
            }
        }

        if (newest != null) {
            if (device.getLastPunchAt() == null || newest.isAfter(device.getLastPunchAt())) {
                device.setLastPunchAt(newest);
            }
            // A single fresh punch is a live push, so its age is a fair read of the machine's clock.
            if (parsed.lines().size() == 1 && newestOfLastLine != null && !lateBecauseOffline) {
                long drift = Duration.between(newestOfLastLine, now).getSeconds();
                if (Math.abs(drift) < 86_400) {
                    device.setClockDriftSeconds((int) drift);
                }
            }
            deviceRepository.save(device);
        }
        for (String bad : parsed.rejectedLines()) {
            jdbcTemplate.update("INSERT INTO device_rejected_line (device_id, raw_line, line_hash, source_ip) "
                    + "VALUES (?, ?, md5(?), ?) ON CONFLICT (device_id, line_hash) DO NOTHING",
                    device.getDeviceId(), bad, bad, ip);
        }
        if (stored > 0 || parsed.rejected() > 0) {
            Map<String, Object> data = new java.util.LinkedHashMap<>();
            data.put("received", parsed.lines().size());
            data.put("new", stored);
            data.put("duplicates", parsed.lines().size() - stored);
            data.put("late", late);
            if (heldForAddress > 0) {
                data.put("heldUnknownAddress", heldForAddress);
                data.put("address", ip);
            }
            if (parsed.rejected() > 0) {
                data.put("unreadable", parsed.rejected());
                data.put("samples", parsed.rejectedSamples());
            }
            eventLog.record(device, "PUNCH_BATCH", data);
        }
        return Reply.ok();
    }

    /**
     * A reason to hold a punch whose time does not agree with the server clock, or null when it is fine.
     * Ahead of the server by more than the tolerance means the machine clock is fast. A single punch
     * pushed live that is already older than the tolerance means the clock is slow, unless the machine
     * was out of contact in between (see {@link #wasOutOfContact}); older than a day is a resent record,
     * not a clock sign, so it is left alone.
     */
    private String clockHold(LocalDateTime punchTime, LocalDateTime now, boolean liveSingle) {
        long ageSeconds = Duration.between(punchTime, now).getSeconds();
        long tolerance = clockToleranceMinutes * 60L;
        if (ageSeconds < -tolerance) {
            return "Punch time is " + (-ageSeconds / 60) + " minutes ahead of the server; the machine clock may be fast";
        }
        if (liveSingle && ageSeconds > tolerance && ageSeconds < 86_400) {
            return "Punch arrived " + (ageSeconds / 60) + " minutes after it was made; the machine clock may be slow";
        }
        return null;
    }

    /**
     * Whether the machine went quiet for longer than the clock tolerance between the punch and now. A
     * machine in contact leaves a heartbeat row about every five minutes, so a longer gap means it could
     * not reach us and the punch is late for that reason, not because its clock is slow.
     */
    private boolean wasOutOfContact(AttendanceDevice device, LocalDateTime punchTime, LocalDateTime now) {
        LocalDateTime previous = punchTime;
        for (DeviceHeartbeat h : heartbeatRepository.findSince(device.getDeviceId(),
                punchTime.atZone(ZoneId.systemDefault()))) {
            LocalDateTime at = h.getReceivedAt().withZoneSameInstant(ZoneId.systemDefault()).toLocalDateTime();
            if (Duration.between(previous, at).toMinutes() >= clockToleranceMinutes) {
                return true;
            }
            previous = at;
        }
        return Duration.between(previous, now).toMinutes() >= clockToleranceMinutes;
    }

    /** Calling from an address other than the approved one. False until an address has been approved. */
    private static boolean isForeign(AttendanceDevice device, String ip) {
        return device.getKnownIp() != null && ip != null && !ip.equals(device.getKnownIp());
    }

    /**
     * As {@link #isForeign}, noting in the log what was ignored. The machine is still told OK, so it does
     * not resend forever; people and fingerprints can be read again once the address is accepted.
     */
    private boolean ignoredAsForeign(AttendanceDevice device, String ip, String what) {
        if (!isForeign(device, ip)) {
            return false;
        }
        long now = System.currentTimeMillis();
        Long before = lastForeignLog.get(device.getDeviceId());
        if (before == null || now - before >= 600_000L) {
            lastForeignLog.put(device.getDeviceId(), now);
            log.warn("Push: ignored {} from serial={} at unrecognised address {} (approved address is {})",
                    what == null ? "data" : what.replaceAll("[^A-Za-z_]", ""), device.getEsslSerial(), ip,
                    device.getKnownIp());
        }
        return true;
    }

    // ── who is calling ───────────────────────────────────────────────────────────────────────

    /**
     * Finds the machine behind a serial (creating a DISCOVERED row for a new one) and notes that it
     * just called. Returns null when too many unapproved machines are already waiting.
     *
     * @throws IllegalArgumentException when the serial is not shaped like a serial number
     */
    AttendanceDevice contact(String serial, String ip) {
        if (!DevicePushProtocol.isValidSerial(serial)) {
            throw new IllegalArgumentException("Invalid serial number");
        }
        AttendanceDevice device = findBySerial(serial);
        if (device == null) {
            device = discover(serial, ip);
            if (device == null) {
                return null;
            }
        }
        noteContact(device, ip);
        return device;
    }

    private AttendanceDevice findBySerial(String serial) {
        List<AttendanceDevice> rows = deviceRepository.findByEsslSerialIgnoreCase(serial);
        return rows.stream()
                .filter(d -> !AttendanceDevice.Status.ARCHIVED.equals(d.getStatus()))
                .findFirst()
                .orElse(rows.isEmpty() ? null : rows.get(0));
    }

    private AttendanceDevice discover(String serial, String ip) {
        // Two first calls from the same machine must not make two rows.
        jdbcTemplate.queryForObject("SELECT 1 FROM (SELECT pg_advisory_xact_lock(hashtext(?))) x",
                Integer.class, "device-serial:" + serial.toLowerCase(Locale.ROOT));
        AttendanceDevice existing = findBySerial(serial);
        if (existing != null) {
            return existing;
        }
        ZonedDateTime recent = ZonedDateTime.now().minusDays(DISCOVERED_STALE_DAYS);
        if (deviceRepository.countRecentDiscovered(recent) >= MAX_DISCOVERED) {
            log.warn("Push: {} machines already wait for approval; ignoring new serial from {}",
                    MAX_DISCOVERED, ip);
            return null;
        }
        if (ip != null && deviceRepository.countRecentDiscoveredFromIp(ip, recent) >= MAX_DISCOVERED_PER_IP) {
            log.warn("Push: {} unapproved machines already came from {}; ignoring new serial", 
                    MAX_DISCOVERED_PER_IP, ip);
            return null;
        }
        String username = "essl_" + serial.toLowerCase(Locale.ROOT);
        if (deviceRepository.existsByDeviceUsername(username)) {
            username = username + "_" + (System.currentTimeMillis() % 100_000);
        }
        AttendanceDevice device = deviceRepository.save(AttendanceDevice.builder()
                .deviceName("New machine " + serial)
                .deviceUsername(username)
                .esslSerial(serial)
                .deviceKind(AttendanceDevice.Kind.ESSL)
                .deviceType("IN_AND_OUT")
                .status(AttendanceDevice.Status.DISCOVERED)
                .isActive(false)
                .firstSeenAt(ZonedDateTime.now())
                .firstSeenIp(ip)
                .build());
        eventLog.record(device, "DISCOVERED", Map.of("ip", String.valueOf(ip)));
        log.info("Push: new machine discovered, serial={} ip={}", serial, ip);
        return device;
    }

    private void noteContact(AttendanceDevice device, String ip) {
        long nowMs = System.currentTimeMillis();
        Long previous = lastTouch.get(device.getDeviceId());
        boolean ipChanged = ip != null && !ip.equals(device.getLastSeenIp());
        boolean first = device.getFirstSeenAt() == null;
        boolean back = Boolean.TRUE.equals(device.getOfflineAlerted());
        if (!first && !ipChanged && !back && previous != null && nowMs - previous < TOUCH_EVERY_MS) {
            return;
        }
        lastTouch.put(device.getDeviceId(), nowMs);

        // Ordinary machine calls write no log line, so a working machine would be invisible in the
        // log. Say so when one connects: first contact, back after being offline, a new address, or
        // its first call since this server started.
        if (first || back || ipChanged || previous == null) {
            String why = first ? "first contact" : back ? "back online" : ipChanged ? "new address" : "first call since restart";
            log.info("Push: machine connected ({}): serial={} name={} status={} ip={}",
                    why, device.getEsslSerial(), device.getDeviceName(), device.getStatus(), ip);
        }

        if (first) {
            device.setFirstSeenAt(ZonedDateTime.now());
            device.setFirstSeenIp(ip);
            eventLog.record(device, "FIRST_CONTACT", Map.of("ip", String.valueOf(ip)));
        }
        if (ipChanged && device.getLastSeenIp() != null && device.getKnownIp() != null
                && !ip.equals(device.getKnownIp())) {
            Map<String, Object> data = new java.util.LinkedHashMap<>();
            data.put("from", device.getLastSeenIp());
            data.put("to", ip);
            eventLog.record(device, "IP_CHANGED", data);
        }
        if (device.getKnownIp() == null && AttendanceDevice.Status.APPROVED.equals(device.getStatus())) {
            device.setKnownIp(ip);
        }
        if (back) {
            device.setOfflineAlerted(false);
            eventLog.record(device, "CAME_ONLINE");
        }
        device.setLastSeenAt(ZonedDateTime.now());
        device.setLastSeenIp(ip);
        deviceRepository.save(device);

        Long sampled = lastHeartbeatSample.get(device.getDeviceId());
        if (sampled == null || nowMs - sampled >= HEARTBEAT_SAMPLE_EVERY_MS) {
            lastHeartbeatSample.put(device.getDeviceId(), nowMs);
            heartbeatRepository.save(DeviceHeartbeat.builder()
                    .deviceId(device.getDeviceId())
                    .sourceIp(ip)
                    .driftSeconds(device.getClockDriftSeconds())
                    .build());
        }
    }

    /** Machines whose raw INFO has been logged since the server started. */
    private final java.util.Set<Long> infoLogged = java.util.concurrent.ConcurrentHashMap.newKeySet();

    /**
     * Logs the machine's own description once per machine after each restart, so what it reports
     * (and in which position) can be checked against what we read from it.
     */
    private void logInfoOnce(AttendanceDevice device, String info) {
        if (info == null || info.isBlank() || device.getDeviceId() == null || !infoLogged.add(device.getDeviceId())) {
            return;
        }
        String clean = info.replaceAll("[\\p{Cntrl}]", " ");
        log.info("Push: machine info serial={} name={} info={}", device.getEsslSerial(), device.getDeviceName(),
                clean.length() > 300 ? clean.substring(0, 300) : clean);
    }

    private void applyInfo(AttendanceDevice device, DeviceInfo info) {
        boolean changed = false;
        if (info.firmware() != null && !info.firmware().equals(device.getFirmware())) {
            device.setFirmware(info.firmware());
            changed = true;
        }
        if (info.userCount() != null && !info.userCount().equals(device.getUserCount())) {
            device.setUserCount(info.userCount());
            changed = true;
        }
        if (info.logCount() != null && !info.logCount().equals(device.getLogCount())) {
            device.setLogCount(info.logCount());
            changed = true;
        }
        if (info.fingerprintCount() != null && !info.fingerprintCount().equals(device.getFingerprintCount())) {
            device.setFingerprintCount(info.fingerprintCount());
            changed = true;
        }
        if (info.faceCount() != null && !info.faceCount().equals(device.getFaceCount())) {
            device.setFaceCount(info.faceCount());
            changed = true;
        }
        boolean systems = false;
        if (info.fingerprintAlgorithm() != null && !info.fingerprintAlgorithm().equals(device.getFingerprintAlgorithm())) {
            device.setFingerprintAlgorithm(info.fingerprintAlgorithm());
            systems = true;
        }
        if (info.faceAlgorithm() != null && !info.faceAlgorithm().equals(device.getFaceAlgorithm())) {
            device.setFaceAlgorithm(info.faceAlgorithm());
            systems = true;
        }
        if (systems) {
            changed = true;
            log.info("Push: machine biometrics serial={} name={} fingerprints={} faces={} fingerprintSystem={} faceSystem={}",
                    device.getEsslSerial(), device.getDeviceName(), device.getFingerprintCount(), device.getFaceCount(),
                    device.getFingerprintAlgorithm(), device.getFaceAlgorithm());
        }
        if (changed) {
            deviceRepository.save(device);
        }
    }

    private static boolean isClosed(AttendanceDevice device) {
        return AttendanceDevice.Status.REJECTED.equals(device.getStatus())
                || AttendanceDevice.Status.ARCHIVED.equals(device.getStatus());
    }

    static ZoneId zoneOf(AttendanceDevice device) {
        try {
            return ZoneId.of(device.getDeviceTimezone());
        } catch (Exception e) {
            return ZoneId.systemDefault();
        }
    }

    /** Test hook and admin helper: forget cached "last touched" times. */
    void resetThrottles() {
        lastTouch.clear();
        lastHeartbeatSample.clear();
    }
}
