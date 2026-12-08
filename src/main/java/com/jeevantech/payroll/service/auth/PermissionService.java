package com.jeevantech.payroll.service.auth;
import com.jeevantech.payroll.service.attendance.AttendanceService;

import com.jeevantech.payroll.dto.request.tams.PermissionApprovalRequest;
import com.jeevantech.payroll.dto.request.tams.PermissionReportFilterRequest;
import com.jeevantech.payroll.dto.request.tams.PermissionRequest;
import com.jeevantech.payroll.dto.response.tams.ApproverInfoResponse;
import com.jeevantech.payroll.dto.response.tams.PermissionResponse;
import com.jeevantech.payroll.entity.auth.AuthUser;
import com.jeevantech.payroll.entity.employee.EmpJobDetail;
import com.jeevantech.payroll.entity.employee.EmpMaster;
import com.jeevantech.payroll.entity.tams.EmpPermission;
import com.jeevantech.payroll.exception.ResourceNotFoundException;
import com.jeevantech.payroll.exception.ValidationException;
import com.jeevantech.payroll.repository.auth.AuthUserRepository;
import com.jeevantech.payroll.repository.employee.EmpJobDetailRepository;
import com.jeevantech.payroll.repository.employee.EmpMasterRepository;
import com.jeevantech.payroll.repository.employee.EmpReportingManagerRepository;
import com.jeevantech.payroll.repository.salary.EmpSalaryAssignmentRepository;
import com.jeevantech.payroll.repository.master.MasterPermissionSettingRepository;
import com.jeevantech.payroll.entity.salary.EmpSalaryAssignment;
import com.jeevantech.payroll.entity.master.MasterPermissionSetting;
import com.jeevantech.payroll.repository.tams.EmpPermissionRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class PermissionService {

    /** Permission is capped at two hours a day; mirrors AttendanceService.MAX_PERMISSION_MINS_PER_DAY. */
    public static final int MAX_PERMISSION_MINS_PER_DAY = 120;

    private final EmpMasterRepository empMasterRepository;
    private final EmpPermissionRepository permissionRepository;
    private final EmpJobDetailRepository jobDetailRepository;
    private final EmpReportingManagerRepository reportingManagerRepository;
    private final AuthUserRepository authUserRepository;
    private final AttendanceService attendanceService;
    private final EmpSalaryAssignmentRepository empSalaryAssignmentRepository;
    private final MasterPermissionSettingRepository masterPermissionSettingRepository;

    @Transactional
    public PermissionResponse applyPermission(PermissionRequest request) {
        log.info("Applying {} for employee: {} on {}", request.getReqType(), request.getEmpNo(), request.getReqDate());

        EmpMaster employee = empMasterRepository.findById(request.getEmpNo())
                .orElseThrow(() -> new ResourceNotFoundException("Employee", "empNo", request.getEmpNo()));

        EmpMaster approver = resolveApprover(request.getApproverEmpNo(), request.getEmpNo());
        if (approver != null) {
            log.info("Assigned approver: {} ({}) for employee: {}", approver.getEmpName(), approver.getEmpNo(),
                    request.getEmpNo());
        }

        Duration duration = Duration.between(request.getFromTime(), request.getToTime());
        int durationMins = (int) duration.toMinutes();
        if (durationMins <= 0) {
            throw new ValidationException("To time must be after from time");
        }

        if ("PERMISSION".equals(request.getReqType())) {
            // Per-day ceiling. Only monthly slot and hour limits were enforced, so a single request
            // could sanction most of a shift — and the attendance engine credited every minute of it.
            if (durationMins > MAX_PERMISSION_MINS_PER_DAY) {
                throw new ValidationException("A permission cannot exceed "
                        + (MAX_PERMISSION_MINS_PER_DAY / 60) + " hours in a day. Requested: "
                        + durationMins + " mins.");
            }
            Integer sameDayMins = permissionRepository.sumApprovedAndPendingPermissionMinutesForDate(
                    request.getEmpNo(), request.getReqDate());
            int alreadyOnDay = sameDayMins != null ? sameDayMins : 0;
            if (alreadyOnDay + durationMins > MAX_PERMISSION_MINS_PER_DAY) {
                throw new ValidationException("Permission on " + request.getReqDate() + " would total "
                        + (alreadyOnDay + durationMins) + " mins, over the "
                        + MAX_PERMISSION_MINS_PER_DAY + "-minute daily limit ("
                        + alreadyOnDay + " mins already approved or pending).");
            }

            EmpSalaryAssignment salaryAssignment = empSalaryAssignmentRepository
                    .findFirstByEmployee_EmpNoAndStatusAndEffectiveToIsNull(request.getEmpNo(), "APPROVED")
                    .orElseThrow(() -> new ValidationException("Employee does not have an active approved salary assignment. Cannot apply for permission."));

            if (salaryAssignment.getSalaryCategory() == null) {
                throw new ValidationException("Employee does not have a salary category. Cannot determine permission limits.");
            }

            MasterPermissionSetting setting = masterPermissionSettingRepository
                    .findBySalaryCategoryId(salaryAssignment.getSalaryCategory().getId())
                    .orElseThrow(() -> new ValidationException("Permission settings are not configured for your salary category."));

            if (!Boolean.TRUE.equals(setting.getIsPermissionAllowed())) {
                throw new ValidationException("Permissions are not allowed for your assigned salary category.");
            }

            int year = request.getReqDate().getYear();
            int month = request.getReqDate().getMonthValue();

            // Check slots — null-guard to prevent NPE from Integer auto-unboxing (C3)
            Long slotsTaken = permissionRepository.countApprovedAndPendingPermissionsForMonth(request.getEmpNo(), year, month);
            long totalTakenSlots = slotsTaken != null ? slotsTaken : 0L;
            long maxSlots = setting.getSlots() != null ? setting.getSlots().longValue() : 0L;
            if (totalTakenSlots >= maxSlots) {
                throw new ValidationException("You have reached the maximum allowed permission slots (" + maxSlots + ") for this month.");
            }

            // Check total hours
            Integer minutesTaken = permissionRepository.sumApprovedAndPendingPermissionMinutesForMonth(request.getEmpNo(), year, month);
            int totalTakenMinutes = minutesTaken != null ? minutesTaken : 0;
            int totalAllowedMinutes = setting.getTotalHours() != null ? (setting.getTotalHours() * 60) : 0;

            if (totalTakenMinutes + durationMins > totalAllowedMinutes) {
                int allowedHours = setting.getTotalHours() != null ? setting.getTotalHours() : 0;
                throw new ValidationException(String.format(
                        "Request exceeds allowed permission hours. Allowed: %d hrs. Taken/Pending: %d mins. Requested: %d mins.",
                        allowedHours, totalTakenMinutes, durationMins));
            }
        }

        EmpPermission permission = EmpPermission.builder()
                .employee(employee)
                .reqType(request.getReqType())
                .reqDate(request.getReqDate())
                .fromTime(request.getFromTime())
                .toTime(request.getToTime())
                .durationMins(durationMins)
                .clientName(request.getClientName())
                .clientLocation(request.getClientLocation())
                .alternateEmpName(request.getAlternateEmpName())
                .reason(request.getReason())
                .approver(approver)
                .status("PENDING")
                .build();

        permission = permissionRepository.save(permission);
        log.info("Permission request created with ID: {}", permission.getPermId());
        return mapToPermissionResponse(permission);
    }

    @Transactional
    public PermissionResponse approvePermission(Long permId, PermissionApprovalRequest request) {
        log.info("Approving permission request: {}", permId);

        EmpPermission permission = permissionRepository.findById(permId)
                .orElseThrow(() -> new ResourceNotFoundException("Permission", "permId", permId));

        if (!"PENDING".equals(permission.getStatus())) {
            throw new ValidationException("Permission request is not in PENDING status");
        }

        String support = com.jeevantech.payroll.security.SecurityUtils.currentSupportSignature();
        EmpMaster approver = support != null ? permission.getApprover() : namedApprover(request);

        permission.setApprover(approver);
        permission.setDecidedBySupport(support);
        permission.setApprovedAt(LocalDateTime.now());
        permission.setStatus("APPROVED");
        permission.setComments(request.getComments());

        permission = permissionRepository.save(permission);

        try {
            attendanceService.reprocessDailySummaryIfExists(permission.getEmployee().getEmpNo(), permission.getReqDate());
        } catch (Exception e) {
            log.error("Unexpected error while re-processing attendance for {} on {}: {}",
                permission.getEmployee().getEmpNo(), permission.getReqDate(), e.getMessage());
        }

        return mapToPermissionResponse(permission);
    }

    @Transactional
    public PermissionResponse rejectPermission(Long permId, PermissionApprovalRequest request) {
        log.info("Rejecting permission request: {}", permId);

        EmpPermission permission = permissionRepository.findById(permId)
                .orElseThrow(() -> new ResourceNotFoundException("Permission", "permId", permId));

        if (!"PENDING".equals(permission.getStatus())) {
            throw new ValidationException("Permission request is not in PENDING status");
        }

        String support = com.jeevantech.payroll.security.SecurityUtils.currentSupportSignature();
        EmpMaster approver = support != null ? permission.getApprover() : namedApprover(request);

        permission.setApprover(approver);
        permission.setDecidedBySupport(support);
        permission.setApprovedAt(LocalDateTime.now());
        permission.setStatus("REJECTED");
        permission.setComments(request.getComments());

        permission = permissionRepository.save(permission);
        return mapToPermissionResponse(permission);
    }

    private EmpMaster namedApprover(PermissionApprovalRequest request) {
        if (request.getApproverEmpNo() == null || request.getApproverEmpNo().isBlank()) {
            throw new ValidationException("Approver employee number is required");
        }
        return empMasterRepository.findById(request.getApproverEmpNo())
                .orElseThrow(() -> new ResourceNotFoundException("Approver", "empNo", request.getApproverEmpNo()));
    }

    @Transactional
    public PermissionResponse withdrawPermission(Long permId, String empNo) {
        log.info("Withdrawing permission request: {} by employee: {}", permId, empNo);

        EmpPermission permission = permissionRepository.findById(permId)
                .orElseThrow(() -> new ResourceNotFoundException("Permission", "permId", permId));

        if (!permission.getEmployee().getEmpNo().equals(empNo)) {
            throw new ValidationException("You can only withdraw your own permission requests");
        }

        if (!"PENDING".equals(permission.getStatus())) {
            throw new ValidationException(
                    "Only PENDING requests can be withdrawn. Current status: " + permission.getStatus());
        }

        permission.setStatus("WITHDRAWN");
        permission.setComments("Withdrawn by employee");

        permission = permissionRepository.save(permission);
        log.info("Permission request {} withdrawn successfully", permId);
        return mapToPermissionResponse(permission);
    }

    @Transactional(readOnly = true)
    public List<PermissionResponse> getPermissionHistory(String empNo) {
        return permissionRepository.findByEmployeeEmpNoOrderByReqDateDesc(empNo).stream()
                .map(this::mapToPermissionResponse)
                .collect(Collectors.toList());
    }

    @Transactional(readOnly = true)
    public List<PermissionResponse> getPermissionByDateRange(String empNo, LocalDate startDate, LocalDate endDate) {
        return permissionRepository.findByEmployeeAndDateRange(empNo, startDate, endDate).stream()
                .map(this::mapToPermissionResponse)
                .collect(Collectors.toList());
    }

    @Transactional(readOnly = true)
    public List<PermissionResponse> getPendingApprovals(String approverEmpNo) {
        return (com.jeevantech.payroll.security.SecurityUtils.currentSupportSignature() != null
                        ? permissionRepository.findAllPending()
                        : permissionRepository.findPendingByApprover(approverEmpNo)).stream()
                .map(this::mapToPermissionResponse)
                .collect(Collectors.toList());
    }

    @Transactional(readOnly = true)
    public List<PermissionResponse> getAllApprovals(String approverEmpNo) {
        return (com.jeevantech.payroll.security.SecurityUtils.currentSupportSignature() != null
                        ? permissionRepository.findAllForReview()
                        : permissionRepository.findAllByApprover(approverEmpNo)).stream()
                .map(this::mapToPermissionResponse)
                .collect(Collectors.toList());
    }

    @Transactional(readOnly = true)
    public PermissionResponse getPermissionById(Long permId) {
        EmpPermission permission = permissionRepository.findById(permId)
                .orElseThrow(() -> new ResourceNotFoundException("Permission", "permId", permId));
        return mapToPermissionResponse(permission);
    }

    @Transactional(readOnly = true)
    public Integer getTotalApprovedPermissionMinutes(String empNo, Integer year, Integer month) {
        Integer total = permissionRepository.sumApprovedPermissionMinutesForMonth(empNo, year, month);
        return total != null ? total : 0;
    }

    @Transactional(readOnly = true)
    public Long countApprovedPermissions(String empNo, Integer year, Integer month) {
        return permissionRepository.countApprovedPermissionsForMonth(empNo, year, month);
    }

    @Transactional(readOnly = true)
    public ApproverInfoResponse getApproverInfo(String empNo) {
        log.debug("Fetching approver info for employee: {}", empNo);

        empMasterRepository.findById(empNo)
                .orElseThrow(() -> new ResourceNotFoundException("Employee", "empNo", empNo));

        List<ApproverInfoResponse.Projection> projections = reportingManagerRepository.findApproversForEmployee(empNo);

        if (projections.isEmpty()) {
            log.warn("No reporting manager found for employee: {}", empNo);
            return ApproverInfoResponse.builder()
                    .approverFound(false)
                    .message("No reporting manager configured for this employee")
                    .build();
        }

        List<ApproverInfoResponse.ApproverDetail> approversList = projections.stream()
                .map(p -> ApproverInfoResponse.ApproverDetail.builder()
                        .empNo(p.getManagerEmpNo())
                        .name(p.getManagerName())
                        .designation(p.getDesignation())
                        .build())
                .collect(Collectors.toList());

        ApproverInfoResponse.Projection primary = projections.get(0);
        String allNames = projections.stream().map(ApproverInfoResponse.Projection::getManagerName).collect(Collectors.joining(", "));

        log.info("Found {} approvers for employee: {}", projections.size(), empNo);

        return ApproverInfoResponse.builder()
                .approverEmpNo(primary.getManagerEmpNo())
                .approverName(allNames)
                .approverDesignation(primary.getDesignation())
                .approvers(approversList)
                .approverFound(true)
                .message(projections.size() + " reporting managers found")
                .build();
    }

    private EmpMaster resolveApprover(String explicitApproverEmpNo, String employeeEmpNo) {
        if (explicitApproverEmpNo != null && !explicitApproverEmpNo.isBlank()) {
            return empMasterRepository.findById(explicitApproverEmpNo)
                    .orElseThrow(() -> new ResourceNotFoundException("Approver", "empNo", explicitApproverEmpNo));
        }

        EmpJobDetail job = jobDetailRepository.findByEmployee_EmpNo(employeeEmpNo).orElse(null);
        if (job != null && job.getReportingManagers() != null && !job.getReportingManagers().isEmpty()) {
            EmpMaster leader = job.getReportingManagers().get(0).getManager();
            log.debug("Auto-assigned reporting officer: {} for employee: {}", leader.getEmpNo(), employeeEmpNo);
            return leader;
        }

        log.warn("No reporting officer found for employee: {}. Falling back to HR_ADMIN.", employeeEmpNo);
        List<AuthUser> hrAdmins = authUserRepository.findActiveUsersByRoleCode("HR_ADMIN");
        if (!hrAdmins.isEmpty()) {
            EmpMaster hrAdmin = hrAdmins.get(0).getEmployee();
            log.info("Assigned HR_ADMIN fallback: {} ({}) for employee: {}", hrAdmin.getEmpName(), hrAdmin.getEmpNo(),
                    employeeEmpNo);
            return hrAdmin;
        }

        log.warn("No HR_ADMIN found for fallback. Permission request will have no assigned approver.");
        return null;
    }

    @Transactional(readOnly = true)
    public Page<PermissionResponse> getPermissionReport(PermissionReportFilterRequest filter, Pageable pageable) {
        log.info("Fetching permission report with filter: {}", filter);
        return permissionRepository.findByFilters(
                        filter.getSearch(),
                        filter.getStatus(),
                        filter.getReqType(),
                        filter.getDepartmentId(),
                        filter.getStartDate(),
                        filter.getEndDate(),
                        pageable)
                        .map(this::mapToPermissionResponse);
    }

    private PermissionResponse mapToPermissionResponse(EmpPermission permission) {
        String durationFormatted = String.format("%d:%02d",
                permission.getDurationMins() / 60, permission.getDurationMins() % 60);

        Integer departmentId = null;
        String deptName = null;
        if (permission.getEmployee().getJobDetail() != null &&
            permission.getEmployee().getJobDetail().getDepartment() != null) {
                departmentId = permission.getEmployee().getJobDetail().getDepartment().getLookupId();
                deptName = permission.getEmployee().getJobDetail().getDepartment().getLookupValue();
        }

        return PermissionResponse.builder()
                .permId(permission.getPermId())
                .empNo(permission.getEmployee().getEmpNo())
                .empName(permission.getEmployee().getEmpName())
                .departmentId(departmentId)
                .deptName(deptName)
                .reqType(permission.getReqType())
                .reqDate(permission.getReqDate())
                .fromTime(permission.getFromTime())
                .toTime(permission.getToTime())
                .durationMins(permission.getDurationMins())
                .durationFormatted(durationFormatted)
                .clientName(permission.getClientName())
                .clientLocation(permission.getClientLocation())
                .alternateEmpName(permission.getAlternateEmpName())
                .reason(permission.getReason())
                .approverEmpNo(permission.getDecidedBySupport() == null && permission.getApprover() != null
                        ? permission.getApprover().getEmpNo() : null)
                .approverName(permission.getDecidedBySupport() != null ? permission.getDecidedBySupport()
                        : permission.getApprover() != null ? permission.getApprover().getEmpName() : null)
                .approvedAt(permission.getApprovedAt())
                .status(permission.getStatus())
                .comments(permission.getComments())
                .createdDateTime(permission.getCreatedDateTime())
                .updatedDateTime(permission.getUpdatedDateTime())
                .build();
    }
}

