package com.jeevantech.payroll.service.attendance;

import com.jeevantech.payroll.dto.request.tams.EsslSyncRequest;
import com.jeevantech.payroll.dto.request.tams.PunchRequest;
import com.jeevantech.payroll.dto.response.tams.EsslSyncResult;
import com.jeevantech.payroll.dto.response.tams.EsslSyncStatusResponse;
import com.jeevantech.payroll.entity.employee.EmpMaster;
import com.jeevantech.payroll.entity.tams.AttendanceDevice;
import com.jeevantech.payroll.entity.tams.EsslSyncRunLog;
import com.jeevantech.payroll.exception.ValidationException;
import com.jeevantech.payroll.entity.master.MasterBranch;
import com.jeevantech.payroll.repository.master.MasterBranchRepository;
import com.jeevantech.payroll.repository.employee.EmpMasterRepository;
import com.jeevantech.payroll.repository.tams.AttendanceDeviceRepository;
import com.jeevantech.payroll.repository.tams.EmpAttendRawPunchRepository;
import com.jeevantech.payroll.repository.tams.EmpAttendUnregisteredPunchRepository;
import com.jeevantech.payroll.repository.tams.EsslSyncRunLogRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import com.jeevantech.payroll.entity.tams.EmpAttendRawPunch;
import com.jeevantech.payroll.entity.tams.EmpAttendUnregisteredPunch;

/**
 * Processes batches of raw punch events arriving from the eSSL Sync Agent.
 *
 * Implements the step-by-step logic from attendance-sync-procedure.md §2:
 *
 * 1. For each punch, resolve device serial → branch (unknown devices accepted without branch).
 * 2. Resolve employee code → EmpMaster.
 * 3. Duplicate check: composite key (empNo + deviceSerial + punchTime) — as specified in §2.4.
 * 4. Skip already-seen punches silently (§2.5).
 * 5. Record new punches via AttendanceService, tagged as source=ESSL (§2.7).
 * 6. Persist an EsslSyncRunLog row for every batch (success or failure) — feeds the status page (§5).
 * 7. Return EsslSyncResult so the agent knows exactly what was accepted / skipped / errored (§2.8–2.9).
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AttendanceSyncService {

    private final AttendanceDeviceRepository deviceRepository;
    private final EmpMasterRepository empMasterRepository;
    private final EmpAttendRawPunchRepository rawPunchRepository;
    private final EsslSyncRunLogRepository syncRunLogRepository;
    private final MasterBranchRepository branchRepository;
    private final AttendanceService attendanceService;
    private final UnregisteredPunchService unregisteredPunchService;
    private final EmpAttendUnregisteredPunchRepository unregisteredPunchRepository;

    // -------------------------------------------------------------------------
    // Sync batch processing
    // -------------------------------------------------------------------------

    /**
     * Process a batch of punches from the eSSL sync agent.
     * Persists a sync run log record regardless of outcome.
     */
    @Transactional
    public EsslSyncResult processSyncBatch(EsslSyncRequest request) {
        List<EsslSyncResult.SyncError> errors = new ArrayList<>();
        List<String> successfulPunchIds = new ArrayList<>();
        int accepted = 0;
        int stagedCount = 0;
        int duplicatesSkipped = 0;
        LocalDateTime latestPunchTime = null;

        List<EsslSyncRequest.EsslPunch> punches = request.getPunches();
        if (punches == null || punches.isEmpty()) {
            return EsslSyncResult.builder()
                    .totalReceived(0).accepted(0).stagedCount(0).duplicatesSkipped(0).errors(0)
                    .processedAt(LocalDateTime.now())
                    .build();
        }

        // 1. Bulk Extract Identifiers
        List<String> deviceSerials = punches.stream()
                .map(EsslSyncRequest.EsslPunch::getDeviceSerial)
                .distinct().toList();
        List<String> empCodes = punches.stream()
                .map(EsslSyncRequest.EsslPunch::getEmployeeCode)
                .distinct().toList();
        
        LocalDateTime minTime = punches.stream().map(EsslSyncRequest.EsslPunch::getPunchTime).min(Comparator.naturalOrder()).orElse(LocalDateTime.MIN);
        LocalDateTime maxTime = punches.stream().map(EsslSyncRequest.EsslPunch::getPunchTime).max(Comparator.naturalOrder()).orElse(LocalDateTime.MAX);

        // 2. Bulk Fetch from Database (by serial string AND numeric deviceNo if sent)
        List<AttendanceDevice> devicesBySerial = deviceRepository.findByEsslSerialIn(deviceSerials);
        Map<String, AttendanceDevice> deviceMap = devicesBySerial.stream()
                .filter(d -> d.getEsslSerial() != null)
                .collect(Collectors.toMap(AttendanceDevice::getEsslSerial, Function.identity(),
                        // Two rows for one serial (an archived machine and its replacement): use the live one.
                        (a, b) -> AttendanceDevice.Status.ARCHIVED.equals(a.getStatus()) ? b : a));

        // Also index by deviceNo as string (e.g. "6", "8", "9") if device serial is numeric
        for (AttendanceDevice d : devicesBySerial) {
            if (d.getDeviceNo() != null) {
                deviceMap.putIfAbsent(String.valueOf(d.getDeviceNo()), d);
            }
        }
        // If some deviceSerials are pure integers, fetch by deviceNo directly as fallback
        List<Integer> numericDeviceIds = deviceSerials.stream()
                .filter(s -> s != null && s.matches("^\\d+$"))
                .map(Integer::parseInt)
                .toList();
        if (!numericDeviceIds.isEmpty()) {
            List<AttendanceDevice> devicesByNo = deviceRepository.findByDeviceNoIn(numericDeviceIds);
            for (AttendanceDevice d : devicesByNo) {
                if (d.getDeviceNo() != null) {
                    deviceMap.putIfAbsent(String.valueOf(d.getDeviceNo()), d);
                }
            }
        }
        
        Map<String, EmpMaster> empMap = empMasterRepository.findAllById(empCodes).stream()
                .collect(Collectors.toMap(EmpMaster::getEmpNo, Function.identity(), (a, b) -> a));

        List<EmpAttendRawPunch> existingPunches = rawPunchRepository.findByEmployeeEmpNoInAndPunchTimeBetween(empCodes, minTime, maxTime);
        Set<String> existingPunchKeys = existingPunches.stream()
                .map(p -> p.getEmployee().getEmpNo() + "|" + p.getDeviceId() + "|" + p.getPunchTime().toString())
                .collect(Collectors.toSet());

        List<String> unregisteredCodes = empCodes.stream().filter(c -> !empMap.containsKey(c)).toList();
        Set<String> existingStagedKeys = new java.util.HashSet<>();
        if (!unregisteredCodes.isEmpty()) {
            List<EmpAttendUnregisteredPunch> existingStaged = unregisteredPunchRepository.findByEmployeeCodeInAndPunchTimeBetween(unregisteredCodes, minTime, maxTime);
            existingStagedKeys = existingStaged.stream()
                    .map(p -> p.getEmployeeCode() + "|" + p.getDeviceSerial() + "|" + p.getPunchTime().toString())
                    .collect(Collectors.toSet());
        }

        List<EmpAttendUnregisteredPunch> stagedToSave = new ArrayList<>();

        // 3. Process Punches In Memory
        for (EsslSyncRequest.EsslPunch punch : punches) {
            String punchUid = punch.getEmployeeCode() + "|" + punch.getDeviceSerial() + "|" + punch.getPunchTime().toString();
            try {
                // Resolve Employee
                EmpMaster employee = empMap.get(punch.getEmployeeCode());
                if (employee == null) {
                    if (existingStagedKeys.contains(punchUid)) {
                        log.debug("SYNC: Staged punch duplicate skipped — code={}, device={}, time={}", punch.getEmployeeCode(), punch.getDeviceSerial(), punch.getPunchTime());
                        successfulPunchIds.add(punchUid);
                        continue;
                    }
                    String rawDirection = ("OUT".equalsIgnoreCase(punch.getPunchType()) || "1".equals(punch.getPunchType())) ? "OUT" : "IN";
                    EmpAttendUnregisteredPunch staged = EmpAttendUnregisteredPunch.builder()
                            .employeeCode(punch.getEmployeeCode())
                            .deviceSerial(punch.getDeviceSerial())
                            .deviceId("eSSL-" + punch.getDeviceSerial())
                            .punchTime(punch.getPunchTime())
                            .punchDirection(rawDirection)
                            .punchType(punch.getPunchType())
                            .punchSource("ESSL_UNREGISTERED")
                            .status("PENDING")
                            .build();
                    stagedToSave.add(staged);
                    existingStagedKeys.add(punchUid);

                    accepted++;
                    stagedCount++;
                    successfulPunchIds.add(punchUid);
                    if (latestPunchTime == null || punch.getPunchTime().isAfter(latestPunchTime)) {
                        latestPunchTime = punch.getPunchTime();
                    }
                    continue;
                }

                // Duplicate Check
                String esslDeviceId = "eSSL-" + punch.getDeviceSerial();
                String checkKey = employee.getEmpNo() + "|" + esslDeviceId + "|" + punch.getPunchTime().toString();
                if (existingPunchKeys.contains(checkKey)) {
                    duplicatesSkipped++;
                    log.debug("SYNC: Duplicate skipped — emp={}, device={}, time={}", punch.getEmployeeCode(), punch.getDeviceSerial(), punch.getPunchTime());
                    // Since it's already in our DB, we tell the Python agent it successfully saved so it drops it from queue
                    successfulPunchIds.add(punchUid);
                    continue;
                }

                // Resolve Device
                AttendanceDevice device = deviceMap.get(punch.getDeviceSerial());
                // A machine that has only called our push endpoint and awaits approval (or was turned
                // away) is "not registered" as far as this feed goes, not a deactivated device.
                if (device != null && (AttendanceDevice.Status.DISCOVERED.equals(device.getStatus())
                        || AttendanceDevice.Status.REJECTED.equals(device.getStatus()))) {
                    device = null;
                }
                
                // If device is NOT registered, save the raw punch to emp_attend_raw_punch but do NOT calculate daily attendance
                if (device == null) {
                    log.warn("SYNC: Unregistered device serial '{}' — punch saved to raw data only (excluded from daily attendance calculation)", punch.getDeviceSerial());
                    MasterBranch fallbackBranch = (employee.getJobDetail() != null && employee.getJobDetail().getBranch() != null)
                            ? employee.getJobDetail().getBranch()
                            : branchRepository.findAll().stream().findFirst().orElse(null);

                    if (fallbackBranch != null) {
                        String rawDirection = ("OUT".equalsIgnoreCase(punch.getPunchType()) || "1".equals(punch.getPunchType())) ? "OUT" : "IN";
                        EmpAttendRawPunch unregPunch = EmpAttendRawPunch.builder()
                                .employee(employee)
                                .branch(fallbackBranch)
                                .punchTime(punch.getPunchTime())
                                .punchDirection(rawDirection)
                                .deviceId(esslDeviceId)
                                .punchLocation("eSSL-UNREGISTERED-" + punch.getDeviceSerial())
                                .punchSource("ESSL_UNREGISTERED")
                                .dailySummary(null) // NOT linked to daily summary! Excluded from calculations.
                                .build();
                        rawPunchRepository.save(unregPunch);
                        existingPunchKeys.add(checkKey);
                    }

                    accepted++;
                    successfulPunchIds.add(punchUid);
                    if (latestPunchTime == null || punch.getPunchTime().isAfter(latestPunchTime)) {
                        latestPunchTime = punch.getPunchTime();
                    }
                    continue;
                }

                if (!Boolean.TRUE.equals(device.getIsActive())) {
                    throw new IllegalStateException("Device is deactivated: " + punch.getDeviceSerial());
                }

                Integer branchId = device.getBranch() != null ? device.getBranch().getBranchId() : null;
                if (branchId == null && employee.getJobDetail() != null && employee.getJobDetail().getBranch() != null) {
                    branchId = employee.getJobDetail().getBranch().getBranchId();
                }



                // Validate & resolve punch direction based on machine configuration (deviceType)
                String direction;
                if (device != null && device.getDeviceType() != null) {
                    String devType = device.getDeviceType().toUpperCase();
                    if ("IN".equals(devType)) {
                        direction = "IN";
                    } else if ("OUT".equals(devType)) {
                        direction = "OUT";
                    } else {
                        // Two-Way / Multi-purpose Device (IN_AND_OUT)
                        direction = ("OUT".equalsIgnoreCase(punch.getPunchType()) || "1".equals(punch.getPunchType())) ? "OUT" : "IN";
                    }
                } else {
                    direction = ("OUT".equalsIgnoreCase(punch.getPunchType()) || "1".equals(punch.getPunchType())) ? "OUT" : "IN";
                }

                if (!"IN".equals(direction) && !"OUT".equals(direction)) {
                    log.error("SYNC: Invalid punch direction '{}' — punch rejected", direction);
                    throw new ValidationException("Invalid punch direction: " + direction);
                }

                // Delegate
                PunchRequest punchRequest = PunchRequest.builder()
                        .empNo(employee.getEmpNo())
                        .branchId(branchId)
                        .punchTime(punch.getPunchTime())
                        .punchDirection(direction.toUpperCase())
                        .deviceId(esslDeviceId)
                        .punchLocation("eSSL-" + punch.getDeviceSerial())
                        .punchSource("ESSL")
                        .build();

                attendanceService.recordPunch(punchRequest);
                
                accepted++;
                successfulPunchIds.add(punchUid);

                if (latestPunchTime == null || punch.getPunchTime().isAfter(latestPunchTime)) {
                    latestPunchTime = punch.getPunchTime();
                }

            } catch (Exception e) {
                log.warn("SYNC: Failed to process punch — emp={}, device={}, time={}, reason={}",
                        punch.getEmployeeCode(), punch.getDeviceSerial(), punch.getPunchTime(), e.getMessage());
                errors.add(EsslSyncResult.SyncError.builder()
                        .employeeCode(punch.getEmployeeCode())
                        .deviceSerial(punch.getDeviceSerial())
                        .punchTime(punch.getPunchTime())
                        .reason(e.getMessage())
                        .build());
            }
        }

        if (!stagedToSave.isEmpty()) {
            unregisteredPunchService.stageBatch(stagedToSave);
        }

        int total = punches.size();
        log.info("SYNC: Batch complete — total={}, accepted={}, staged={}, duplicates={}, errors={}",
                total, accepted, stagedCount, duplicatesSkipped, errors.size());

        String batchStatus = resolveBatchStatus(accepted, duplicatesSkipped, errors.size(), total);

        persistRunLog(request.getAgentId(), total, accepted, duplicatesSkipped,
                errors.size(), latestPunchTime, batchStatus, null);

        return EsslSyncResult.builder()
                .totalReceived(total)
                .accepted(accepted)
                .stagedCount(stagedCount)
                .duplicatesSkipped(duplicatesSkipped)
                .errors(errors.size())
                .processedAt(LocalDateTime.now())
                .successfulPunchIds(successfulPunchIds)
                .syncErrors(errors.isEmpty() ? null : errors)
                .build();
    }

    // -------------------------------------------------------------------------
    // Status / monitoring (§5 of attendance-sync-procedure.md)
    // -------------------------------------------------------------------------

    /**
     * Returns the current sync health and last 20 run summaries.
     * Consumed by GET /api/v1/attendance/sync/status.
     */
    public EsslSyncStatusResponse getSyncStatus() {
        Optional<EsslSyncRunLog> lastRunOpt = syncRunLogRepository.findFirstByOrderByReceivedAtDesc();
        List<EsslSyncRunLog> recentRuns = syncRunLogRepository.findTop20ByOrderByReceivedAtDesc();

        // Compute overall watermark = latest lastPunchTime across all logged runs
        LocalDateTime overallWatermark = recentRuns.stream()
                .map(EsslSyncRunLog::getLastPunchTime)
                .filter(t -> t != null)
                .max(Comparator.naturalOrder())
                .orElse(null);

        EsslSyncStatusResponse.EsslSyncStatusResponseBuilder builder = EsslSyncStatusResponse.builder()
                .overallWatermark(overallWatermark)
                .recentRuns(recentRuns.stream().map(this::toRunSummary).toList());

        lastRunOpt.ifPresent(last -> builder
                .lastRunAt(last.getReceivedAt())
                .lastRunStatus(last.getStatus())
                .lastRunAccepted(last.getAccepted())
                .lastRunDuplicates(last.getDuplicatesSkipped())
                .lastRunErrors(last.getErrors())
        );

        return builder.build();
    }

    /**
     * Determines overall batch status string.
     * COMPLETED  → at least one punch accepted/skipped, zero errors OR only duplicates
     * PARTIAL    → mix of accepted and errored
     * FAILED     → everything errored, nothing accepted
     */
    private String resolveBatchStatus(int accepted, int duplicates, int errorCount, int total) {
        if (errorCount == 0) return "COMPLETED";
        if (accepted == 0 && duplicates == 0) return "FAILED";
        return "PARTIAL";
    }

    /** Persists one sync run log row for monitoring purposes. */
    private void persistRunLog(String agentId, int total, int accepted, int duplicates,
                               int errors, LocalDateTime lastPunchTime, String status, String errorDetail) {
        try {
            syncRunLogRepository.save(EsslSyncRunLog.builder()
                    .agentId(agentId)
                    .receivedAt(LocalDateTime.now())
                    .totalReceived(total)
                    .accepted(accepted)
                    .duplicatesSkipped(duplicates)
                    .errors(errors)
                    .lastPunchTime(lastPunchTime)
                    .status(status)
                    .errorDetail(errorDetail)
                    .build());
        } catch (Exception ex) {
            // Logging a run log failure must never bubble up and fail the actual sync response
            log.error("SYNC: Failed to persist sync run log — {}", ex.getMessage());
        }
    }

    private EsslSyncStatusResponse.SyncRunSummary toRunSummary(EsslSyncRunLog log) {
        return EsslSyncStatusResponse.SyncRunSummary.builder()
                .runId(log.getRunId())
                .agentId(log.getAgentId())
                .receivedAt(log.getReceivedAt())
                .totalReceived(log.getTotalReceived())
                .accepted(log.getAccepted())
                .duplicatesSkipped(log.getDuplicatesSkipped())
                .errors(log.getErrors())
                .lastPunchTime(log.getLastPunchTime())
                .status(log.getStatus())
                .errorDetail(log.getErrorDetail())
                .build();
    }

    /** Marker exception for duplicate punch detection — not an error, just skip. */
    private static class DuplicatePunchException extends RuntimeException {
        DuplicatePunchException() {
            super("Duplicate punch");
        }
    }
}
