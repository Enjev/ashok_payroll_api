package com.jeevantech.payroll.service.attendance;

import com.jeevantech.payroll.dto.request.tams.EsslSyncRequest;
import com.jeevantech.payroll.dto.request.tams.PunchRequest;
import com.jeevantech.payroll.dto.response.tams.EsslSyncResult;
import com.jeevantech.payroll.entity.employee.EmpMaster;
import com.jeevantech.payroll.entity.tams.AttendanceDevice;
import com.jeevantech.payroll.repository.employee.EmpMasterRepository;
import com.jeevantech.payroll.repository.tams.AttendanceDeviceRepository;
import com.jeevantech.payroll.repository.tams.EmpAttendRawPunchRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Processes batches of raw punch events arriving from the eSSL Sync Agent.
 *
 * Flow for each punch:
 * 1. Validate device serial → find branch
 * 2. Validate employee code → find employee
 * 3. Duplicate check (same empNo + punchTime already exists → skip)
 * 4. Record punch via AttendanceService.recordPunch()
 * 5. Return aggregated EsslSyncResult to the sync agent
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AttendanceSyncService {

    private final AttendanceDeviceRepository deviceRepository;
    private final EmpMasterRepository empMasterRepository;
    private final EmpAttendRawPunchRepository rawPunchRepository;
    private final AttendanceService attendanceService;

    @Transactional
    public EsslSyncResult processSyncBatch(EsslSyncRequest request) {
        List<EsslSyncResult.SyncError> errors = new ArrayList<>();
        int accepted = 0;
        int duplicatesSkipped = 0;

        for (EsslSyncRequest.EsslPunch punch : request.getPunches()) {
            try {
                processSinglePunch(punch);
                accepted++;
            } catch (DuplicatePunchException e) {
                duplicatesSkipped++;
                log.debug("SYNC: Duplicate skipped — emp={}, time={}", punch.getEmployeeCode(), punch.getPunchTime());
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

        log.info("SYNC: Batch complete — total={}, accepted={}, duplicates={}, errors={}",
                request.getPunches().size(), accepted, duplicatesSkipped, errors.size());

        return EsslSyncResult.builder()
                .totalReceived(request.getPunches().size())
                .accepted(accepted)
                .duplicatesSkipped(duplicatesSkipped)
                .errors(errors.size())
                .processedAt(LocalDateTime.now())
                .syncErrors(errors.isEmpty() ? null : errors)
                .build();
    }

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
            // Device not registered — still accept punch but without branch
            // This allows punches to arrive even before admin registers the device
            log.warn("SYNC: Unknown device serial '{}' — punch accepted without branch mapping", punch.getDeviceSerial());
            branchId = null;
        }

        // 2. Resolve employee code → EmpMaster
        EmpMaster employee = empMasterRepository.findById(punch.getEmployeeCode())
                .orElseThrow(() -> new IllegalArgumentException(
                        "Employee not found: " + punch.getEmployeeCode()));

        // 3. Duplicate check
        if (rawPunchRepository.existsByEmployee_EmpNoAndPunchTime(
                employee.getEmpNo(), punch.getPunchTime())) {
            throw new DuplicatePunchException();
        }

        // 4. Validate punch direction
        String direction = punch.getPunchType();
        if (!"IN".equalsIgnoreCase(direction) && !"OUT".equalsIgnoreCase(direction)) {
            throw new IllegalArgumentException("Invalid punch type: " + direction + ". Must be IN or OUT.");
        }

        // 5. Delegate to existing attendance engine
        PunchRequest punchRequest = PunchRequest.builder()
                .empNo(employee.getEmpNo())
                .branchId(branchId)
                .punchTime(punch.getPunchTime())
                .punchDirection(direction.toUpperCase())
                .deviceId(punch.getDeviceSerial())
                .punchLocation("eSSL-" + punch.getDeviceSerial())
                .build();

        attendanceService.recordPunch(punchRequest);
    }

    /** Marker exception for duplicate punch detection — not an error, just skip. */
    private static class DuplicatePunchException extends RuntimeException {
        DuplicatePunchException() {
            super("Duplicate punch");
        }
    }
}
