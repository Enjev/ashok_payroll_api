package com.jeevantech.payroll.service.attendance.push;

import com.jeevantech.payroll.dto.request.tams.PunchRequest;
import com.jeevantech.payroll.entity.tams.AttendanceDevice;
import com.jeevantech.payroll.entity.tams.DevicePunchInbox;
import com.jeevantech.payroll.entity.tams.EmpAttendUnregisteredPunch;
import com.jeevantech.payroll.exception.ValidationException;
import com.jeevantech.payroll.repository.employee.EmpMasterRepository;
import com.jeevantech.payroll.repository.tams.DevicePunchInboxRepository;
import com.jeevantech.payroll.repository.tams.EmpAttendRawPunchRepository;
import com.jeevantech.payroll.repository.tams.EmpAttendUnregisteredPunchRepository;
import com.jeevantech.payroll.service.attendance.AttendanceService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.ZonedDateTime;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Turns stored inbox punches into attendance.
 *
 * <p>Each punch is handled in a transaction of its own, so one that cannot be recorded (a locked
 * month, an inactive employee) is set aside for a person to look at without holding up the rest,
 * and a crash half-way leaves the punch pending rather than half-recorded. The punch and its
 * "processed" mark are written together or not at all.
 *
 * <p>Outcomes: PROCESSED, DUPLICATE (already recorded, e.g. by the old sync agent), UNMATCHED (no such
 * employee; held in the existing unregistered-punch list), REVIEW (a rule refused it: locked period,
 * inactive employee, impossible time) and ERROR (failed five times for another reason).
 */
@Slf4j
@Service
public class DevicePunchProcessor {

    static final int MAX_ATTEMPTS = 5;

    private final DevicePunchInboxRepository inboxRepository;
    private final EmpMasterRepository empMasterRepository;
    private final EmpAttendRawPunchRepository rawPunchRepository;
    private final EmpAttendUnregisteredPunchRepository unregisteredRepository;
    private final AttendanceService attendanceService;
    private final TransactionTemplate tx;

    private final AtomicBoolean running = new AtomicBoolean(false);

    @Value("${biometric.push.processing-enabled:true}")
    private boolean enabled = true;

    @Value("${biometric.push.processing-batch:200}")
    private int batchSize = 200;

    public DevicePunchProcessor(DevicePunchInboxRepository inboxRepository,
                                EmpMasterRepository empMasterRepository,
                                EmpAttendRawPunchRepository rawPunchRepository,
                                EmpAttendUnregisteredPunchRepository unregisteredRepository,
                                AttendanceService attendanceService,
                                PlatformTransactionManager transactionManager) {
        this.inboxRepository = inboxRepository;
        this.empMasterRepository = empMasterRepository;
        this.rawPunchRepository = rawPunchRepository;
        this.unregisteredRepository = unregisteredRepository;
        this.attendanceService = attendanceService;
        this.tx = new TransactionTemplate(transactionManager);
        this.tx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    /** One pass over the next batch. Returns how many rows were looked at. */
    public int processPending() {
        if (!enabled || !running.compareAndSet(false, true)) {
            return 0;
        }
        try {
            List<Long> ids = inboxRepository.nextProcessable(batchSize);
            for (Long id : ids) {
                processOne(id);
            }
            return ids.size();
        } finally {
            running.set(false);
        }
    }

    void processOne(Long inboxId) {
        try {
            tx.executeWithoutResult(status -> handle(inboxId));
        } catch (Exception e) {
            log.warn("Push: punch {} could not be recorded: {}", inboxId, e.getMessage());
            tx.executeWithoutResult(status -> markFailure(inboxId, e));
        }
    }

    /** Runs inside the per-row transaction. Throwing rolls everything for this row back. */
    private void handle(Long inboxId) {
        DevicePunchInbox row = inboxRepository.claim(inboxId).orElse(null);
        if (row == null) {
            return; // another worker has it, or it is no longer pending
        }
        AttendanceDevice device = row.getDevice();
        String serial = device.getEsslSerial();
        row.setAttempts(row.getAttempts() + 1);

        if (!empMasterRepository.existsById(row.getPin())) {
            stageUnregistered(row, device);
            finish(row, DevicePunchInbox.UNMATCHED,
                    "No employee with number " + row.getPin() + "; held in the unregistered punch list");
            return;
        }
        if (rawPunchRepository.existsByEmployee_EmpNoAndPunchTimeAndDeviceIdIn(
                row.getPin(), row.getPunchTime(), knownDeviceIds(device))) {
            finish(row, DevicePunchInbox.DUPLICATE, "Already recorded");
            return;
        }

        attendanceService.recordPunch(PunchRequest.builder()
                .empNo(row.getPin())
                .branchId(device.getBranch() != null ? device.getBranch().getBranchId() : null)
                .punchTime(row.getPunchTime())
                .punchDirection(DevicePushProtocol.directionOf(row.getStatusCode()))
                .deviceId("eSSL-" + serial)
                .punchLocation("eSSL-" + serial)
                .punchSource("ESSL")
                .build());
        finish(row, DevicePunchInbox.PROCESSED, null);
    }

    private void finish(DevicePunchInbox row, String status, String message) {
        row.setProcessingStatus(status);
        row.setMessage(message);
        row.setProcessedAt(ZonedDateTime.now());
        inboxRepository.save(row);
    }

    private void stageUnregistered(DevicePunchInbox row, AttendanceDevice device) {
        boolean already = !unregisteredRepository.findByEmployeeCodeInAndPunchTimeBetween(
                List.of(row.getPin()), row.getPunchTime(), row.getPunchTime()).isEmpty();
        if (already) {
            return;
        }
        unregisteredRepository.save(EmpAttendUnregisteredPunch.builder()
                .employeeCode(row.getPin())
                .deviceSerial(device.getEsslSerial())
                .deviceId("eSSL-" + device.getEsslSerial())
                .punchTime(row.getPunchTime())
                .punchDirection(DevicePushProtocol.directionOf(row.getStatusCode()))
                .punchType(row.getStatusCode())
                .punchSource("ESSL_UNREGISTERED")
                .status("PENDING")
                .build());
    }

    /** Every id the same machine's punches may already be stored under by the old sync agent. */
    static Set<String> knownDeviceIds(AttendanceDevice device) {
        Set<String> ids = new LinkedHashSet<>();
        ids.add("eSSL-" + device.getEsslSerial());
        ids.add(device.getEsslSerial());
        if (device.getDeviceNo() != null) {
            ids.add("eSSL-" + device.getDeviceNo());
            ids.add(String.valueOf(device.getDeviceNo()));
        }
        return ids;
    }

    /** Runs in a fresh transaction after the row's own one rolled back. */
    private void markFailure(Long inboxId, Exception e) {
        DevicePunchInbox row = inboxRepository.findById(inboxId).orElse(null);
        if (row == null || !DevicePunchInbox.PENDING.equals(row.getProcessingStatus())) {
            return;
        }
        // A rule that refuses a write can surface wrapped when it fires during a flush.
        Throwable rule = ruleViolation(e);
        Throwable shown = rule != null ? rule : e;
        String message = shown.getMessage() == null ? shown.getClass().getSimpleName() : shown.getMessage();
        if (message.length() > 500) {
            message = message.substring(0, 500);
        }
        row.setMessage(message);
        if (rule != null) {
            // A rule said no (locked month, inactive employee). Retrying changes nothing; a person decides.
            row.setProcessingStatus(DevicePunchInbox.REVIEW);
            row.setProcessedAt(ZonedDateTime.now());
        } else {
            row.setAttempts(row.getAttempts() + 1);
            if (row.getAttempts() >= MAX_ATTEMPTS) {
                row.setProcessingStatus(DevicePunchInbox.ERROR);
                row.setProcessedAt(ZonedDateTime.now());
            }
        }
        inboxRepository.save(row);
    }

    /** The business-rule refusal inside an exception chain, or null when there is none. */
    static Throwable ruleViolation(Throwable e) {
        for (Throwable t = e; t != null; t = t.getCause() == t ? null : t.getCause()) {
            if (t instanceof ValidationException) {
                return t;
            }
        }
        return null;
    }
}
