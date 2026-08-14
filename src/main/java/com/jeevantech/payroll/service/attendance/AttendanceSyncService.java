package com.jeevantech.payroll.service.attendance;

import com.jeevantech.payroll.dto.request.tams.EsslSyncRequest;
import com.jeevantech.payroll.dto.request.tams.PunchRequest;
import com.jeevantech.payroll.dto.response.tams.EsslSyncResult;
import com.jeevantech.payroll.dto.response.tams.EsslSyncStatusResponse;
import com.jeevantech.payroll.entity.employee.EmpMaster;
import com.jeevantech.payroll.entity.tams.AttendanceDevice;
import com.jeevantech.payroll.entity.tams.EsslSyncRunLog;
import com.jeevantech.payroll.repository.employee.EmpMasterRepository;
import com.jeevantech.payroll.repository.tams.AttendanceDeviceRepository;
import com.jeevantech.payroll.repository.tams.EmpAttendRawPunchRepository;
import com.jeevantech.payroll.repository.tams.EsslSyncRunLogRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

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
    private final AttendanceService attendanceService;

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
        int accepted = 0;
        int duplicatesSkipped = 0;
        LocalDateTime latestPunchTime = null;

        for (EsslSyncRequest.EsslPunch punch : request.getPunches()) {
            try {
                processSinglePunch(punch);
                accepted++;

                // Track the latest punch time in this batch for watermark reporting
                if (latestPunchTime == null || punch.getPunchTime().isAfter(latestPunchTime)) {
                    latestPunchTime = punch.getPunchTime();
                }

            } catch (DuplicatePunchException e) {
                duplicatesSkipped++;
                log.debug("SYNC: Duplicate skipped — emp={}, device={}, time={}",
                        punch.getEmployeeCode(), punch.getDeviceSerial(), punch.getPunchTime());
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

        int total = request.getPunches().size();
        log.info("SYNC: Batch complete — total={}, accepted={}, duplicates={}, errors={}",
                total, accepted, duplicatesSkipped, errors.size());

        // Determine overall batch status
        String batchStatus = resolveBatchStatus(accepted, duplicatesSkipped, errors.size(), total);

        // Persist run log for monitoring (§5 of attendance-sync-procedure.md)
        persistRunLog(request.getAgentId(), total, accepted, duplicatesSkipped,
                errors.size(), latestPunchTime, batchStatus, null);

        return EsslSyncResult.builder()
                .totalReceived(total)
                .accepted(accepted)
                .duplicatesSkipped(duplicatesSkipped)
                .errors(errors.size())
                .processedAt(LocalDateTime.now())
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

    // -------------------------------------------------------------------------
    // Internal helpers
    // -------------------------------------------------------------------------

    /**
     * Process one punch event.
     *
     * Duplicate identity (§2.4): employeeCode + deviceSerial + punchTime
     * Punch source: always "ESSL" for sync-agent punches.
     */
    private void processSinglePunch(EsslSyncRequest.EsslPunch punch) {

        // 1. Resolve device serial → branch ID
        Optional<AttendanceDevice> deviceOpt = deviceRepository.findByEsslSerial(punch.getDeviceSerial());
        Integer branchId;
        if (deviceOpt.isPresent()) {
            AttendanceDevice device = deviceOpt.get();
            if (!Boolean.TRUE.equals(device.getIsActive())) {
                throw new IllegalStateException("Device is deactivated: " + punch.getDeviceSerial());
            }
            branchId = device.getBranch() != null ? device.getBranch().getBranchId() : null;
        } else {
            // Device not yet registered — accept punch without branch mapping
            log.warn("SYNC: Unknown device serial '{}' — punch accepted without branch mapping",
                    punch.getDeviceSerial());
            branchId = null;
        }

        // 2. Resolve employee code → EmpMaster
        Optional<EmpMaster> employeeOpt = empMasterRepository.findById(punch.getEmployeeCode());
        if (employeeOpt.isEmpty()) {
            // Employee not yet imported into payroll — log and skip, do NOT throw.
            // Throwing causes the agent to retry this batch endlessly, since the punch
            // will never succeed until the employee is added.
            log.warn("SYNC: Employee '{}' not found in payroll system — punch skipped (device={}, time={}). " +
                            "Import the employee into payroll to start recording their punches.",
                    punch.getEmployeeCode(), punch.getDeviceSerial(), punch.getPunchTime());
            throw new DuplicatePunchException(); // reuse skip-silently path
        }
        EmpMaster employee = employeeOpt.get();

        // 3. Duplicate check — composite key: emp + device + punchTime (§2.4 of procedure doc)
        //    The device_id stored in the DB is "eSSL-<serial>" (set below in PunchRequest).
        String esslDeviceId = "eSSL-" + punch.getDeviceSerial();
        if (rawPunchRepository.existsByEmployee_EmpNoAndDeviceIdAndPunchTime(
                employee.getEmpNo(), esslDeviceId, punch.getPunchTime())) {
            throw new DuplicatePunchException();
        }

        // 4. Validate punch direction
        String direction = punch.getPunchType();
        if (!"IN".equalsIgnoreCase(direction) && !"OUT".equalsIgnoreCase(direction)) {
            throw new IllegalArgumentException("Invalid punch type: " + direction + ". Must be IN or OUT.");
        }

        // 5. Delegate to attendance engine, tagging source as ESSL
        PunchRequest punchRequest = PunchRequest.builder()
                .empNo(employee.getEmpNo())
                .branchId(branchId)
                .punchTime(punch.getPunchTime())
                .punchDirection(direction.toUpperCase())
                .deviceId(esslDeviceId)
                .punchLocation("eSSL-" + punch.getDeviceSerial())
                .punchSource("ESSL")          // ← correctly tagged (was defaulting to MANUAL)
                .build();

        attendanceService.recordPunch(punchRequest);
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
