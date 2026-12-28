package com.jeevantech.payroll.service.attendance.push;

import com.jeevantech.payroll.dto.request.tams.FingerprintCopyRequest;
import com.jeevantech.payroll.dto.request.tams.PeopleCopyRequest;
import com.jeevantech.payroll.dto.response.tams.DeviceCommandResponse;
import com.jeevantech.payroll.dto.response.tams.FingerprintCopyResponse;
import com.jeevantech.payroll.dto.response.tams.MachineUsersResponse;
import com.jeevantech.payroll.dto.response.tams.PeopleCopyResponse;
import com.jeevantech.payroll.dto.response.tams.PersonCopyRow;
import com.jeevantech.payroll.entity.tams.AttendanceDevice;
import com.jeevantech.payroll.entity.tams.DeviceCommand;
import com.jeevantech.payroll.entity.tams.DeviceFace;
import com.jeevantech.payroll.entity.tams.DeviceFingerprint;
import com.jeevantech.payroll.entity.tams.DevicePersonCopy;
import com.jeevantech.payroll.entity.tams.DeviceUser;
import com.jeevantech.payroll.exception.ResourceNotFoundException;
import com.jeevantech.payroll.exception.ValidationException;
import com.jeevantech.payroll.repository.tams.AttendanceDeviceRepository;
import com.jeevantech.payroll.repository.tams.DeviceCommandRepository;
import com.jeevantech.payroll.repository.tams.DeviceFaceRepository;
import com.jeevantech.payroll.repository.tams.DeviceFingerprintRepository;
import com.jeevantech.payroll.repository.tams.DevicePersonCopyRepository;
import com.jeevantech.payroll.repository.tams.DeviceUserRepository;
import com.jeevantech.payroll.security.SecurityUtils;
import com.jeevantech.payroll.service.attendance.push.DevicePushProtocol.FaceLine;
import com.jeevantech.payroll.service.attendance.push.DevicePushProtocol.FingerprintLine;
import com.jeevantech.payroll.service.attendance.push.DevicePushProtocol.MachineUserLine;
import com.jeevantech.payroll.service.attendance.push.DevicePushProtocol.UserDataParse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The people on each machine: reading the list from a machine, adding and removing people, and
 * copying fingerprints from one machine to others.
 *
 * <p>Everything a machine is asked to do goes through the command queue, so it happens on the
 * machine's next call (within seconds while it is online). What the machine sends back is stored
 * here when it arrives. Fingerprint templates stay on the server; the browser only sees counts.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class MachineUserService {

    private static final List<String> OPEN = List.of(DeviceCommand.QUEUED, DeviceCommand.SENT);
    private static final int MAX_PEOPLE = 500;

    private final AttendanceDeviceRepository deviceRepository;
    private final DeviceCommandRepository commandRepository;
    private final DeviceUserRepository userRepository;
    private final DeviceFingerprintRepository fingerprintRepository;
    private final DeviceEventLog eventLog;
    private final JdbcTemplate jdbcTemplate;
    private final DevicePersonCopyRepository copyRepository;
    private final DeviceFaceRepository faceRepository;

    /** How long after the source machine's last answer a copy waits, so late uploads can land first. */
    static final long SETTLE_SECONDS = 15;
    /** A copy whose source machine has not answered in this long is given up. */
    static final long GIVE_UP_HOURS = 2;

    // ── what machines send ──────────────────────────────────────────────────────────────────

    /**
     * Stores the people and fingerprints in an upload (any table other than punches). Returns how many
     * lines were read, for the reply some firmware expects.
     */
    @Transactional
    public int ingest(AttendanceDevice device, String table, String body) {
        UserDataParse parsed = DevicePushProtocol.parseUserData(body);
        ZonedDateTime now = ZonedDateTime.now();
        for (MachineUserLine u : parsed.users()) {
            DeviceUser row = userRepository.findByDeviceIdAndPin(device.getDeviceId(), u.pin())
                    .orElseGet(() -> DeviceUser.builder().deviceId(device.getDeviceId()).pin(u.pin()).build());
            if (u.name() != null) {
                row.setName(u.name());
            }
            if (u.privilege() != null) {
                row.setPrivilege(u.privilege());
            }
            row.setCard(u.card());
            row.setHasPassword(u.hasPassword());
            row.setPassword(u.password());
            row.setSource(DeviceUser.FROM_MACHINE);
            row.setLastSeenAt(now);
            userRepository.save(row);
        }
        for (FingerprintLine f : parsed.fingerprints()) {
            DeviceFingerprint row = fingerprintRepository
                    .findByDeviceIdAndPinAndFingerIndex(device.getDeviceId(), f.pin(), f.finger())
                    .orElseGet(() -> DeviceFingerprint.builder().deviceId(device.getDeviceId())
                            .pin(f.pin()).fingerIndex(f.finger()).build());
            row.setTemplate(f.template());
            row.setTemplateSize(f.size());
            row.setValidFlag(f.valid());
            row.setTemplateFormat(f.format());
            row.setMajorVer(f.majorVer());
            row.setMinorVer(f.minorVer());
            row.setCopiedFromDeviceId(null);
            row.setReceivedAt(now);
            fingerprintRepository.save(row);
            // A fingerprint means the person is on the machine, even if their user line has not come yet.
            if (userRepository.findByDeviceIdAndPin(device.getDeviceId(), f.pin()).isEmpty()) {
                userRepository.save(DeviceUser.builder().deviceId(device.getDeviceId()).pin(f.pin())
                        .lastSeenAt(now).build());
            }
        }
        for (FaceLine f : parsed.faces()) {
            DeviceFace row = faceRepository
                    .findByDeviceIdAndPinAndTemplateFormatAndBioTypeAndFaceNoAndFaceIndex(device.getDeviceId(), f.pin(),
                            f.format(), f.bioType(), f.no(), f.index())
                    .orElseGet(() -> DeviceFace.builder().deviceId(device.getDeviceId()).pin(f.pin())
                            .templateFormat(f.format()).bioType(f.bioType()).faceNo(f.no()).faceIndex(f.index()).build());
            row.setTemplate(f.template());
            row.setTemplateSize(f.size());
            row.setValidFlag(f.valid());
            row.setMajorVer(f.majorVer());
            row.setMinorVer(f.minorVer());
            row.setCopiedFromDeviceId(null);
            row.setReceivedAt(now);
            faceRepository.save(row);
            if (userRepository.findByDeviceIdAndPin(device.getDeviceId(), f.pin()).isEmpty()) {
                userRepository.save(DeviceUser.builder().deviceId(device.getDeviceId()).pin(f.pin())
                        .lastSeenAt(now).build());
            }
        }
        if (!parsed.users().isEmpty() || !parsed.fingerprints().isEmpty() || !parsed.faces().isEmpty()) {
            log.info("Push: people received from serial={} table={} users={} fingerprints={} faceTemplates={} other={}",
                    device.getEsslSerial(), table, parsed.users().size(), parsed.fingerprints().size(),
                    parsed.faces().size(), parsed.otherLines());
            Map<String, Object> data = new LinkedHashMap<>();
            data.put("table", String.valueOf(table));
            data.put("users", parsed.users().size());
            data.put("fingerprints", parsed.fingerprints().size());
            data.put("faceTemplates", parsed.faces().size());
            eventLog.record(device, "PEOPLE_RECEIVED", data);
        }
        return parsed.users().size() + parsed.fingerprints().size() + parsed.faces().size() + parsed.otherLines();
    }

    /** Keeps our copy of the machine's people in step once the machine says a command worked. */
    @Transactional
    public void onResult(AttendanceDevice device, DeviceCommand c, boolean ok) {
        if (!ok) {
            askForFaceAnotherWay(device, c);
            return;
        }
        Long deviceId = device.getDeviceId();
        switch (c.getCommandType()) {
            case DeviceCommand.QUERY_USERS -> {
                // Whoever the machine did not mention in its full list is no longer on it.
                if (c.getSentAt() != null) {
                    userRepository.deleteNotSeenSince(deviceId, c.getSentAt().minusSeconds(5));
                }
            }
            case DeviceCommand.SET_USER -> {
                String[] p = c.getPayload().split("\\|", -1);
                DeviceUser row = userRepository.findByDeviceIdAndPin(deviceId, p[0])
                        .orElseGet(() -> DeviceUser.builder().deviceId(deviceId).pin(p[0])
                                .source(DeviceUser.SENT).build());
                row.setName(p[1]);
                row.setPrivilege(parseIntOr(p[2], 0));
                if (p.length > 3 && !p[3].isBlank()) {
                    row.setCard(p[3]);
                }
                row.setLastSeenAt(ZonedDateTime.now());
                userRepository.save(row);
            }
            case DeviceCommand.PUT_FACE -> {
                FaceRef ref = FaceRef.parse(c.getPayload());
                faceRepository.findById(ref.faceId()).ifPresent(src -> {
                    DeviceFace copy = faceRepository.findByDeviceIdAndPinAndTemplateFormatAndBioTypeAndFaceNoAndFaceIndex(
                                    deviceId, src.getPin(), src.getTemplateFormat(), src.getBioType(), src.getFaceNo(),
                                    src.getFaceIndex())
                            .orElseGet(() -> DeviceFace.builder().deviceId(deviceId).pin(src.getPin())
                                    .templateFormat(src.getTemplateFormat()).bioType(src.getBioType())
                                    .faceNo(src.getFaceNo()).faceIndex(src.getFaceIndex()).build());
                    if (copy.getFaceId() != null && copy.getFaceId().equals(src.getFaceId())) {
                        return;
                    }
                    copy.setTemplate(src.getTemplate());
                    copy.setTemplateSize(src.getTemplateSize());
                    copy.setValidFlag(src.getValidFlag());
                    copy.setMajorVer(src.getMajorVer());
                    copy.setMinorVer(src.getMinorVer());
                    copy.setCopiedFromDeviceId(src.getDeviceId());
                    copy.setReceivedAt(ZonedDateTime.now());
                    faceRepository.save(copy);
                });
            }
            case DeviceCommand.COPY_USER -> {
                CopyRef ref = CopyRef.parse(c.getPayload());
                copyRepository.findById(ref.copyId()).ifPresent(job -> {
                    CopyDetails d = copyDetails(job);
                    DeviceUser row = userRepository.findByDeviceIdAndPin(deviceId, d.pin())
                            .orElseGet(() -> DeviceUser.builder().deviceId(deviceId).pin(d.pin()).build());
                    row.setName(d.name());
                    row.setPrivilege(d.privilege());
                    if (d.card() != null) {
                        row.setCard(d.card());
                    }
                    if (d.password() != null) {
                        row.setPassword(d.password());
                        row.setHasPassword(true);
                    }
                    row.setSource(DeviceUser.SENT);
                    row.setLastSeenAt(ZonedDateTime.now());
                    userRepository.save(row);
                });
            }
            case DeviceCommand.DELETE_USER -> {
                userRepository.deleteOne(deviceId, c.getPayload());
                fingerprintRepository.deleteForPin(deviceId, c.getPayload());
                faceRepository.deleteForPin(deviceId, c.getPayload());
            }
            case DeviceCommand.PUT_FINGERPRINT -> {
                FingerprintRef ref = FingerprintRef.parse(c.getPayload());
                fingerprintRepository.findById(ref.fingerprintId()).ifPresent(src -> {
                    DeviceFingerprint copy = fingerprintRepository
                            .findByDeviceIdAndPinAndFingerIndex(deviceId, src.getPin(), src.getFingerIndex())
                            .orElseGet(() -> DeviceFingerprint.builder().deviceId(deviceId)
                                    .pin(src.getPin()).fingerIndex(src.getFingerIndex()).build());
                    if (copy.getFingerprintId() != null && copy.getFingerprintId().equals(src.getFingerprintId())) {
                        return;
                    }
                    copy.setTemplate(src.getTemplate());
                    copy.setTemplateSize(src.getTemplateSize());
                    copy.setValidFlag(src.getValidFlag());
                    copy.setTemplateFormat(src.getTemplateFormat());
                    copy.setMajorVer(src.getMajorVer());
                    copy.setMinorVer(src.getMinorVer());
                    copy.setCopiedFromDeviceId(src.getDeviceId());
                    copy.setReceivedAt(ZonedDateTime.now());
                    fingerprintRepository.save(copy);
                });
            }
            default -> {
                // nothing to keep for the other commands
            }
        }
    }

    /** The text that writes a stored fingerprint to a machine; used when the command is sent. */
    @Transactional(readOnly = true, noRollbackFor = IllegalArgumentException.class)
    public String fingerprintCommandText(String payload) {
        FingerprintRef ref = FingerprintRef.parse(payload);
        DeviceFingerprint f = fingerprintRepository.findById(ref.fingerprintId())
                .orElseThrow(() -> new IllegalArgumentException("That fingerprint is no longer stored"));
        return DevicePushProtocol.fingerprintText(f.getPin(), f.getFingerIndex(), f.getTemplate(),
                f.getTemplateSize(), f.getValidFlag(), f.getTemplateFormat(), f.getMajorVer(), f.getMinorVer());
    }

    // ── the control page ────────────────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public MachineUsersResponse machineUsers(Long deviceId) {
        AttendanceDevice device = find(deviceId);
        Map<String, Employee> employees = employees();
        Map<String, Integer> faces = new HashMap<>();
        for (Object[] row : faceRepository.countByPin(deviceId)) {
            faces.put((String) row[0], ((Number) row[1]).intValue());
        }
        Map<String, Integer> fingerprints = new HashMap<>();
        for (Object[] row : fingerprintRepository.countByPin(deviceId)) {
            fingerprints.put((String) row[0], ((Number) row[1]).intValue());
        }
        Map<String, String> pending = new HashMap<>();
        boolean readPending = false;
        for (DeviceCommand c : commandRepository.findByDeviceDeviceIdAndStatusIn(deviceId, OPEN)) {
            if (DeviceCommand.QUERY_USERS.equals(c.getCommandType())) {
                readPending = true;
            }
            String pin = pinOf(c);
            if (pin != null) {
                pending.put(pin, pendingWord(c.getCommandType()));
            }
        }

        List<MachineUsersResponse.Row> users = new ArrayList<>();
        Set<String> onMachine = new LinkedHashSet<>();
        for (DeviceUser u : userRepository.findByDeviceId(deviceId)) {
            onMachine.add(u.getPin());
            Employee e = employees.get(u.getPin());
            users.add(MachineUsersResponse.Row.builder()
                    .pin(u.getPin())
                    .nameOnMachine(u.getName())
                    .privilege(u.getPrivilege())
                    .admin(u.getPrivilege() != null && u.getPrivilege() > 0)
                    .hasCard(u.getCard() != null && !u.getCard().isBlank())
                    .hasPassword(Boolean.TRUE.equals(u.getHasPassword()))
                    .fingerprints(fingerprints.getOrDefault(u.getPin(), 0))
                    .faces(faces.getOrDefault(u.getPin(), 0))
                    .employeeName(e == null ? null : e.name())
                    .employeeStatus(e == null ? null : e.status())
                    .department(e == null ? null : e.department())
                    .designation(e == null ? null : e.designation())
                    .branchName(e == null ? null : e.branchName())
                    .pending(pending.get(u.getPin()))
                    .lastSeenAt(u.getLastSeenAt())
                    .build());
        }
        users.sort(Comparator.comparing(MachineUsersResponse.Row::getPin, MachineUserService::comparePins));

        List<MachineUsersResponse.Missing> missing = new ArrayList<>();
        for (Employee e : employees.values()) {
            if (e.active() && !onMachine.contains(e.empNo())) {
                missing.add(MachineUsersResponse.Missing.builder()
                        .empNo(e.empNo()).empName(e.name()).department(e.department()).designation(e.designation())
                        .branchId(e.branchId()).branchName(e.branchName()).pending(pending.get(e.empNo()))
                        .build());
            }
        }
        missing.sort(Comparator.comparing(MachineUsersResponse.Missing::getEmpNo, MachineUserService::comparePins));

        DeviceCommand lastRead = latest(deviceId, DeviceCommand.QUERY_USERS, DeviceCommand.DONE);
        DeviceCommand lastFailed = latest(deviceId, DeviceCommand.QUERY_USERS, DeviceCommand.FAILED);
        String problem = null;
        if (lastFailed != null && (lastRead == null || lastFailed.getCommandId() > lastRead.getCommandId())) {
            problem = commandProblem(lastFailed);
        }
        return MachineUsersResponse.builder()
                .lastReadAt(lastRead == null ? null : lastRead.getCompletedAt())
                .readPending(readPending)
                .lastReadProblem(problem)
                .users(users)
                .missing(missing)
                .build();
    }

    /** Asks the machine for everyone enrolled on it. */
    @Transactional
    public DeviceCommandResponse refreshUsers(Long deviceId) {
        AttendanceDevice device = usable(deviceId);
        if (commandRepository.existsByDeviceDeviceIdAndCommandTypeAndStatusIn(deviceId, DeviceCommand.QUERY_USERS, OPEN)) {
            throw new ValidationException("The machine has already been asked for its list. Wait for it to answer.");
        }
        DeviceCommand c = queue(device, DeviceCommand.QUERY_USERS, null);
        eventLog.record(device, "COMMAND_QUEUED", Map.of("command", DeviceCommand.QUERY_USERS, "by", actor()));
        return AttendanceMachineService.toResponse(c);
    }

    /** Adds employees to the machine (or puts their payroll name on it). Fingerprints are enrolled on the machine, or copied. */
    @Transactional
    public int addEmployees(Long deviceId, List<String> empNos) {
        AttendanceDevice device = usable(deviceId);
        List<String> pins = cleanPins(empNos);
        Map<String, Employee> employees = employees();
        List<String> unknown = pins.stream().filter(p -> !employees.containsKey(p)).toList();
        if (!unknown.isEmpty()) {
            throw new ValidationException("No employee with number " + shortList(unknown));
        }
        Map<String, DeviceUser> existing = new HashMap<>();
        for (DeviceUser u : userRepository.findByDeviceIdAndPinIn(deviceId, pins)) {
            existing.put(u.getPin(), u);
        }
        for (String pin : pins) {
            queueSetUser(device, pin, employees.get(pin).name(), existing.get(pin));
        }
        eventLog.record(device, "PEOPLE_ADD_QUEUED", Map.of("count", pins.size(), "by", actor()));
        return pins.size();
    }

    /** Removes people from the machine. Administrators on the machine are never removed from here. */
    @Transactional
    public int removeUsers(Long deviceId, List<String> empNos) {
        AttendanceDevice device = usable(deviceId);
        List<String> pins = cleanPins(empNos);
        Map<String, DeviceUser> onMachine = new HashMap<>();
        for (DeviceUser u : userRepository.findByDeviceIdAndPinIn(deviceId, pins)) {
            onMachine.put(u.getPin(), u);
        }
        List<String> notThere = pins.stream().filter(p -> !onMachine.containsKey(p)).toList();
        if (!notThere.isEmpty()) {
            throw new ValidationException("Not on this machine's list: " + shortList(notThere)
                    + ". Read the list from the machine first.");
        }
        List<String> admins = pins.stream()
                .filter(p -> onMachine.get(p).getPrivilege() != null && onMachine.get(p).getPrivilege() > 0)
                .toList();
        if (!admins.isEmpty()) {
            throw new ValidationException(shortList(admins) + (admins.size() == 1 ? " is an administrator" : " are administrators")
                    + " on the machine. Remove administrators on the machine itself, so nobody is locked out.");
        }
        for (String pin : pins) {
            queue(device, DeviceCommand.DELETE_USER, pin);
        }
        eventLog.record(device, "PEOPLE_REMOVE_QUEUED", Map.of("count", pins.size(), "by", actor(),
                "pins", shortList(pins)));
        return pins.size();
    }

    /** The text that writes a stored face template to a machine; used when the command is sent. */
    @Transactional(readOnly = true, noRollbackFor = IllegalArgumentException.class)
    public String faceCommandText(String payload) {
        FaceRef ref = FaceRef.parse(payload);
        DeviceFace f = faceRepository.findById(ref.faceId())
                .orElseThrow(() -> new IllegalArgumentException("That face is no longer stored"));
        return DevicePushProtocol.faceText(f.getPin(), f.getTemplateFormat(), f.getBioType(), f.getFaceNo(),
                f.getFaceIndex(), f.getTemplate(), f.getTemplateSize(), f.getValidFlag(), f.getMajorVer(), f.getMinorVer());
    }

    /** Return codes meaning the machine did not understand how it was asked, rather than that it failed. */
    private static final Set<String> NOT_UNDERSTOOD = Set.of("-1", "-1002", "-1004");

    /** A machine that did not understand one way of asking for a face is asked the next way. */
    private void askForFaceAnotherWay(AttendanceDevice device, DeviceCommand c) {
        if (!DeviceCommand.QUERY_FACES.equals(c.getCommandType()) || !NOT_UNDERSTOOD.contains(c.getResultCode())) {
            return;
        }
        String[] p = c.getPayload() == null ? new String[0] : c.getPayload().split("\\|", -1);
        if (p.length != 2) {
            return;
        }
        int way = parseIntOr(p[1], DevicePushProtocol.FACE_QUERY_WAYS);
        if (way < DevicePushProtocol.FACE_QUERY_WAYS) {
            queue(device, DeviceCommand.QUERY_FACES, p[0] + "|" + (way + 1),
                    c.getCreatedBy() == null ? "system" : c.getCreatedBy());
        }
    }

    /** Asks the machine for these people's faces, so they can be copied to other machines. */
    @Transactional
    public int readFaces(Long deviceId, List<String> empNos) {
        AttendanceDevice device = usable(deviceId);
        List<String> pins = cleanPins(empNos);
        Set<String> alreadyAsked = new java.util.HashSet<>();
        for (DeviceCommand c : commandRepository.findByDeviceDeviceIdAndStatusIn(deviceId, OPEN)) {
            if (DeviceCommand.QUERY_FACES.equals(c.getCommandType())) {
                alreadyAsked.add(pinOf(c));
            }
        }
        int queued = 0;
        for (String pin : pins) {
            if (alreadyAsked.add(pin)) {
                queue(device, DeviceCommand.QUERY_FACES, DevicePushProtocol.requirePin(pin) + "|1");
                queued++;
            }
        }
        if (queued > 0) {
            eventLog.record(device, "FACE_READ_QUEUED", Map.of("count", queued, "by", actor()));
        }
        return queued;
    }

    /**
     * Asks the machine for these people's fingerprints, so they can be copied to other machines.
     * Each finger (0 to 9) is asked for on its own, because some firmware answers a plain request
     * with one finger only. Returns how many people were asked about.
     */
    @Transactional
    public int readFingerprints(Long deviceId, List<String> empNos) {
        AttendanceDevice device = usable(deviceId);
        List<String> pins = cleanPins(empNos);
        Set<String> alreadyAsked = new java.util.HashSet<>();
        for (DeviceCommand c : commandRepository.findByDeviceDeviceIdAndStatusIn(deviceId, OPEN)) {
            if (DeviceCommand.QUERY_FINGERPRINTS.equals(c.getCommandType())) {
                alreadyAsked.add(pinOf(c));
            }
        }
        int queued = 0;
        for (String pin : pins) {
            if (alreadyAsked.add(pin)) {
                for (int finger = 0; finger < DevicePushProtocol.FINGERS; finger++) {
                    queue(device, DeviceCommand.QUERY_FINGERPRINTS, DevicePushProtocol.fingerprintQueryPayload(pin, finger));
                }
                queued++;
            }
        }
        if (queued > 0) {
            eventLog.record(device, "FINGERPRINT_READ_QUEUED", Map.of("count", queued, "by", actor()));
        }
        return queued;
    }

    /**
     * Copies people's stored fingerprints from one machine to others: each person is added to the
     * target machine first (with their payroll name), then each of their fingers is written.
     */
    @Transactional
    public FingerprintCopyResponse copyFingerprints(FingerprintCopyRequest req) {
        AttendanceDevice source = find(req.getFromDeviceId());
        requireEssl(source);
        List<String> pins = cleanPins(req.getEmpNos());
        List<AttendanceDevice> targets = new ArrayList<>();
        for (Long id : new LinkedHashSet<>(req.getToDeviceIds())) {
            if (id.equals(source.getDeviceId())) {
                throw new ValidationException("A machine cannot be copied to itself");
            }
            targets.add(usable(id));
        }
        List<String> otherSystem = targets.stream().filter(t -> !sameFingerprintSystem(source, t))
                .map(t -> t.getDeviceName() + " (" + t.getFingerprintAlgorithm() + ")").toList();
        if (!otherSystem.isEmpty()) {
            throw new ValidationException("Fingerprints from " + source.getDeviceName() + " (fingerprint system "
                    + source.getFingerprintAlgorithm() + ") do not work on " + shortList(otherSystem)
                    + ". Leave those machines out, or enrol the fingers on them.");
        }

        Map<String, List<DeviceFingerprint>> byPin = new LinkedHashMap<>();
        for (DeviceFingerprint f : fingerprintRepository
                .findByDeviceIdAndPinInOrderByPinAscFingerIndexAsc(source.getDeviceId(), pins)) {
            byPin.computeIfAbsent(f.getPin(), k -> new ArrayList<>()).add(f);
        }
        List<String> without = pins.stream().filter(p -> !byPin.containsKey(p)).toList();
        if (byPin.isEmpty()) {
            throw new ValidationException("No fingerprints have been read from " + source.getDeviceName()
                    + " for these people yet. Read their fingerprints from the machine first.");
        }

        Map<String, Employee> employees = employees();
        Map<String, DeviceUser> sourceUsers = new HashMap<>();
        for (DeviceUser u : userRepository.findByDeviceIdAndPinIn(source.getDeviceId(), byPin.keySet())) {
            sourceUsers.put(u.getPin(), u);
        }
        int users = 0;
        int prints = 0;
        for (AttendanceDevice target : targets) {
            Map<String, DeviceUser> targetUsers = new HashMap<>();
            for (DeviceUser u : userRepository.findByDeviceIdAndPinIn(target.getDeviceId(), byPin.keySet())) {
                targetUsers.put(u.getPin(), u);
            }
            for (Map.Entry<String, List<DeviceFingerprint>> e : byPin.entrySet()) {
                String pin = e.getKey();
                Employee emp = employees.get(pin);
                DeviceUser src = sourceUsers.get(pin);
                String name = emp != null ? emp.name() : (src != null && src.getName() != null ? src.getName() : pin);
                DeviceUser onTarget = targetUsers.get(pin);
                if (onTarget == null && src != null) {
                    // A new person on the target gets the card they have on the source machine.
                    onTarget = DeviceUser.builder().pin(pin).card(src.getCard()).privilege(0).build();
                }
                queueSetUser(target, pin, name, onTarget);
                users++;
                for (DeviceFingerprint f : e.getValue()) {
                    queue(target, DeviceCommand.PUT_FINGERPRINT,
                            "fp:" + f.getFingerprintId() + ":" + pin + ":" + f.getFingerIndex());
                    prints++;
                }
            }
            Map<String, Object> data = new LinkedHashMap<>();
            data.put("from", source.getDeviceName());
            data.put("people", byPin.size());
            data.put("by", actor());
            eventLog.record(target, "FINGERPRINT_COPY_QUEUED", data);
        }
        return FingerprintCopyResponse.builder()
                .machines(targets.size()).people(byPin.size())
                .usersQueued(users).fingerprintsQueued(prints)
                .withoutFingerprints(without)
                .build();
    }

    // ── copying whole people between machines ────────────────────────────────────────────────

    /**
     * Copies people, with every detail the machine keeps (name, card, password, admin level) and every
     * fingerprint, from one machine to others. The source machine is asked for the fingerprints first;
     * each copy then waits until the machine has answered and is sent to the target on its next call.
     */
    @Transactional
    public PeopleCopyResponse copyPeople(PeopleCopyRequest req) {
        AttendanceDevice source = find(req.getFromDeviceId());
        requireEssl(source);
        List<String> pins = cleanPins(req.getEmpNos());
        List<AttendanceDevice> targets = new ArrayList<>();
        for (Long id : new LinkedHashSet<>(req.getToDeviceIds())) {
            if (id.equals(source.getDeviceId())) {
                throw new ValidationException("A machine cannot be copied to itself");
            }
            targets.add(usable(id));
        }
        Map<String, DeviceUser> onSource = new HashMap<>();
        for (DeviceUser u : userRepository.findByDeviceIdAndPinIn(source.getDeviceId(), pins)) {
            onSource.put(u.getPin(), u);
        }
        List<String> notThere = pins.stream().filter(p -> !onSource.containsKey(p)).toList();
        if (!notThere.isEmpty()) {
            throw new ValidationException("Not on " + source.getDeviceName() + "'s list: " + shortList(notThere)
                    + ". Read the list from that machine first.");
        }
        boolean copyAdmin = !Boolean.FALSE.equals(req.getCopyAdmin());
        boolean readFresh = !Boolean.FALSE.equals(req.getReadFingerprints());

        int reads = readFresh ? readFingerprints(source.getDeviceId(), pins) : 0;
        if (readFresh) {
            readFaces(source.getDeviceId(), pins);
        }
        boolean listRead = false;
        boolean passwordUnknown = onSource.values().stream()
                .anyMatch(u -> Boolean.TRUE.equals(u.getHasPassword()) && u.getPassword() == null);
        if (passwordUnknown && !commandRepository.existsByDeviceDeviceIdAndCommandTypeAndStatusIn(
                source.getDeviceId(), DeviceCommand.QUERY_USERS, OPEN)) {
            queue(usable(source.getDeviceId()), DeviceCommand.QUERY_USERS, null);
            listRead = true;
        }

        int copies = 0;
        int already = 0;
        for (AttendanceDevice target : targets) {
            for (String pin : pins) {
                if (copyRepository.existsBySourceDeviceIdAndTargetDeviceIdAndPinAndStatus(
                        source.getDeviceId(), target.getDeviceId(), pin, DevicePersonCopy.WAITING)) {
                    already++;
                    continue;
                }
                copyRepository.save(DevicePersonCopy.builder()
                        .sourceDeviceId(source.getDeviceId()).targetDeviceId(target.getDeviceId()).pin(pin)
                        .copyAdmin(copyAdmin).createdBy(actor()).build());
                copies++;
            }
        }
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("people", pins.size());
        data.put("to", targets.stream().map(AttendanceDevice::getDeviceName).toList());
        data.put("copyAdmin", copyAdmin);
        data.put("by", actor());
        eventLog.record(source, "PERSON_COPY_REQUESTED", data);
        return PeopleCopyResponse.builder()
                .people(pins.size()).machines(targets.size()).copies(copies).alreadyWaiting(already)
                .fingerprintReads(reads).listRead(listRead)
                .build();
    }

    /**
     * Called when a machine asks for its commands: any copy to it whose source machine has finished
     * answering is turned into commands now (the person first, then each finger), so they go out in
     * this same reply.
     */
    @Transactional
    public void releaseCopies(AttendanceDevice target) {
        List<DevicePersonCopy> waiting = copyRepository.findByTargetDeviceIdAndStatusOrderByCopyIdAsc(
                target.getDeviceId(), DevicePersonCopy.WAITING);
        if (waiting.isEmpty()) {
            return;
        }
        ZonedDateTime now = ZonedDateTime.now();
        Map<Long, List<DeviceCommand>> openBySource = new HashMap<>();
        for (DevicePersonCopy job : waiting) {
            List<DeviceCommand> open = openBySource.computeIfAbsent(job.getSourceDeviceId(),
                    id -> commandRepository.findByDeviceDeviceIdAndStatusIn(id, OPEN));
            if (sourceBusy(job, open)) {
                if (job.getCreatedAt().isBefore(now.minusHours(GIVE_UP_HOURS))) {
                    job.setStatus(DevicePersonCopy.FAILED);
                    job.setProblem("The machine copied from did not send this person's details within "
                            + GIVE_UP_HOURS + " hours");
                    copyRepository.save(job);
                }
                continue;
            }
            if (answeredSince(job.getSourceDeviceId(), job.getPin(), now.minusSeconds(SETTLE_SECONDS))) {
                continue;
            }
            release(job, target, now);
        }
    }

    private boolean sourceBusy(DevicePersonCopy job, List<DeviceCommand> open) {
        for (DeviceCommand c : open) {
            if (DeviceCommand.QUERY_USERS.equals(c.getCommandType())) {
                return true;
            }
            if ((DeviceCommand.QUERY_FINGERPRINTS.equals(c.getCommandType())
                    || DeviceCommand.QUERY_FACES.equals(c.getCommandType())) && job.getPin().equals(pinOf(c))) {
                return true;
            }
        }
        return false;
    }

    /** Whether the source machine answered a read about this person (or its list) after the given time. */
    private boolean answeredSince(Long sourceId, String pin, ZonedDateTime since) {
        ZonedDateTime fingers = commandRepository
                .findFirstByDeviceDeviceIdAndCommandTypeAndPayloadStartingWithAndCompletedAtNotNullOrderByCompletedAtDesc(
                        sourceId, DeviceCommand.QUERY_FINGERPRINTS, pin + "|")
                .map(DeviceCommand::getCompletedAt).orElse(null);
        ZonedDateTime faces = commandRepository
                .findFirstByDeviceDeviceIdAndCommandTypeAndPayloadStartingWithAndCompletedAtNotNullOrderByCompletedAtDesc(
                        sourceId, DeviceCommand.QUERY_FACES, pin + "|")
                .map(DeviceCommand::getCompletedAt).orElse(null);
        ZonedDateTime list = commandRepository
                .findFirstByDeviceDeviceIdAndCommandTypeAndCompletedAtNotNullOrderByCompletedAtDesc(
                        sourceId, DeviceCommand.QUERY_USERS)
                .map(DeviceCommand::getCompletedAt).orElse(null);
        return (fingers != null && fingers.isAfter(since)) || (faces != null && faces.isAfter(since))
                || (list != null && list.isAfter(since));
    }

    private void release(DevicePersonCopy job, AttendanceDevice target, ZonedDateTime now) {
        if (userRepository.findByDeviceIdAndPin(job.getSourceDeviceId(), job.getPin()).isEmpty()) {
            job.setStatus(DevicePersonCopy.FAILED);
            job.setProblem(job.getPin() + " is no longer on the machine copied from");
            copyRepository.save(job);
            return;
        }
        String by = job.getCreatedBy() == null ? "system" : job.getCreatedBy();
        queue(target, DeviceCommand.COPY_USER, CopyRef.payload(job.getCopyId(), job.getPin()), by);
        List<DeviceFingerprint> prints = fingerprintRepository.findByDeviceIdAndPinInOrderByPinAscFingerIndexAsc(
                job.getSourceDeviceId(), List.of(job.getPin()));
        AttendanceDevice source = deviceRepository.findById(job.getSourceDeviceId()).orElse(null);
        String sourceName = source == null ? "the machine copied from" : source.getDeviceName();
        String fingerprintsNote = null;
        if (!prints.isEmpty() && !sameFingerprintSystem(source, target)) {
            fingerprintsNote = "Not copied: " + sourceName + " uses fingerprint system " + source.getFingerprintAlgorithm()
                    + " and " + target.getDeviceName() + " uses " + target.getFingerprintAlgorithm();
            prints = List.of();
        }
        for (DeviceFingerprint f : prints) {
            queue(target, DeviceCommand.PUT_FINGERPRINT,
                    "fp:" + f.getFingerprintId() + ":" + f.getPin() + ":" + f.getFingerIndex(), by);
        }
        int faces = 0;
        String facesNote = null;
        List<DeviceFace> templates = faceRepository.findByDeviceIdAndPinOrderByTemplateFormatAscBioTypeAscFaceNoAscFaceIndexAsc(
                job.getSourceDeviceId(), job.getPin());
        if (templates.isEmpty()) {
            facesNote = "No face was received from " + sourceName + " for this person";
        } else if (!sameFaceSystem(source, target)) {
            facesNote = "Not copied: " + sourceName + " uses face system " + source.getFaceAlgorithm() + " and "
                    + target.getDeviceName() + " uses " + target.getFaceAlgorithm();
        } else {
            Set<String> faceKeys = new LinkedHashSet<>();
            for (DeviceFace f : templates) {
                queue(target, DeviceCommand.PUT_FACE, FaceRef.payload(f.getFaceId(), f.getPin()), by);
                faceKeys.add(f.getTemplateFormat() + ":" + f.getBioType() + ":" + f.getFaceNo());
            }
            faces = faceKeys.size();
        }
        job.setStatus(DevicePersonCopy.RELEASED);
        job.setFingerprintsSent(prints.size());
        job.setFingerprintsNote(fingerprintsNote);
        job.setFacesSent(faces);
        job.setFacesNote(facesNote);
        job.setReleasedAt(now);
        copyRepository.save(job);
        eventLog.record(target, "PERSON_COPY_SENT", Map.of("pin", job.getPin(), "fingerprints", prints.size(),
                "faces", faces, "from", job.getSourceDeviceId(), "by", by));
    }

    /** Faces work only between machines with the same face system; unknown on either side is allowed. */
    static boolean sameFaceSystem(AttendanceDevice source, AttendanceDevice target) {
        if (source == null || target == null) {
            return true;
        }
        return sameSystem(source.getFaceAlgorithm(), target.getFaceAlgorithm());
    }

    /** As {@link #sameFaceSystem}, for fingerprints. */
    static boolean sameFingerprintSystem(AttendanceDevice source, AttendanceDevice target) {
        if (source == null || target == null) {
            return true;
        }
        return sameSystem(source.getFingerprintAlgorithm(), target.getFingerprintAlgorithm());
    }

    /** Machines write the same version as 10 or 10.0. */
    private static boolean sameSystem(String a, String b) {
        return a == null || b == null || a.replaceAll("(\\.0+)+$", "").equals(b.replaceAll("(\\.0+)+$", ""));
    }

    /** The text that puts a copied person on the target machine; used when the command is sent. */
    @Transactional(readOnly = true, noRollbackFor = IllegalArgumentException.class)
    public String copyUserCommandText(String payload) {
        CopyRef ref = CopyRef.parse(payload);
        DevicePersonCopy job = copyRepository.findById(ref.copyId())
                .orElseThrow(() -> new IllegalArgumentException("That copy is no longer stored"));
        CopyDetails d = copyDetails(job);
        return DevicePushProtocol.copyUserText(d.pin(), d.name(), d.privilege(), d.card(), d.password());
    }

    /** What the target machine is given: the person as the source machine has them. */
    private CopyDetails copyDetails(DevicePersonCopy job) {
        DeviceUser src = userRepository.findByDeviceIdAndPin(job.getSourceDeviceId(), job.getPin())
                .orElseThrow(() -> new IllegalArgumentException(job.getPin() + " is no longer on the machine copied from"));
        String name = src.getName();
        if (name == null || name.isBlank()) {
            Employee e = employees().get(job.getPin());
            name = e != null ? e.name() : job.getPin();
        }
        int privilege;
        if (Boolean.TRUE.equals(job.getCopyAdmin())) {
            privilege = src.getPrivilege() == null ? 0 : src.getPrivilege();
        } else {
            privilege = userRepository.findByDeviceIdAndPin(job.getTargetDeviceId(), job.getPin())
                    .map(DeviceUser::getPrivilege).orElse(0);
        }
        String card = src.getCard() == null || src.getCard().isBlank() ? null : src.getCard();
        return new CopyDetails(job.getPin(), name, Math.max(0, Math.min(14, privilege)), card, src.getPassword());
    }

    /** The latest copies to or from a machine, with how far each has got. */
    @Transactional(readOnly = true)
    public List<PersonCopyRow> copies(Long deviceId) {
        find(deviceId);
        List<DevicePersonCopy> jobs = copyRepository.findLatestFor(deviceId, PageRequest.of(0, 100));
        if (jobs.isEmpty()) {
            return List.of();
        }
        Map<Long, String> names = new HashMap<>();
        Set<Long> ids = new LinkedHashSet<>();
        jobs.forEach(j -> {
            ids.add(j.getSourceDeviceId());
            ids.add(j.getTargetDeviceId());
        });
        deviceRepository.findAllById(ids).forEach(d -> names.put(d.getDeviceId(), d.getDeviceName()));
        Map<String, Employee> employees = employees();
        Map<Long, List<DeviceCommand>> openBySource = new HashMap<>();
        List<PersonCopyRow> out = new ArrayList<>();
        for (DevicePersonCopy j : jobs) {
            String state;
            String problem = j.getProblem();
            switch (j.getStatus()) {
                case DevicePersonCopy.WAITING -> {
                    List<DeviceCommand> open = openBySource.computeIfAbsent(j.getSourceDeviceId(),
                            id -> commandRepository.findByDeviceDeviceIdAndStatusIn(id, OPEN));
                    state = sourceBusy(j, open) ? "READING" : "WAITING";
                }
                case DevicePersonCopy.RELEASED -> {
                    DeviceCommand c = commandRepository.findFirstByCommandTypeAndPayload(
                            DeviceCommand.COPY_USER, CopyRef.payload(j.getCopyId(), j.getPin())).orElse(null);
                    if (c == null || DeviceCommand.QUEUED.equals(c.getStatus()) || DeviceCommand.SENT.equals(c.getStatus())) {
                        state = "SENDING";
                    } else if (DeviceCommand.DONE.equals(c.getStatus())) {
                        state = "DONE";
                    } else {
                        state = "FAILED";
                        problem = commandProblem(c);
                    }
                }
                default -> state = "FAILED";
            }
            Employee e = employees.get(j.getPin());
            String personName = e != null ? e.name()
                    : userRepository.findByDeviceIdAndPin(j.getSourceDeviceId(), j.getPin()).map(DeviceUser::getName).orElse(null);
            out.add(PersonCopyRow.builder()
                    .copyId(j.getCopyId()).pin(j.getPin()).personName(personName)
                    .fromDeviceId(j.getSourceDeviceId()).fromName(names.get(j.getSourceDeviceId()))
                    .toDeviceId(j.getTargetDeviceId()).toName(names.get(j.getTargetDeviceId()))
                    .copyAdmin(Boolean.TRUE.equals(j.getCopyAdmin()))
                    .state(state).fingerprintsSent(j.getFingerprintsSent())
                    .fingerprintsNote(j.getFingerprintsNote()).facesSent(j.getFacesSent()).facesNote(j.getFacesNote()).problem(problem)
                    .createdBy(j.getCreatedBy()).createdAt(j.getCreatedAt()).releasedAt(j.getReleasedAt())
                    .build());
        }
        return out;
    }

    record CopyDetails(String pin, String name, int privilege, String card, String password) {
    }

    /** A face command's payload: face:&lt;faceId&gt;:&lt;pin&gt;. */
    record FaceRef(long faceId, String pin) {
        static String payload(long faceId, String pin) {
            return "face:" + faceId + ":" + pin;
        }

        static FaceRef parse(String payload) {
            String[] p = payload == null ? new String[0] : payload.split(":");
            if (p.length != 3 || !"face".equals(p[0])) {
                throw new IllegalArgumentException("Bad face reference");
            }
            try {
                return new FaceRef(Long.parseLong(p[1]), p[2]);
            } catch (NumberFormatException e) {
                throw new IllegalArgumentException("Bad face reference", e);
            }
        }
    }

    /** A copied person's command payload: copy:&lt;copyId&gt;:&lt;pin&gt;. */
    record CopyRef(long copyId, String pin) {
        static String payload(long copyId, String pin) {
            return "copy:" + copyId + ":" + pin;
        }

        static CopyRef parse(String payload) {
            String[] p = payload == null ? new String[0] : payload.split(":");
            if (p.length != 3 || !"copy".equals(p[0])) {
                throw new IllegalArgumentException("Bad copy reference");
            }
            try {
                return new CopyRef(Long.parseLong(p[1]), p[2]);
            } catch (NumberFormatException e) {
                throw new IllegalArgumentException("Bad copy reference", e);
            }
        }
    }

    // ── helpers ──────────────────────────────────────────────────────────────────────────────

    private void queueSetUser(AttendanceDevice device, String pin, String name, DeviceUser existing) {
        int privilege = existing != null && existing.getPrivilege() != null ? existing.getPrivilege() : 0;
        String card = existing != null ? existing.getCard() : null;
        queue(device, DeviceCommand.SET_USER, DevicePushProtocol.setUserPayload(pin, name, privilege, card));
    }

    private DeviceCommand queue(AttendanceDevice device, String type, String payload) {
        return queue(device, type, payload, actor());
    }

    private DeviceCommand queue(AttendanceDevice device, String type, String payload, String by) {
        return commandRepository.save(DeviceCommand.builder()
                .device(device).commandType(type).payload(payload).createdBy(by).build());
    }

    private DeviceCommand latest(Long deviceId, String type, String status) {
        return commandRepository.findFirstByDeviceDeviceIdAndCommandTypeAndStatusOrderByCommandIdDesc(
                deviceId, type, status).orElse(null);
    }

    private AttendanceDevice find(Long id) {
        return deviceRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Device not found with ID: " + id));
    }

    private static void requireEssl(AttendanceDevice d) {
        if (!AttendanceDevice.Kind.ESSL.equals(d.getDeviceKind())) {
            throw new ValidationException("This is a kiosk, not a biometric machine");
        }
    }

    /** A machine that can take commands: a biometric machine that is approved or suspended. */
    private AttendanceDevice usable(Long id) {
        AttendanceDevice d = find(id);
        requireEssl(d);
        if (!d.acceptsPunches()) {
            throw new ValidationException(d.getDeviceName() + " is not approved, so it cannot be sent anything");
        }
        return d;
    }

    private static List<String> cleanPins(List<String> raw) {
        if (raw == null || raw.isEmpty()) {
            throw new ValidationException("Choose at least one person");
        }
        LinkedHashSet<String> out = new LinkedHashSet<>();
        for (String r : raw) {
            if (r == null || r.isBlank()) {
                continue;
            }
            if (!DevicePushProtocol.isValidPin(r)) {
                throw new ValidationException("Not a valid employee number: " + r);
            }
            out.add(r.strip());
        }
        if (out.isEmpty()) {
            throw new ValidationException("Choose at least one person");
        }
        if (out.size() > MAX_PEOPLE) {
            throw new ValidationException("At most " + MAX_PEOPLE + " people at a time");
        }
        return new ArrayList<>(out);
    }

    static String shortList(List<String> items) {
        if (items.size() <= 10) {
            return String.join(", ", items);
        }
        return String.join(", ", items.subList(0, 10)) + " and " + (items.size() - 10) + " more";
    }

    /** Employee numbers are usually numbers: 240 before 11506. Anything else sorts after, as text. */
    static int comparePins(String a, String b) {
        boolean na = a.matches("\\d{1,18}");
        boolean nb = b.matches("\\d{1,18}");
        if (na && nb) {
            return Long.compare(Long.parseLong(a), Long.parseLong(b));
        }
        if (na != nb) {
            return na ? -1 : 1;
        }
        return a.compareToIgnoreCase(b);
    }

    private static int parseIntOr(String s, int fallback) {
        try {
            return Integer.parseInt(s.strip());
        } catch (Exception e) {
            return fallback;
        }
    }

    /** Which person a queued command is about, or null when it is about the whole machine. */
    static String pinOf(DeviceCommand c) {
        String p = c.getPayload();
        if (p == null) {
            return null;
        }
        return switch (c.getCommandType()) {
            case DeviceCommand.DELETE_USER -> p;
            case DeviceCommand.QUERY_FINGERPRINTS, DeviceCommand.QUERY_FACES, DeviceCommand.SET_USER -> p.split("\\|", -1)[0];
            case DeviceCommand.PUT_FACE -> {
                try {
                    yield FaceRef.parse(p).pin();
                } catch (IllegalArgumentException e) {
                    yield null;
                }
            }
            case DeviceCommand.COPY_USER -> {
                try {
                    yield CopyRef.parse(p).pin();
                } catch (IllegalArgumentException e) {
                    yield null;
                }
            }
            case DeviceCommand.PUT_FINGERPRINT -> {
                try {
                    yield FingerprintRef.parse(p).pin();
                } catch (IllegalArgumentException e) {
                    yield null;
                }
            }
            default -> null;
        };
    }

    private static String pendingWord(String type) {
        return switch (type) {
            case DeviceCommand.SET_USER, DeviceCommand.COPY_USER -> "ADDING";
            case DeviceCommand.DELETE_USER -> "REMOVING";
            case DeviceCommand.QUERY_FINGERPRINTS -> "READING_FINGERPRINTS";
            case DeviceCommand.PUT_FINGERPRINT -> "WRITING_FINGERPRINTS";
            case DeviceCommand.QUERY_FACES -> "READING_FACES";
            case DeviceCommand.PUT_FACE -> "WRITING_FACES";
            default -> null;
        };
    }

    /** A failed command explained in words. */
    static String commandProblem(DeviceCommand c) {
        String code = c.getResultCode();
        if (code == null) {
            return c.getResultText() != null ? c.getResultText() : "The machine did not answer";
        }
        return switch (code) {
            case "-1" -> "The machine does not support this (code -1)";
            case "-2" -> "The machine could not save it (code -2)";
            case "-3" -> "The machine's memory is full, or the record is invalid (code -3)";
            case "-1002" -> "The machine did not understand the command (code -1002)";
            case "-1004" -> "This machine model does not have that feature (code -1004)";
            default -> "The machine answered with code " + code;
        };
    }

    record FingerprintRef(long fingerprintId, String pin, int finger) {
        static FingerprintRef parse(String payload) {
            String[] p = payload == null ? new String[0] : payload.split(":");
            if (p.length != 4 || !"fp".equals(p[0])) {
                throw new IllegalArgumentException("Bad fingerprint reference");
            }
            try {
                return new FingerprintRef(Long.parseLong(p[1]), p[2], Integer.parseInt(p[3]));
            } catch (NumberFormatException e) {
                throw new IllegalArgumentException("Bad fingerprint reference", e);
            }
        }
    }

    record Employee(String empNo, String name, String status, String department, String designation,
                    Integer branchId, String branchName) {
        boolean active() {
            return status == null || "ACTIVE".equalsIgnoreCase(status);
        }
    }

    /** Every employee with what the control page shows about them, by employee number. */
    Map<String, Employee> employees() {
        List<Employee> rows = jdbcTemplate.query(
                "SELECT DISTINCT ON (e.emp_no) e.emp_no, e.emp_name, e.status, dept.lookup_value AS department, "
                        + "desig.lookup_value AS designation, jd.branch_id, b.branch_name "
                        + "FROM emp_master e "
                        + "LEFT JOIN emp_job_detail jd ON jd.emp_no = e.emp_no "
                        + "LEFT JOIN master_common_lookup dept ON jd.department_fk = dept.lookup_id "
                        + "LEFT JOIN master_common_lookup desig ON jd.designation_fk = desig.lookup_id "
                        + "LEFT JOIN master_branch b ON jd.branch_id = b.branch_id "
                        + "WHERE e.status IS NULL OR e.status <> 'DRAFT' "
                        + "ORDER BY e.emp_no",
                (rs, i) -> new Employee(rs.getString("emp_no"), rs.getString("emp_name"), rs.getString("status"),
                        rs.getString("department"), rs.getString("designation"),
                        rs.getObject("branch_id", Integer.class), rs.getString("branch_name")));
        Map<String, Employee> out = new LinkedHashMap<>();
        for (Employee e : rows) {
            out.put(e.empNo(), e);
        }
        return out;
    }

    private static String actor() {
        return SecurityUtils.currentActorId().orElse("system");
    }
}
