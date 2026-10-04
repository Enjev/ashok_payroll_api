package com.jeevantech.payroll.service.attendance.impl;

import com.jeevantech.payroll.dto.request.tams.ManualAttendanceRequest;
import com.jeevantech.payroll.dto.request.tams.ManualPunchActionDTO;
import com.jeevantech.payroll.dto.response.tams.AttendanceSummaryResponse;
import com.jeevantech.payroll.dto.response.tams.ManualPunchRequestResponse;
import com.jeevantech.payroll.dto.response.tams.ManualPunchSummaryResponse;
import com.jeevantech.payroll.entity.employee.EmpJobDetail;
import com.jeevantech.payroll.entity.employee.EmpMaster;
import com.jeevantech.payroll.entity.master.MasterBranch;
import com.jeevantech.payroll.entity.master.MasterShift;
import com.jeevantech.payroll.entity.tams.EmpAttendDailySummary;
import com.jeevantech.payroll.entity.tams.EmpManualPunchRequest;
import com.jeevantech.payroll.exception.ResourceNotFoundException;
import com.jeevantech.payroll.exception.ValidationException;
import com.jeevantech.payroll.repository.employee.EmpMasterRepository;
import com.jeevantech.payroll.repository.master.MasterShiftRepository;
import com.jeevantech.payroll.repository.tams.EmpAttendDailySummaryRepository;
import com.jeevantech.payroll.repository.tams.EmpManualPunchRequestRepository;
import com.jeevantech.payroll.service.attendance.AttendanceService;
import com.jeevantech.payroll.service.attendance.ManualPunchApprovalService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;

@Slf4j
@Service
@RequiredArgsConstructor
public class ManualPunchApprovalServiceImpl implements ManualPunchApprovalService {

    static final String PENDING = "PENDING";
    static final String APPROVED = "APPROVED";
    static final String REJECTED = "REJECTED";
    static final String CANCELLED = "CANCELLED";

    /** Single sign-off for now; role-based levels are added later on top of current_level. */
    static final int FINAL_LEVEL = 1;

    private final EmpManualPunchRequestRepository requestRepository;
    private final EmpMasterRepository empMasterRepository;
    private final EmpAttendDailySummaryRepository dailySummaryRepository;
    private final MasterShiftRepository shiftRepository;
    private final AttendanceService attendanceService;

    /**
     * Whether the person who raised a request may also approve it. Off by default: an approval
     * the requester grants themselves is no approval. Sites with a single attendance admin can
     * switch it on until approver roles are configured.
     */
    @Value("${manual-punch.allow-self-approval:false}")
    private boolean allowSelfApproval;

    @Override
    @Transactional
    public ManualPunchRequestResponse createRequest(ManualAttendanceRequest request, String requesterEmpNo) {
        // The same rules the entry must pass when it is applied. Refusing a bad entry now is
        // better than an approver approving something that then cannot be recorded.
        String status = attendanceService.validateManualAttendance(request);

        EmpMaster employee = empMasterRepository.findById(request.getEmpNo())
                .orElseThrow(() -> new ResourceNotFoundException("Employee", "empNo", request.getEmpNo()));
        MasterBranch branch = attendanceService.resolveManualEntryBranch(request, employee);

        MasterShift shift = null;
        if (request.getShiftId() != null) {
            shift = shiftRepository.findById(request.getShiftId())
                    .orElseThrow(() -> new ResourceNotFoundException("Shift", "shiftId", request.getShiftId()));
        }

        if (requestRepository.existsByEmployee_EmpNoAndAttendDateAndStatus(
                request.getEmpNo(), request.getAttendDate(), PENDING)) {
            throw new ValidationException(String.format(
                    "A manual punch request for %s on %s is already awaiting approval. "
                            + "Approve, reject or cancel it before raising another.",
                    request.getEmpNo(), request.getAttendDate()));
        }

        EmpManualPunchRequest.EmpManualPunchRequestBuilder builder = EmpManualPunchRequest.builder()
                .employee(employee)
                .attendDate(request.getAttendDate())
                .branchId(branch.getBranchId())
                .shift(shift)
                .proposedStatus(status)
                .inTime(request.getInTime())
                .outTime(request.getOutTime())
                .overtimeMins(request.getOvertimeMins())
                .permissionMins(request.getPermissionMins())
                .onDutyMins(request.getOnDutyMins())
                .remarks(request.getRemarks())
                .status(PENDING)
                .currentLevel(1)
                .requestedByEmpNo(requesterEmpNo)
                .requestedAt(LocalDateTime.now());

        // Snapshot the day as it stands, so the approver sees what the entry will replace.
        dailySummaryRepository.findByEmployeeEmpNoAndAttendDate(request.getEmpNo(), request.getAttendDate())
                .ifPresent(day -> snapshot(builder, day));

        EmpManualPunchRequest saved = requestRepository.save(builder.build());
        log.info("Manual punch request {} raised for emp={} on {} ({}) by {}",
                saved.getId(), request.getEmpNo(), request.getAttendDate(), status, requesterEmpNo);
        return mapToResponse(saved);
    }

    private void snapshot(EmpManualPunchRequest.EmpManualPunchRequestBuilder builder, EmpAttendDailySummary day) {
        builder.currentStatus(day.getStatus())
                .currentFirstIn(day.getFirstInTime())
                .currentLastOut(day.getLastOutTime())
                .currentWorkHours(day.getTotalWorkHours())
                .currentPunchCount(day.getPunches() != null ? day.getPunches().size() : 0)
                .currentIsManualOverride(day.getIsManualOverride());
    }

    @Override
    @Transactional
    public ManualPunchRequestResponse processAction(Long id, ManualPunchActionDTO action, String actorEmpNo) {
        String verb = action.getAction() != null ? action.getAction().trim().toUpperCase() : "";
        if (!"APPROVE".equals(verb) && !"REJECT".equals(verb)) {
            throw new ValidationException("Action must be APPROVE or REJECT");
        }

        EmpManualPunchRequest req = requestRepository.findByIdForUpdate(id)
                .orElseThrow(() -> new ResourceNotFoundException("ManualPunchRequest", "id", id));

        if (!PENDING.equals(req.getStatus())) {
            throw new ValidationException("This manual punch request has already been "
                    + req.getStatus().toLowerCase() + ". Reload the list to see its current state.");
        }

        int currentLevel = req.getCurrentLevel() != null ? req.getCurrentLevel() : 1;
        if (action.getLevel() != null && action.getLevel() != currentLevel) {
            throw new ValidationException(String.format(
                    "This request is awaiting level %d. You tried to act at level %d. Reload the list "
                            + "to see its current stage.", currentLevel, action.getLevel()));
        }

        if (!allowSelfApproval && actorEmpNo != null && actorEmpNo.equals(req.getRequestedByEmpNo())) {
            throw new ValidationException("You raised this manual punch request, so it must be "
                    + "approved or rejected by someone else.");
        }

        LocalDateTime now = LocalDateTime.now();

        if ("REJECT".equals(verb)) {
            if (action.getRejectionReason() == null || action.getRejectionReason().isBlank()) {
                throw new ValidationException("Rejection reason is mandatory when rejecting a manual punch request");
            }
            req.setStatus(REJECTED);
            req.setRejectedBy(actorEmpNo);
            req.setRejectedAt(now);
            req.setRejectionReason(action.getRejectionReason().trim());
            req = requestRepository.save(req);
            log.info("Manual punch request {} rejected by {}", id, actorEmpNo);
            return mapToResponse(req);
        }

        req.setApproverEmpNo(actorEmpNo);
        req.setApproverNotes(action.getNotes());
        req.setApprovedAt(now);

        if (currentLevel >= FINAL_LEVEL) {
            // Only now does the entry become attendance. Same path the entry took before approval
            // existed, so the punches, the override and the month roll-up behave exactly as they did.
            // Any failure here rolls the whole action back and the request stays PENDING.
            AttendanceSummaryResponse applied = attendanceService.recordManualAttendance(toManualAttendance(req));
            req.setAppliedSummaryId(applied.getSummaryId());
            req.setStatus(APPROVED);
            log.info("Manual punch request {} approved by {} and applied to summary {}",
                    id, actorEmpNo, applied.getSummaryId());
        } else {
            req.setCurrentLevel(currentLevel + 1);
        }

        req = requestRepository.save(req);
        return mapToResponse(req);
    }

    ManualAttendanceRequest toManualAttendance(EmpManualPunchRequest req) {
        return ManualAttendanceRequest.builder()
                .empNo(req.getEmployee().getEmpNo())
                .attendDate(req.getAttendDate())
                .status(req.getProposedStatus())
                .inTime(req.getInTime())
                .outTime(req.getOutTime())
                .overtimeMins(req.getOvertimeMins())
                .permissionMins(req.getPermissionMins())
                .onDutyMins(req.getOnDutyMins())
                .remarks(req.getRemarks())
                .branchId(req.getBranchId())
                .shiftId(req.getShift() != null ? req.getShift().getShiftId() : null)
                .build();
    }

    @Override
    @Transactional
    public ManualPunchRequestResponse cancelRequest(Long id, String actorEmpNo) {
        EmpManualPunchRequest req = requestRepository.findByIdForUpdate(id)
                .orElseThrow(() -> new ResourceNotFoundException("ManualPunchRequest", "id", id));
        if (!PENDING.equals(req.getStatus())) {
            throw new ValidationException("Only a pending request can be cancelled; this one has already been "
                    + req.getStatus().toLowerCase() + ".");
        }
        if (actorEmpNo == null || !actorEmpNo.equals(req.getRequestedByEmpNo())) {
            throw new ValidationException("Only the person who raised this request can cancel it.");
        }
        req.setStatus(CANCELLED);
        req = requestRepository.save(req);
        log.info("Manual punch request {} cancelled by {}", id, actorEmpNo);
        return mapToResponse(req);
    }

    @Override
    @Transactional(readOnly = true)
    public ManualPunchRequestResponse getById(Long id) {
        EmpManualPunchRequest req = requestRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("ManualPunchRequest", "id", id));
        return mapToResponse(req);
    }

    @Override
    @Transactional(readOnly = true)
    public List<ManualPunchRequestResponse> getForEmployeeAndDate(String empNo, LocalDate attendDate) {
        List<EmpManualPunchRequest> rows =
                requestRepository.findByEmployee_EmpNoAndAttendDateOrderByCreatedDateTimeDesc(empNo, attendDate);
        Map<String, String> names = resolveNames(rows);
        return rows.stream().map(r -> mapToResponse(r, names)).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public Page<ManualPunchRequestResponse> search(String search, String status, String empNo, Integer branchId,
                                                   Integer departmentId, LocalDate fromDate, LocalDate toDate,
                                                   Pageable pageable) {
        Page<EmpManualPunchRequest> page = requestRepository.searchRequests(
                search, status, empNo, branchId, departmentId, fromDate, toDate, pageable);
        // One name lookup for the whole page rather than three per row.
        Map<String, String> names = resolveNames(page.getContent());
        return page.map(r -> mapToResponse(r, names));
    }

    @Override
    @Transactional(readOnly = true)
    public ManualPunchSummaryResponse getSummary() {
        return ManualPunchSummaryResponse.builder()
                .totalRequests(requestRepository.count())
                .pendingApprovals(requestRepository.countByStatus(PENDING))
                .approved(requestRepository.countByStatus(APPROVED))
                .rejected(requestRepository.countByStatus(REJECTED))
                .cancelled(requestRepository.countByStatus(CANCELLED))
                .build();
    }

    /** Employee number to name for every requester and approver on these rows, in one query. */
    private Map<String, String> resolveNames(List<EmpManualPunchRequest> rows) {
        Set<String> empNos = new HashSet<>();
        for (EmpManualPunchRequest r : rows) {
            if (r.getRequestedByEmpNo() != null) empNos.add(r.getRequestedByEmpNo());
            if (r.getApproverEmpNo() != null)    empNos.add(r.getApproverEmpNo());
            if (r.getRejectedBy() != null)       empNos.add(r.getRejectedBy());
        }
        if (empNos.isEmpty()) return Collections.emptyMap();

        Map<String, String> names = new HashMap<>();
        for (Object[] row : empMasterRepository.findEmpNamesByEmpNoIn(empNos)) {
            if (row != null && row.length >= 2 && row[0] != null) {
                names.put((String) row[0], (String) row[1]);
            }
        }
        return names;
    }

    private ManualPunchRequestResponse mapToResponse(EmpManualPunchRequest r) {
        return mapToResponse(r, resolveNames(List.of(r)));
    }

    private ManualPunchRequestResponse mapToResponse(EmpManualPunchRequest r, Map<String, String> names) {
        EmpMaster emp = r.getEmployee();
        EmpJobDetail jd = emp.getJobDetail();
        MasterShift shift = r.getShift();

        return ManualPunchRequestResponse.builder()
                .id(r.getId())
                .empNo(emp.getEmpNo())
                .empName(emp.getEmpName())
                .departmentName(jd != null && jd.getDepartment() != null ? jd.getDepartment().getLookupValue() : null)
                .branchName(jd != null && jd.getBranch() != null ? jd.getBranch().getBranchName() : null)
                .attendDate(r.getAttendDate())
                .branchId(r.getBranchId())
                .shiftId(shift != null ? shift.getShiftId() : null)
                .shiftName(shift != null ? shift.getShiftName() : null)
                .currentStatus(r.getCurrentStatus())
                .currentFirstIn(r.getCurrentFirstIn())
                .currentLastOut(r.getCurrentLastOut())
                .currentWorkHours(r.getCurrentWorkHours())
                .currentPunchCount(r.getCurrentPunchCount())
                .currentIsManualOverride(r.getCurrentIsManualOverride())
                .proposedStatus(r.getProposedStatus())
                .proposedInTime(r.getInTime())
                .proposedOutTime(r.getOutTime())
                .proposedOvertimeMins(r.getOvertimeMins())
                .proposedPermissionMins(r.getPermissionMins())
                .proposedOnDutyMins(r.getOnDutyMins())
                .remarks(r.getRemarks())
                .status(r.getStatus())
                .currentLevel(r.getCurrentLevel())
                .requestedByEmpNo(r.getRequestedByEmpNo())
                .requestedByName(names.get(r.getRequestedByEmpNo()))
                .requestedAt(r.getRequestedAt())
                .approverEmpNo(r.getApproverEmpNo())
                .approverName(names.get(r.getApproverEmpNo()))
                .approverNotes(r.getApproverNotes())
                .approvedAt(r.getApprovedAt())
                .rejectedBy(r.getRejectedBy())
                .rejectedByName(names.get(r.getRejectedBy()))
                .rejectedAt(r.getRejectedAt())
                .rejectionReason(r.getRejectionReason())
                .appliedSummaryId(r.getAppliedSummaryId())
                .build();
    }
}
