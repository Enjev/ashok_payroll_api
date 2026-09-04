package com.jeevantech.payroll.service.attendance;

import com.jeevantech.payroll.dto.request.tams.PunchRequest;
import com.jeevantech.payroll.dto.response.tams.UnregisteredEmployeeSummaryResponse;
import com.jeevantech.payroll.dto.response.tams.UnregisteredPunchResponse;
import com.jeevantech.payroll.entity.employee.EmpMaster;
import com.jeevantech.payroll.entity.tams.EmpAttendUnregisteredPunch;
import com.jeevantech.payroll.exception.ResourceNotFoundException;
import com.jeevantech.payroll.exception.ValidationException;
import com.jeevantech.payroll.repository.employee.EmpMasterRepository;
import com.jeevantech.payroll.repository.tams.EmpAttendRawPunchRepository;
import com.jeevantech.payroll.repository.tams.EmpAttendUnregisteredPunchRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import com.jeevantech.payroll.service.employee.EmployeeRegisteredEvent;

import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class UnregisteredPunchService {

    private final EmpAttendUnregisteredPunchRepository unregisteredPunchRepository;
    private final EmpAttendRawPunchRepository rawPunchRepository;
    private final EmpMasterRepository empMasterRepository;
    private final AttendanceService attendanceService;

    /** Proxy-aware self reference so {@code @Transactional} still applies on internal calls. */
    private final org.springframework.beans.factory.ObjectProvider<UnregisteredPunchService> self;

    /**
     * Safely stages an unregistered punch so data is never lost.
     */
    @Transactional
    public void stageUnregisteredPunch(String employeeCode, String deviceSerial, String deviceId,
                                      LocalDateTime punchTime, String punchDirection,
                                      String punchType, String punchSource) {
        if (employeeCode == null || employeeCode.trim().isEmpty()) {
            log.warn("Cannot stage unregistered punch: missing employeeCode");
            return;
        }

        String cleanCode = employeeCode.trim();
        String cleanSerial = (deviceSerial != null && !deviceSerial.isBlank()) ? deviceSerial.trim() : "UNKNOWN";
        boolean exists = unregisteredPunchRepository.existsByEmployeeCodeAndDeviceSerialAndPunchTime(
                cleanCode, cleanSerial, punchTime);

        if (exists) {
            log.debug("Unregistered punch already staged: code={}, device={}, time={}",
                    cleanCode, cleanSerial, punchTime);
            return;
        }

        String rawDirection = ("OUT".equalsIgnoreCase(punchType) || "1".equals(punchType) || "OUT".equalsIgnoreCase(punchDirection)) ? "OUT" : "IN";

        EmpAttendUnregisteredPunch staged = EmpAttendUnregisteredPunch.builder()
                .employeeCode(cleanCode)
                .deviceSerial(cleanSerial)
                .deviceId(deviceId != null ? deviceId : "eSSL-" + cleanSerial)
                .punchTime(punchTime)
                .punchDirection(rawDirection)
                .punchType(punchType)
                .punchSource(punchSource != null ? punchSource : "ESSL_UNREGISTERED")
                .status("PENDING")
                .build();

        unregisteredPunchRepository.save(staged);
        log.info("STAGED UNREGISTERED PUNCH: code={}, device={}, time={}, dir={}",
                cleanCode, deviceSerial, punchTime, punchDirection);
    }

    /**
     * Listens for employee registration events and triggers punch reconciliation.
     */
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void onEmployeeRegistered(EmployeeRegisteredEvent event) {
        try {
            int reconciled = reconcilePunchesForEmployee(event.empNo(), "SYSTEM_AUTO_RECONCILE");
            if (reconciled > 0) {
                log.info("Auto-reconciled {} pending punches for employee {}", reconciled, event.empNo());
            }
        } catch (Exception e) {
            log.error("Failed to auto-reconcile staged punches for employee {}: {}", event.empNo(), e.getMessage());
        }
    }

    /**
     * Bulk stage unregistered punches.
     */
    @Transactional
    public void stageBatch(List<EmpAttendUnregisteredPunch> punches) {
        if (punches != null && !punches.isEmpty()) {
            unregisteredPunchRepository.saveAll(punches);
        }
    }

    /**
     * Reconciles all pending staged punches for an employee who has now been registered.
     */
    @Transactional
    public int reconcilePunchesForEmployee(String empNo, String resolvedBy) {
        if (empNo == null || empNo.trim().isEmpty()) {
            return 0;
        }

        String cleanEmpNo = empNo.trim();
        Optional<EmpMaster> optEmp = empMasterRepository.findById(cleanEmpNo);
        if (optEmp.isEmpty()) {
            log.warn("Cannot reconcile punches: employee {} not found in emp_master", cleanEmpNo);
            return 0;
        }

        EmpMaster employee = optEmp.get();
        if (!"ACTIVE".equalsIgnoreCase(employee.getStatus())) {
            log.info("Employee {} is currently in status '{}' (not ACTIVE). Skipping punch reconciliation.", cleanEmpNo, employee.getStatus());
            return 0;
        }

        List<EmpAttendUnregisteredPunch> pendingList =
                unregisteredPunchRepository.findByEmployeeCodeAndStatusOrderByPunchTimeAsc(cleanEmpNo, "PENDING");

        if (pendingList.isEmpty()) {
            return 0;
        }

        LocalDateTime minTime = pendingList.get(0).getPunchTime();
        LocalDateTime maxTime = pendingList.get(pendingList.size() - 1).getPunchTime();
        List<com.jeevantech.payroll.entity.tams.EmpAttendRawPunch> existingRaw = rawPunchRepository.findByEmployeeEmpNoInAndPunchTimeBetween(List.of(cleanEmpNo), minTime, maxTime);
        java.util.Set<String> existingRawKeys = existingRaw.stream()
                .map(p -> (p.getEmployee() != null ? p.getEmployee().getEmpNo() : cleanEmpNo) + "|" + (p.getDeviceId() != null ? p.getDeviceId() : "") + "|" + p.getPunchTime().toString())
                .collect(Collectors.toSet());

        log.info("Reconciling {} pending punches for employee {}", pendingList.size(), cleanEmpNo);
        int successCount = 0;

        for (EmpAttendUnregisteredPunch staged : pendingList) {
            try {
                String esslDeviceId = staged.getDeviceId() != null ? staged.getDeviceId()
                        : ("eSSL-" + (staged.getDeviceSerial() != null ? staged.getDeviceSerial() : "UNKNOWN"));
                String checkKey = employee.getEmpNo() + "|" + esslDeviceId + "|" + staged.getPunchTime().toString();
                if (existingRawKeys.contains(checkKey)) {
                    staged.setStatus("RESOLVED");
                    staged.setResolvedEmployee(employee);
                    staged.setResolvedAt(LocalDateTime.now());
                    staged.setResolvedBy(resolvedBy != null ? resolvedBy : "SYSTEM_AUTO_RECONCILE");
                    staged.setNotes("Already present in raw attendance");
                    successCount++;
                    continue;
                }

                PunchRequest punchRequest = PunchRequest.builder()
                        .empNo(employee.getEmpNo())
                        .branchId(employee.getJobDetail() != null && employee.getJobDetail().getBranch() != null
                                ? employee.getJobDetail().getBranch().getBranchId() : null)
                        .punchTime(staged.getPunchTime())
                        .punchDirection(staged.getPunchDirection())
                        .deviceId(esslDeviceId)
                        .punchLocation(esslDeviceId)
                        .punchSource("ESSL_RECONCILED")
                        .build();

                attendanceService.recordPunch(punchRequest);
                existingRawKeys.add(checkKey);

                staged.setStatus("RESOLVED");
                staged.setResolvedEmployee(employee);
                staged.setResolvedAt(LocalDateTime.now());
                staged.setResolvedBy(resolvedBy != null ? resolvedBy : "SYSTEM_AUTO_RECONCILE");
                successCount++;
            } catch (Exception e) {
                log.error("Failed to reconcile punch id {}: {}", staged.getId(), e.getMessage());
            }
        }

        unregisteredPunchRepository.saveAll(pendingList);
        log.info("Reconciliation complete for employee {}: {} of {} punches processed",
                cleanEmpNo, successCount, pendingList.size());
        return successCount;
    }

    /**
     * Batch reconciles all pending punches where the employee code now exists in emp_master.
     * Chunks into batches to prevent long transaction locking.
     *
     * <p>Deliberately NOT {@code @Transactional}: each employee is reconciled in its own
     * transaction so a single bad punch cannot roll back the whole batch, and progress is
     * durable. The per-employee call goes through {@code self} rather than {@code this} — a
     * direct call would bypass the Spring proxy and silently run
     * {@link #reconcilePunchesForEmployee} with no transaction at all, leaving
     * {@code recordPunch} and the PENDING→RESOLVED update non-atomic and re-importing the
     * same punches on the next run.</p>
     */
    public int reconcileAllPending(String resolvedBy) {
        List<String> distinctCodes = unregisteredPunchRepository.findDistinctPendingEmployeeCodes();
        if (distinctCodes == null || distinctCodes.isEmpty()) {
            return 0;
        }

        int totalReconciled = 0;
        int batchSize = 50;
        for (int i = 0; i < distinctCodes.size(); i += batchSize) {
            List<String> codeChunk = distinctCodes.subList(i, Math.min(i + batchSize, distinctCodes.size()));
            List<EmpMaster> activeEmployees = empMasterRepository.findAllById(codeChunk);
            for (EmpMaster emp : activeEmployees) {
                if ("ACTIVE".equalsIgnoreCase(emp.getStatus())) {
                    try {
                        totalReconciled += self.getObject()
                                .reconcilePunchesForEmployee(emp.getEmpNo(), resolvedBy);
                    } catch (Exception e) {
                        log.error("Error reconciling punches for employee {}: {}", emp.getEmpNo(), e.getMessage());
                    }
                }
            }
        }

        log.info("Batch reconciliation completed: total {} punches reconciled across {} codes",
                totalReconciled, distinctCodes.size());
        return totalReconciled;
    }

    /**
     * Manually map all pending punches of an unregistered code to a target employee.
     */
    @Transactional
    public int manualMapPunchesByCode(String sourceCode, String targetEmpNo, String resolvedBy, String notes) {
        if (sourceCode == null || targetEmpNo == null) {
            throw new ValidationException("Source code and target employee number are required");
        }

        EmpMaster targetEmployee = empMasterRepository.findById(targetEmpNo)
                .orElseThrow(() -> new ResourceNotFoundException("Employee", "empNo", targetEmpNo));

        if (!"ACTIVE".equalsIgnoreCase(targetEmployee.getStatus())) {
            throw new ValidationException("Cannot map punches: target employee [" + targetEmpNo + "] is not active");
        }

        List<EmpAttendUnregisteredPunch> pendingList =
                unregisteredPunchRepository.findByEmployeeCodeAndStatusOrderByPunchTimeAsc(sourceCode.trim(), "PENDING");

        if (pendingList.isEmpty()) {
            return 0;
        }

        LocalDateTime minTime = pendingList.get(0).getPunchTime();
        LocalDateTime maxTime = pendingList.get(pendingList.size() - 1).getPunchTime();
        List<com.jeevantech.payroll.entity.tams.EmpAttendRawPunch> existingRaw = rawPunchRepository.findByEmployeeEmpNoInAndPunchTimeBetween(List.of(targetEmployee.getEmpNo()), minTime, maxTime);
        java.util.Set<String> existingRawKeys = existingRaw.stream()
                .map(p -> (p.getEmployee() != null ? p.getEmployee().getEmpNo() : targetEmployee.getEmpNo()) + "|" + (p.getDeviceId() != null ? p.getDeviceId() : "") + "|" + p.getPunchTime().toString())
                .collect(Collectors.toSet());

        int successCount = 0;
        for (EmpAttendUnregisteredPunch staged : pendingList) {
            try {
                String esslDeviceId = staged.getDeviceId() != null ? staged.getDeviceId()
                        : ("eSSL-" + (staged.getDeviceSerial() != null ? staged.getDeviceSerial() : "UNKNOWN"));
                String checkKey = targetEmployee.getEmpNo() + "|" + esslDeviceId + "|" + staged.getPunchTime().toString();
                if (existingRawKeys.contains(checkKey)) {
                    staged.setStatus("RESOLVED");
                    staged.setResolvedEmployee(targetEmployee);
                    staged.setResolvedAt(LocalDateTime.now());
                    staged.setResolvedBy(resolvedBy);
                    staged.setNotes("Already present in raw attendance");
                    successCount++;
                    continue;
                }

                PunchRequest punchRequest = PunchRequest.builder()
                        .empNo(targetEmployee.getEmpNo())
                        .branchId(targetEmployee.getJobDetail() != null && targetEmployee.getJobDetail().getBranch() != null
                                ? targetEmployee.getJobDetail().getBranch().getBranchId() : null)
                        .punchTime(staged.getPunchTime())
                        .punchDirection(staged.getPunchDirection())
                        .deviceId(esslDeviceId)
                        .punchLocation(esslDeviceId)
                        .punchSource("MANUAL_MAPPED")
                        .build();

                attendanceService.recordPunch(punchRequest);
                existingRawKeys.add(checkKey);

                staged.setStatus("RESOLVED");
                staged.setResolvedEmployee(targetEmployee);
                staged.setResolvedAt(LocalDateTime.now());
                staged.setResolvedBy(resolvedBy);
                staged.setNotes(notes != null ? notes : "Manually mapped from code: " + sourceCode);
                successCount++;
            } catch (Exception e) {
                log.error("Failed to manual-map punch id {}: {}", staged.getId(), e.getMessage());
            }
        }

        unregisteredPunchRepository.saveAll(pendingList);
        return successCount;
    }

    /**
     * Manually map a single staged punch to a target employee.
     */
    @Transactional
    public void manualMapSinglePunch(Long punchId, String targetEmpNo, String resolvedBy, String notes) {
        EmpAttendUnregisteredPunch staged = unregisteredPunchRepository.findById(punchId)
                .orElseThrow(() -> new ResourceNotFoundException("UnregisteredPunch", "id", punchId));

        if (!"PENDING".equalsIgnoreCase(staged.getStatus())) {
            throw new ValidationException("Only pending punches can be mapped. Current status: " + staged.getStatus());
        }

        EmpMaster targetEmployee = empMasterRepository.findById(targetEmpNo)
                .orElseThrow(() -> new ResourceNotFoundException("Employee", "empNo", targetEmpNo));

        if (!"ACTIVE".equalsIgnoreCase(targetEmployee.getStatus())) {
            throw new ValidationException("Cannot map punches: target employee [" + targetEmpNo + "] is not active");
        }

        String esslDeviceId = staged.getDeviceId() != null ? staged.getDeviceId()
                : ("eSSL-" + (staged.getDeviceSerial() != null ? staged.getDeviceSerial() : "UNKNOWN"));

        boolean alreadyInRaw = rawPunchRepository.findByEmployeeEmpNoInAndPunchTimeBetween(
                List.of(targetEmployee.getEmpNo()), staged.getPunchTime(), staged.getPunchTime()).stream()
                .anyMatch(p -> esslDeviceId.equals(p.getDeviceId()));

        if (!alreadyInRaw) {
            PunchRequest punchRequest = PunchRequest.builder()
                    .empNo(targetEmployee.getEmpNo())
                    .branchId(targetEmployee.getJobDetail() != null && targetEmployee.getJobDetail().getBranch() != null
                            ? targetEmployee.getJobDetail().getBranch().getBranchId() : null)
                    .punchTime(staged.getPunchTime())
                    .punchDirection(staged.getPunchDirection())
                    .deviceId(esslDeviceId)
                    .punchLocation(esslDeviceId)
                    .punchSource("MANUAL_MAPPED")
                    .build();

            attendanceService.recordPunch(punchRequest);
        }

        staged.setStatus("RESOLVED");
        staged.setResolvedEmployee(targetEmployee);
        staged.setResolvedAt(LocalDateTime.now());
        staged.setResolvedBy(resolvedBy);
        staged.setNotes(notes != null ? notes : "Manually mapped punch");
        unregisteredPunchRepository.save(staged);
    }

    /**
     * Dismisses/ignores a staged punch (e.g. test punch or contractor).
     */
    @Transactional
    public void ignorePunch(Long punchId, String reason, String ignoredBy) {
        EmpAttendUnregisteredPunch staged = unregisteredPunchRepository.findById(punchId)
                .orElseThrow(() -> new ResourceNotFoundException("UnregisteredPunch", "id", punchId));

        if (!"PENDING".equalsIgnoreCase(staged.getStatus())) {
            throw new ValidationException("Only pending punches can be ignored. Current status: " + staged.getStatus());
        }

        staged.setStatus("IGNORED");
        staged.setResolvedBy(ignoredBy);
        staged.setNotes(reason);
        staged.setResolvedAt(LocalDateTime.now());
        unregisteredPunchRepository.save(staged);
    }

    /**
     * Paginated retrieval of staged punches.
     */
    @Transactional(readOnly = true)
    public Page<UnregisteredPunchResponse> getUnregisteredPunches(String status, String employeeCode, Pageable pageable) {
        Page<EmpAttendUnregisteredPunch> page;
        boolean hasStatus = status != null && !status.trim().isEmpty() && !"ALL".equalsIgnoreCase(status);
        boolean hasCode = employeeCode != null && !employeeCode.trim().isEmpty();

        if (hasStatus && hasCode) {
            page = unregisteredPunchRepository.findByStatusAndEmployeeCodeContainingIgnoreCaseOrderByPunchTimeDesc(
                    status.trim(), employeeCode.trim(), pageable);
        } else if (hasStatus) {
            page = unregisteredPunchRepository.findByStatusOrderByPunchTimeDesc(status.trim(), pageable);
        } else if (hasCode) {
            page = unregisteredPunchRepository.findByEmployeeCodeContainingIgnoreCaseOrderByPunchTimeDesc(
                    employeeCode.trim(), pageable);
        } else {
            page = unregisteredPunchRepository.findAllByOrderByPunchTimeDesc(pageable);
        }

        return page.map(this::toResponse);
    }

    /**
     * Summary grouped by distinct unregistered employee code.
     */
    @Transactional(readOnly = true)
    public List<UnregisteredEmployeeSummaryResponse> getUnregisteredEmployeesSummary() {
        List<Object[]> rows = unregisteredPunchRepository.findPendingSummaryGrouped();
        List<String> codes = rows.stream().map(r -> (String) r[0]).toList();

        Map<String, EmpMaster> existingEmpMap = empMasterRepository.findAllById(codes).stream()
                .collect(Collectors.toMap(EmpMaster::getEmpNo, e -> e));

        List<UnregisteredEmployeeSummaryResponse> summaries = new ArrayList<>();
        for (Object[] r : rows) {
            String code = (String) r[0];
            long count = ((Number) r[1]).longValue();
            
            LocalDateTime earliest = toLocalDateTime(r[2]);
            LocalDateTime latest = toLocalDateTime(r[3]);

            EmpMaster matched = existingEmpMap.get(code);

            summaries.add(UnregisteredEmployeeSummaryResponse.builder()
                    .employeeCode(code)
                    .pendingPunchCount(count)
                    .earliestPunchTime(earliest)
                    .latestPunchTime(latest)
                    .employeeExistsInMaster(matched != null)
                    .matchedEmpNo(matched != null ? matched.getEmpNo() : null)
                    .matchedEmployeeName(matched != null
                            ? matched.getFirstName() + " " + (matched.getLastName() != null ? matched.getLastName() : "")
                            : null)
                    .build());
        }

        return summaries;
    }

    private LocalDateTime toLocalDateTime(Object obj) {
        if (obj == null) return null;
        if (obj instanceof LocalDateTime) return (LocalDateTime) obj;
        if (obj instanceof Timestamp) return ((Timestamp) obj).toLocalDateTime();
        return null;
    }

    private UnregisteredPunchResponse toResponse(EmpAttendUnregisteredPunch punch) {
        String empName = null;
        String resolvedEmpNo = null;
        if (punch.getResolvedEmployee() != null) {
            resolvedEmpNo = punch.getResolvedEmployee().getEmpNo();
            empName = punch.getResolvedEmployee().getFirstName() + " " +
                    (punch.getResolvedEmployee().getLastName() != null ? punch.getResolvedEmployee().getLastName() : "");
        }

        return UnregisteredPunchResponse.builder()
                .id(punch.getId())
                .employeeCode(punch.getEmployeeCode())
                .deviceSerial(punch.getDeviceSerial())
                .deviceId(punch.getDeviceId())
                .punchTime(punch.getPunchTime())
                .punchDirection(punch.getPunchDirection())
                .punchType(punch.getPunchType())
                .punchSource(punch.getPunchSource())
                .status(punch.getStatus())
                .resolvedEmpNo(resolvedEmpNo)
                .resolvedEmployeeName(empName)
                .resolvedAt(punch.getResolvedAt())
                .resolvedBy(punch.getResolvedBy())
                .notes(punch.getNotes())
                .createdAt(punch.getCreatedAt())
                .build();
    }
}
