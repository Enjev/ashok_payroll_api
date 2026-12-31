package com.jeevantech.payroll.service.attendance.push;

import com.jeevantech.payroll.dto.response.tams.DeviceConnectivityResponse;
import com.jeevantech.payroll.dto.request.tams.MachineApproveRequest;
import com.jeevantech.payroll.dto.request.tams.MachineCommandRequest;
import com.jeevantech.payroll.dto.request.tams.MachinePreRegisterRequest;
import com.jeevantech.payroll.dto.response.tams.DeviceCommandResponse;
import com.jeevantech.payroll.dto.response.tams.DeviceEventResponse;
import com.jeevantech.payroll.dto.response.tams.DeviceHealthPoint;
import com.jeevantech.payroll.dto.response.tams.DeviceResponse;
import com.jeevantech.payroll.dto.response.tams.InboxPunchResponse;
import com.jeevantech.payroll.dto.response.tams.MachineDetailResponse;
import com.jeevantech.payroll.dto.response.tams.MachineSummaryResponse;
import com.jeevantech.payroll.entity.master.MasterBranch;
import com.jeevantech.payroll.entity.tams.AttendanceDevice;
import com.jeevantech.payroll.entity.tams.DeviceCommand;
import com.jeevantech.payroll.entity.tams.DevicePunchInbox;
import com.jeevantech.payroll.exception.DuplicateResourceException;
import com.jeevantech.payroll.exception.ResourceNotFoundException;
import com.jeevantech.payroll.exception.ValidationException;
import com.jeevantech.payroll.repository.master.MasterBranchRepository;
import com.jeevantech.payroll.repository.tams.AttendanceDeviceLogRepository;
import com.jeevantech.payroll.repository.tams.AttendanceDeviceRepository;
import com.jeevantech.payroll.repository.tams.DeviceCommandRepository;
import com.jeevantech.payroll.repository.tams.DeviceHeartbeatRepository;
import com.jeevantech.payroll.repository.tams.DevicePunchInboxRepository;
import com.jeevantech.payroll.security.SecurityUtils;
import com.jeevantech.payroll.service.attendance.PunchDirectionResolver;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * What an administrator does with machines: approve what has called us, add one ahead of time, pause,
 * resume, archive, ask it to resend punches, and look at how it is doing.
 *
 * <p>A machine is never deleted. Archiving keeps every punch and event it ever produced.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AttendanceMachineService {

    private static final Set<String> APPROVABLE = Set.of(
            AttendanceDevice.Status.DISCOVERED, AttendanceDevice.Status.REJECTED);
    private static final int MAX_SYNC_DAYS = 31;

    private final AttendanceDeviceRepository deviceRepository;
    private final MasterBranchRepository branchRepository;
    private final DevicePunchInboxRepository inboxRepository;
    private final DeviceCommandRepository commandRepository;
    private final DeviceHeartbeatRepository heartbeatRepository;
    private final AttendanceDeviceLogRepository logRepository;
    private final DeviceEventLog eventLog;
    private final PunchDirectionResolver directionResolver;
    private final com.jeevantech.payroll.repository.tams.DeviceRejectedLineRepository rejectedLineRepository;

    @Value("${biometric.push.offline-minutes:5}")
    private int offlineMinutes = 5;

    // ── listing ──────────────────────────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public Page<DeviceResponse> list(String search, String status, String kind, Pageable pageable) {
        return deviceRepository.searchFiltered(
                        com.jeevantech.payroll.service.attendance.AttendanceDeviceService.toSearchPattern(search),
                        blank(status), blank(kind), pageable)
                .map(d -> MachineMapper.toResponse(d, offlineMinutes));
    }

    @Transactional(readOnly = true)
    public MachineSummaryResponse summary() {
        List<AttendanceDevice> inUse = deviceRepository.findByDeviceKindAndStatusIn(
                AttendanceDevice.Kind.ESSL,
                List.of(AttendanceDevice.Status.APPROVED, AttendanceDevice.Status.SUSPENDED));
        ZonedDateTime now = ZonedDateTime.now();
        long online = 0, offline = 0, never = 0, ipChanged = 0, suspended = 0;
        for (AttendanceDevice d : inUse) {
            if (AttendanceDevice.Status.SUSPENDED.equals(d.getStatus())) {
                suspended++;
            }
            String state = MachineMapper.connectionState(d, offlineMinutes, now);
            if (MachineMapper.ONLINE.equals(state)) {
                online++;
            } else if (MachineMapper.OFFLINE.equals(state)) {
                offline++;
            } else if (MachineMapper.NEVER_CONNECTED.equals(state)) {
                never++;
            }
            if (MachineMapper.ipChanged(d)) {
                ipChanged++;
            }
        }
        return MachineSummaryResponse.builder()
                .pendingApproval(deviceRepository.countByStatus(AttendanceDevice.Status.DISCOVERED))
                .online(online).offline(offline).neverConnected(never)
                .suspended(suspended).ipChanged(ipChanged)
                .punchesNeedingReview(inboxRepository.countByProcessingStatus(DevicePunchInbox.REVIEW)
                        + inboxRepository.countByProcessingStatus(DevicePunchInbox.ERROR))
                .unreadableLines(rejectedLineRepository.countByDismissedFalse())
                .build();
    }

    @Transactional(readOnly = true)
    public MachineDetailResponse detail(Long id) {
        AttendanceDevice d = find(id);
        return MachineDetailResponse.builder()
                .device(MachineMapper.toResponse(d, offlineMinutes))
                .punchesToday(inboxRepository.countSince(id, LocalDateTime.now().toLocalDate().atStartOfDay()))
                .punchesWaiting(inboxRepository.countByDeviceDeviceIdAndProcessingStatus(id, DevicePunchInbox.PENDING))
                .punchesNeedingReview(
                        inboxRepository.countByDeviceDeviceIdAndProcessingStatus(id, DevicePunchInbox.REVIEW)
                                + inboxRepository.countByDeviceDeviceIdAndProcessingStatus(id, DevicePunchInbox.ERROR))
                .build();
    }

    // ── approval ─────────────────────────────────────────────────────────────────────────────

    /** Approves a machine that has called us (or re-approves a rejected one). */
    @Transactional
    public DeviceResponse approve(Long id, MachineApproveRequest req) {
        AttendanceDevice d = find(id);
        requireKind(d);
        if (!APPROVABLE.contains(d.getStatus())) {
            throw new ValidationException("Only a machine waiting for approval can be approved (this one is "
                    + d.getStatus() + ")");
        }
        MasterBranch branch = branchRepository.findById(req.getBranchId())
                .orElseThrow(() -> new ResourceNotFoundException("Branch not found with ID: " + req.getBranchId()));
        d.setDeviceName(req.getDeviceName().strip());
        d.setBranch(branch);
        d.setDeviceType(req.getDeviceType());
        d.setDeviceTimezone(validZone(req.getDeviceTimezone(), d.getDeviceTimezone()));
        d.setLocationId(req.getLocationId());
        if (req.getDeviceNo() != null) {
            d.setDeviceNo(req.getDeviceNo());
        }
        d.setStatus(AttendanceDevice.Status.APPROVED);
        d.setIsActive(true);
        d.setKnownIp(d.getLastSeenIp());
        d.setApprovedBy(actor());
        d.setApprovedAt(ZonedDateTime.now());
        d.setStatusReason(null);
        d.setOfflineAlerted(false);
        deviceRepository.save(d);
        eventLog.record(d, "APPROVED", Map.of("by", actor(), "branch", branch.getBranchName()));
        directionResolver.invalidateCache();
        return respond(d);
    }

    @Transactional
    public DeviceResponse reject(Long id, String reason) {
        AttendanceDevice d = find(id);
        requireKind(d);
        if (!AttendanceDevice.Status.DISCOVERED.equals(d.getStatus())) {
            throw new ValidationException("Only a machine waiting for approval can be rejected");
        }
        d.setStatus(AttendanceDevice.Status.REJECTED);
        d.setIsActive(false);
        d.setStatusReason(reason);
        deviceRepository.save(d);
        eventLog.record(d, "REJECTED", reasonData(reason));
        return respond(d);
    }

    /** Pauses a machine. Its punches are still stored, and are processed when it is resumed. */
    @Transactional
    public DeviceResponse suspend(Long id, String reason) {
        AttendanceDevice d = find(id);
        if (!AttendanceDevice.Status.APPROVED.equals(d.getStatus())) {
            throw new ValidationException("Only an approved machine can be suspended");
        }
        d.setStatus(AttendanceDevice.Status.SUSPENDED);
        d.setIsActive(false);
        d.setStatusReason(reason);
        deviceRepository.save(d);
        eventLog.record(d, "SUSPENDED", reasonData(reason));
        directionResolver.invalidateCache();
        return respond(d);
    }

    @Transactional
    public DeviceResponse resume(Long id) {
        AttendanceDevice d = find(id);
        if (!AttendanceDevice.Status.SUSPENDED.equals(d.getStatus())) {
            throw new ValidationException("Only a suspended machine can be resumed");
        }
        d.setStatus(AttendanceDevice.Status.APPROVED);
        d.setIsActive(true);
        d.setStatusReason(null);
        deviceRepository.save(d);
        eventLog.record(d, "RESUMED", Map.of("by", actor()));
        directionResolver.invalidateCache();
        return respond(d);
    }

    /** Retires a machine. It stays in the list and keeps its history; there is no delete. */
    @Transactional
    public DeviceResponse archive(Long id, String reason) {
        AttendanceDevice d = find(id);
        if (AttendanceDevice.Status.ARCHIVED.equals(d.getStatus())) {
            return respond(d);
        }
        d.setStatus(AttendanceDevice.Status.ARCHIVED);
        d.setIsActive(false);
        d.setPushProcessingEnabled(false);
        d.setStatusReason(reason);
        deviceRepository.save(d);
        eventLog.record(d, "ARCHIVED", reasonData(reason));
        directionResolver.invalidateCache();
        return respond(d);
    }

    /** Brings an archived machine back as suspended, so it can be checked before it is resumed. */
    @Transactional
    public DeviceResponse restore(Long id) {
        AttendanceDevice d = find(id);
        if (!AttendanceDevice.Status.ARCHIVED.equals(d.getStatus())) {
            throw new ValidationException("Only an archived machine can be restored");
        }
        requireSerialFree(d.getEsslSerial(), d.getDeviceId());
        d.setStatus(AttendanceDevice.Status.SUSPENDED);
        d.setStatusReason("Restored from archive");
        deviceRepository.save(d);
        eventLog.record(d, "RESTORED", Map.of("by", actor()));
        return respond(d);
    }

    /**
     * Accepts the address the machine is now calling from as its normal one. {@code shown} is the address
     * the administrator saw; if the machine has moved again since, nothing is accepted.
     */
    @Transactional
    public DeviceResponse acceptCurrentIp(Long id, String shown) {
        AttendanceDevice d = find(id);
        if (d.getLastSeenIp() == null) {
            throw new ValidationException("This machine has not called us yet");
        }
        if (shown != null && !shown.isBlank() && !shown.strip().equals(d.getLastSeenIp())) {
            throw new ValidationException("The machine's address has changed again, to " + d.getLastSeenIp()
                    + ". Refresh and check it before accepting.");
        }
        d.setKnownIp(d.getLastSeenIp());
        deviceRepository.save(d);
        // Punches held because they came from this address are released; those older than the
        // count-from date are set aside as usual.
        int released = inboxRepository.releaseHeldFromAddress(d.getDeviceId(), d.getLastSeenIp());
        if (released > 0 && d.getPushCountFrom() != null) {
            inboxRepository.skipPendingBefore(d.getDeviceId(), d.getPushCountFrom().atStartOfDay());
        }
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("ip", d.getLastSeenIp());
        data.put("by", actor());
        data.put("released", released);
        eventLog.record(d, "IP_ACCEPTED", data);
        return respond(d);
    }

    /** Switches on (or off) turning this machine's stored punches into attendance. */
    @Transactional
    public DeviceResponse setProcessing(Long id, boolean enabled, java.time.LocalDate countFrom) {
        AttendanceDevice d = find(id);
        requireKind(d);
        if (enabled && !AttendanceDevice.Status.APPROVED.equals(d.getStatus())) {
            throw new ValidationException("Only an approved machine can have punch processing switched on");
        }
        if (enabled && d.getBranch() == null) {
            throw new ValidationException("Give the machine a branch before switching punch processing on");
        }
        int broughtBack = 0;
        if (enabled) {
            if (countFrom == null) {
                throw new ValidationException("Choose the date this machine's punches start counting from");
            }
            if (countFrom.isAfter(java.time.LocalDate.now().plusDays(1))) {
                throw new ValidationException("The count-from date cannot be in the future");
            }
            d.setPushCountFrom(countFrom);
            // Anything already waiting from before that date is set aside, never counted.
            inboxRepository.skipPendingBefore(d.getDeviceId(), countFrom.atStartOfDay());
            // An earlier date than last time brings back what the later one had set aside.
            broughtBack = inboxRepository.restoreSkippedFrom(d.getDeviceId(), countFrom.atStartOfDay());
        }
        d.setPushProcessingEnabled(enabled);
        deviceRepository.save(d);
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("by", actor());
        if (enabled) {
            data.put("countFrom", countFrom.toString());
            data.put("broughtBack", broughtBack);
        }
        eventLog.record(d, enabled ? "PROCESSING_ON" : "PROCESSING_OFF", data);
        return respond(d);
    }

    /** Adds a machine by serial before it is plugged in; it is approved from the start. */
    @Transactional
    public DeviceResponse preRegister(MachinePreRegisterRequest req) {
        String serial = req.getEsslSerial().strip();
        requireSerialFree(serial, null);
        MasterBranch branch = branchRepository.findById(req.getBranchId())
                .orElseThrow(() -> new ResourceNotFoundException("Branch not found with ID: " + req.getBranchId()));
        String username = "essl_" + serial.toLowerCase(Locale.ROOT);
        if (deviceRepository.existsByDeviceUsername(username)) {
            username = username + "_" + (System.currentTimeMillis() % 100_000);
        }
        AttendanceDevice d = deviceRepository.save(AttendanceDevice.builder()
                .deviceName(req.getDeviceName().strip())
                .deviceUsername(username)
                .esslSerial(serial)
                .deviceNo(req.getDeviceNo())
                .deviceKind(AttendanceDevice.Kind.ESSL)
                .deviceType(req.getDeviceType())
                .deviceTimezone(validZone(req.getDeviceTimezone(), "Asia/Kolkata"))
                .locationId(req.getLocationId())
                .branch(branch)
                .status(AttendanceDevice.Status.APPROVED)
                .isActive(true)
                .approvedBy(actor())
                .approvedAt(ZonedDateTime.now())
                .build());
        eventLog.record(d, "PRE_REGISTERED", Map.of("by", actor()));
        directionResolver.invalidateCache();
        return respond(d);
    }

    // ── commands ─────────────────────────────────────────────────────────────────────────────

    @Transactional
    public DeviceCommandResponse queueCommand(Long id, MachineCommandRequest req) {
        AttendanceDevice d = find(id);
        requireKind(d);
        if (!d.acceptsPunches()) {
            throw new ValidationException("Commands can only be sent to an approved or suspended machine");
        }
        String payload = null;
        if (DeviceCommand.SYNC_LOGS.equals(req.getCommandType())) {
            LocalDateTime to = req.getToTime() != null ? req.getToTime() : LocalDateTime.now();
            LocalDateTime from = req.getFromTime() != null ? req.getFromTime() : to.minusDays(3);
            if (!from.isBefore(to)) {
                throw new ValidationException("The start of the period must be before its end");
            }
            if (Duration.between(from, to).toDays() > MAX_SYNC_DAYS) {
                throw new ValidationException("Ask for at most " + MAX_SYNC_DAYS + " days at a time");
            }
            payload = DevicePushProtocol.syncLogsPayload(from, to);
        }
        DeviceCommand c = commandRepository.save(DeviceCommand.builder()
                .device(d)
                .commandType(req.getCommandType())
                .payload(payload)
                .createdBy(actor())
                .build());
        eventLog.record(d, "COMMAND_QUEUED", Map.of("command", req.getCommandType(), "by", actor()));
        return toResponse(c);
    }

    @Transactional(readOnly = true)
    public List<DeviceCommandResponse> commands(Long id, int limit) {
        find(id);
        return commandRepository.findByDeviceDeviceIdOrderByCommandIdDesc(id, PageRequest.of(0, clamp(limit)))
                .stream().map(AttendanceMachineService::toResponse).toList();
    }

    // ── what the machine has been doing ─────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public Page<DeviceEventResponse> events(Long id, Pageable pageable) {
        find(id);
        return logRepository.findByDeviceDeviceIdOrderByCreatedDateTimeDesc(id, pageable)
                .map(l -> DeviceEventResponse.builder()
                        .logId(l.getLogId()).eventType(l.getEventType())
                        .eventData(l.getEventData()).createdDateTime(l.getCreatedDateTime()).build());
    }

    @Transactional(readOnly = true)
    public DeviceConnectivityResponse connectivity(Long id, int days) {
        AttendanceDevice d = find(id);
        return DeviceOutages.build(
                logRepository.findByDeviceDeviceIdAndEventTypeInOrderByCreatedDateTimeAscLogIdAsc(
                        id, List.of(DeviceOutages.WENT_OFFLINE, DeviceOutages.CAME_ONLINE)),
                Boolean.TRUE.equals(d.getOfflineAlerted()), Math.max(1, Math.min(days, 90)), LocalDateTime.now());
    }

    @Transactional(readOnly = true)
    public Page<InboxPunchResponse> punches(Long id, String status, Pageable pageable) {
        find(id);
        return inboxRepository.findForDevice(id, blank(status), pageable).map(this::toResponse);
    }

    @Transactional(readOnly = true)
    public List<InboxPunchResponse> needingReview(int limit) {
        return inboxRepository.findNeedingReview(PageRequest.of(0, clamp(limit))).stream()
                .map(this::toResponse).toList();
    }

    @Transactional(readOnly = true)
    public List<com.jeevantech.payroll.dto.response.tams.RejectedLineResponse> unreadableLines(int limit) {
        return rejectedLineRepository.findOpen(PageRequest.of(0, clamp(limit))).stream()
                .map(l -> com.jeevantech.payroll.dto.response.tams.RejectedLineResponse.builder()
                        .lineId(l.getLineId()).deviceId(l.getDevice().getDeviceId())
                        .deviceName(l.getDevice().getDeviceName()).rawLine(l.getRawLine())
                        .receivedAt(l.getReceivedAt()).build())
                .toList();
    }

    /** Marks an unreadable line as looked at. The line itself stays on record. */
    @Transactional
    public void dismissUnreadable(Long lineId) {
        if (rejectedLineRepository.dismiss(lineId) == 0) {
            throw new ValidationException("That line is not waiting to be looked at");
        }
    }

    /** Puts a refused or failed punch back in the queue, for example after a locked month is reopened. */
    @Transactional
    public void retryPunch(Long inboxId) {
        DevicePunchInbox row = inboxRepository.findById(inboxId).orElse(null);
        if (inboxRepository.resetForRetry(inboxId) == 0) {
            throw new ValidationException("That punch is not waiting for review");
        }
        // A punch from before the machine's count-from date is set aside, not left waiting forever.
        if (row != null && row.getDevice().getPushCountFrom() != null) {
            inboxRepository.skipPendingBefore(row.getDevice().getDeviceId(),
                    row.getDevice().getPushCountFrom().atStartOfDay());
        }
    }

    /**
     * Puts every punch that failed because of a system problem back in the queue, once the problem is
     * fixed. Punches held for review are left alone: each of those needs a person to decide.
     */
    @Transactional
    public int retryFailedPunches() {
        List<Long> devices = inboxRepository.devicesWithFailedPunches();
        int queued = inboxRepository.resetAllFailed();
        for (AttendanceDevice d : deviceRepository.findAllById(devices)) {
            if (d.getPushCountFrom() != null) {
                inboxRepository.skipPendingBefore(d.getDeviceId(), d.getPushCountFrom().atStartOfDay());
            }
        }
        return queued;
    }

    @Transactional(readOnly = true)
    public List<DeviceHealthPoint> health(Long id, int hours) {
        find(id);
        return heartbeatRepository.findSince(id, ZonedDateTime.now().minusHours(Math.max(1, Math.min(hours, 168))))
                .stream()
                .map(h -> DeviceHealthPoint.builder()
                        .receivedAt(h.getReceivedAt()).sourceIp(h.getSourceIp()).driftSeconds(h.getDriftSeconds())
                        .build())
                .toList();
    }

    // ── helpers ──────────────────────────────────────────────────────────────────────────────

    private AttendanceDevice find(Long id) {
        return deviceRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Device not found with ID: " + id));
    }

    private static void requireKind(AttendanceDevice d) {
        if (!AttendanceDevice.Kind.ESSL.equals(d.getDeviceKind())) {
            throw new ValidationException("This is a kiosk, not a biometric machine");
        }
    }

    private void requireSerialFree(String serial, Long exceptId) {
        boolean taken = deviceRepository.findByEsslSerialIgnoreCase(serial).stream()
                .anyMatch(o -> !AttendanceDevice.Status.ARCHIVED.equals(o.getStatus())
                        && !o.getDeviceId().equals(exceptId));
        if (taken) {
            throw new DuplicateResourceException("A machine with serial '" + serial + "' already exists");
        }
    }

    static String validZone(String requested, String fallback) {
        if (requested == null || requested.isBlank()) {
            return fallback;
        }
        try {
            return ZoneId.of(requested.strip()).getId();
        } catch (Exception e) {
            throw new ValidationException("Unknown time zone: " + requested);
        }
    }

    private DeviceResponse respond(AttendanceDevice d) {
        return MachineMapper.toResponse(d, offlineMinutes);
    }

    private static String actor() {
        return SecurityUtils.currentActorId().orElse("system");
    }

    private static Map<String, Object> reasonData(String reason) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("by", actor());
        if (reason != null && !reason.isBlank()) {
            m.put("reason", reason);
        }
        return m;
    }

    private static String blank(String s) {
        return s == null ? "" : s.strip();
    }

    private static int clamp(int limit) {
        return Math.max(1, Math.min(limit, 200));
    }

    static DeviceCommandResponse toResponse(DeviceCommand c) {
        return DeviceCommandResponse.builder()
                .commandId(c.getCommandId()).commandType(c.getCommandType()).label(label(c)).payload(c.getPayload())
                .status(c.getStatus()).createdBy(c.getCreatedBy()).createdAt(c.getCreatedAt())
                .sentAt(c.getSentAt()).completedAt(c.getCompletedAt())
                .resultCode(c.getResultCode()).resultText(c.getResultText())
                .build();
    }

    /** What a command does, in words, for the command history. */
    static String label(DeviceCommand c) {
        String p = c.getPayload();
        return switch (c.getCommandType()) {
            case DeviceCommand.SYNC_LOGS -> {
                String[] r = p == null ? new String[0] : p.split("\\|");
                yield r.length == 2 ? "Send punches again, " + shortTime(r[0]) + " to " + shortTime(r[1])
                        : "Send punches again";
            }
            case DeviceCommand.INFO -> "Report machine details";
            case DeviceCommand.CHECK -> "Check the connection";
            case DeviceCommand.REBOOT -> "Restart the machine";
            case DeviceCommand.QUERY_USERS -> "Read the list of people";
            case DeviceCommand.QUERY_FINGERPRINTS -> {
                String[] f = p == null ? new String[]{"?"} : p.split("\\|", -1);
                yield f.length == 2 ? "Read finger " + f[1] + " of " + f[0] : "Read fingerprints of " + f[0];
            }
            case DeviceCommand.DELETE_USER -> "Remove " + p;
            case DeviceCommand.QUERY_FACES -> {
                String[] f = p == null ? new String[]{"?"} : p.split("\\|", -1);
                yield "Read face of " + f[0] + (f.length == 2 ? " (way " + f[1] + " of " + DevicePushProtocol.FACE_QUERY_WAYS + ")" : "");
            }
            case DeviceCommand.PUT_FACE -> {
                String[] f = p == null ? new String[0] : p.split(":");
                yield f.length == 3 ? "Write face of " + f[2] : "Write face";
            }
            case DeviceCommand.COPY_USER -> {
                String[] f = p == null ? new String[0] : p.split(":");
                yield f.length == 3 ? "Copy " + f[2] + " with name, card, password and admin level" : "Copy a person";
            }
            case DeviceCommand.SET_USER -> {
                String[] u = p == null ? new String[]{"?"} : p.split("\\|", -1);
                yield "Add " + u[0] + (u.length > 1 && !u[1].isBlank() ? " (" + u[1] + ")" : "");
            }
            case DeviceCommand.PUT_FINGERPRINT -> {
                String[] f = p == null ? new String[0] : p.split(":");
                yield f.length == 4 ? "Write fingerprint of " + f[2] + " (finger " + f[3] + ")" : "Write fingerprint";
            }
            default -> c.getCommandType();
        };
    }

    private static String shortTime(String t) {
        // 2026-12-01 00:00:00 -> 01-12-2026 12:00 AM, as the pages show times
        try {
            return LocalDateTime.parse(t.strip(), java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd H:mm:ss"))
                    .format(java.time.format.DateTimeFormatter.ofPattern("dd-MM-yyyy hh:mm a", Locale.ENGLISH));
        } catch (java.time.format.DateTimeParseException e) {
            return t;
        }
    }

    private InboxPunchResponse toResponse(DevicePunchInbox i) {
        return InboxPunchResponse.builder()
                .inboxId(i.getInboxId())
                .deviceId(i.getDevice().getDeviceId())
                .deviceName(i.getDevice().getDeviceName())
                .pin(i.getPin()).punchTime(i.getPunchTime()).deviceTime(i.getDeviceTime())
                .statusCode(i.getStatusCode()).processingStatus(i.getProcessingStatus())
                .message(i.getMessage()).receivedAt(i.getReceivedAt())
                .build();
    }
}
