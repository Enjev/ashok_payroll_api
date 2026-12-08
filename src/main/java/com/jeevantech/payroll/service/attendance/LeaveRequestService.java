package com.jeevantech.payroll.service.attendance;

import com.jeevantech.payroll.dto.request.tams.LeaveReportFilterRequest;
import com.jeevantech.payroll.dto.request.tams.LeaveApprovalRequest;
import com.jeevantech.payroll.dto.request.tams.LeaveRequestDTO;
import com.jeevantech.payroll.dto.response.tams.LeaveRequestResponseDTO;
import com.jeevantech.payroll.entity.auth.AuthUser;
import com.jeevantech.payroll.entity.employee.EmpJobDetail;
import com.jeevantech.payroll.entity.employee.EmpMaster;
import com.jeevantech.payroll.entity.master.MasterLeaveType;
import com.jeevantech.payroll.entity.tams.EmpLeaveBalance;
import com.jeevantech.payroll.entity.tams.EmpLeaveRequest;
import com.jeevantech.payroll.exception.DuplicateResourceException;
import com.jeevantech.payroll.exception.ResourceNotFoundException;
import com.jeevantech.payroll.exception.ValidationException;
import java.util.Map;
import com.jeevantech.payroll.repository.employee.EmpMasterRepository;
import com.jeevantech.payroll.repository.master.MasterLeaveTypeRepository;
import com.jeevantech.payroll.repository.tams.EmpLeaveBalanceRepository;
import com.jeevantech.payroll.repository.tams.EmpLeaveRequestRepository;
import com.jeevantech.payroll.service.storage.FileStorageService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Service for managing leave requests using the simplified single-table
 * approach.
 * 
 * This service follows market-standard patterns for leave management:
 * - Single leave request per record
 * - Date range based leave (from_date to to_date)
 * - Half-day support via day portions
 * - Automatic leave balance management
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class LeaveRequestService {

    private final EmpLeaveRequestRepository leaveRequestRepository;
    private final EmpMasterRepository empMasterRepository;
    private final MasterLeaveTypeRepository leaveTypeRepository;
    private final EmpLeaveBalanceRepository leaveBalanceRepository;
    private final com.jeevantech.payroll.repository.employee.EmpJobDetailRepository jobDetailRepository;
    private final com.jeevantech.payroll.repository.auth.AuthUserRepository authUserRepository;
    private final AttendanceProcessingService attendanceProcessingService;
    private final FileStorageService fileStorageService;
    /** Refuses leave changes into a month whose attendance is finalized or already in payroll. */
    private final AttendanceLockService attendanceLockService;
    /** Flags the monthly summary stale when an approved leave changes (EL days come from leave requests). */
    private final AttendanceChangeTracker attendanceChangeTracker;
    private final com.jeevantech.payroll.repository.master.MasterHolidayRepository holidayRepository;

    // ==================== Apply Leave ====================

    @Transactional
    public LeaveRequestResponseDTO applyLeave(LeaveRequestDTO request) {
        log.info("Applying leave for employee: {} from {} to {}",
                request.getEmpNo(), request.getFromDate(), request.getToDate());

        // Validate employee
        EmpMaster employee = empMasterRepository.findById(request.getEmpNo())
                .orElseThrow(() -> new ResourceNotFoundException("Employee", "empNo", request.getEmpNo()));

        // Validate leave type
        MasterLeaveType leaveType = leaveTypeRepository.findById(request.getLeaveTypeId())
                .orElseThrow(() -> new ResourceNotFoundException("LeaveType", "leaveTypeId", request.getLeaveTypeId()));

        // Auto-assign approver using 3-tier fallback logic (like Permission module)
        EmpMaster approver = resolveApprover(request.getApproverEmpNo(), request.getEmpNo());
        if (approver != null) {
            log.info("Assigned approver: {} ({}) for employee: {}", approver.getEmpName(), approver.getEmpNo(),
                    request.getEmpNo());
        }

        // Leave into a month that is already finalized or in payroll could never be honoured.
        attendanceLockService.assertEditable(request.getEmpNo(), request.getFromDate(), request.getToDate());

        // Check for overlapping leaves
        if (leaveRequestRepository.hasOverlappingLeave(
                request.getEmpNo(), request.getFromDate(), request.getToDate(), null)) {
            throw new DuplicateResourceException("LeaveRequest", "dateRange",
                    "Overlapping leave request exists for the specified date range");
        }

        // Calculate number of days
        BigDecimal numberOfDays = calculateLeaveDays(request.getEmpNo(),
                request.getFromDate(), request.getToDate(),
                request.getFromDayPortion(), request.getToDayPortion());
        if (numberOfDays.signum() <= 0) {
            throw new ValidationException(NO_WORKING_DAYS_MESSAGE);
        }

        // Validate leave balance
        validateLeaveBalance(employee.getEmpNo(), leaveType, numberOfDays);

        // Validate minimum notice period
        validateNoticePeriod(leaveType, request.getFromDate());

        // Validate maximum consecutive days
        validateMaxConsecutiveDays(leaveType, numberOfDays);

        // Create leave request
        EmpLeaveRequest leaveRequest = EmpLeaveRequest.builder()
                .employee(employee)
                .leaveType(leaveType)
                .fromDate(request.getFromDate())
                .toDate(request.getToDate())
                .fromDayPortion(request.getFromDayPortion())
                .toDayPortion(request.getToDayPortion())
                .numberOfDays(numberOfDays)
                .reason(request.getReason())
                .approver(approver)
                .status("PENDING")
                .alternateContactName(request.getAlternateContactName())
                .attachmentPath(request.getAttachmentPath())
                .build();

        leaveRequest = leaveRequestRepository.save(leaveRequest);
        
        // Move into pending buffer immediately upon application
        updateLeaveBalance(leaveRequest, "APPLIED");
        
        log.info("Leave request created with ID: {}", leaveRequest.getLeaveRequestId());

        return mapToResponseDTO(leaveRequest);
    }

    // ==================== Approve Leave ====================

    @Transactional
    public LeaveRequestResponseDTO approveLeave(Long leaveRequestId, LeaveApprovalRequest request) {
        log.info("Approving leave request: {}", leaveRequestId);

        EmpLeaveRequest leaveRequest = leaveRequestRepository.findByIdWithDetails(leaveRequestId)
                .orElseThrow(() -> new ResourceNotFoundException("LeaveRequest", "leaveRequestId", leaveRequestId));

        if (!"PENDING".equals(leaveRequest.getStatus())) {
            throw new ValidationException("Leave request is not in PENDING status");
        }

        // Support is nobody's assigned approver: the assignment stays and the record says who acted.
        String support = com.jeevantech.payroll.security.SecurityUtils.currentSupportSignature();
        EmpMaster approver = support != null ? leaveRequest.getApprover()
                : assignedApprover(leaveRequest, request, "approve");

        // Approving writes leave onto the attendance for these dates: refuse if that month is locked.
        attendanceLockService.assertEditable(leaveRequest.getEmployee().getEmpNo(),
                leaveRequest.getFromDate(), leaveRequest.getToDate());

        // Update leave request
        leaveRequest.setApprover(approver);
        leaveRequest.setDecidedBySupport(support);
        leaveRequest.setApprovedAt(LocalDateTime.now());
        leaveRequest.setStatus("APPROVED");
        leaveRequest.setApproverComments(request.getApproverRemarks());

        // Finalize balance from Pending to Utilized
        updateLeaveBalance(leaveRequest, "APPROVED");

        leaveRequest = leaveRequestRepository.save(leaveRequest);
        log.info("Leave request {} approved by {}", leaveRequestId,
                support != null ? support : approver.getEmpNo());
        markLeaveMonthsChanged(leaveRequest);

        try {
            attendanceProcessingService.syncApprovedLeaveToAttendance(leaveRequest);
        } catch (Exception ex) {
            log.warn("Attendance sync after leave approval failed: {}", ex.getMessage());
        }

        return mapToResponseDTO(leaveRequest);
    }

    // ==================== Reject Leave ====================

    @Transactional
    public LeaveRequestResponseDTO rejectLeave(Long leaveRequestId, LeaveApprovalRequest request) {
        log.info("Rejecting leave request: {}", leaveRequestId);

        EmpLeaveRequest leaveRequest = leaveRequestRepository.findByIdWithDetails(leaveRequestId)
                .orElseThrow(() -> new ResourceNotFoundException("LeaveRequest", "leaveRequestId", leaveRequestId));

        if (!"PENDING".equals(leaveRequest.getStatus())) {
            throw new ValidationException("Leave request is not in PENDING status");
        }

        // Support is nobody's assigned approver: the assignment stays and the record says who acted.
        String support = com.jeevantech.payroll.security.SecurityUtils.currentSupportSignature();
        EmpMaster approver = support != null ? leaveRequest.getApprover()
                : assignedApprover(leaveRequest, request, "reject");

        leaveRequest.setApprover(approver);
        leaveRequest.setDecidedBySupport(support);
        leaveRequest.setApprovedAt(LocalDateTime.now());
        leaveRequest.setStatus("REJECTED");
        leaveRequest.setApproverComments(request.getApproverRemarks());

        // Re-credit from Pending back to Available
        updateLeaveBalance(leaveRequest, "REJECTED");

        leaveRequest = leaveRequestRepository.save(leaveRequest);
        log.info("Leave request {} rejected by {}", leaveRequestId,
                support != null ? support : approver.getEmpNo());

        return mapToResponseDTO(leaveRequest);
    }

    /** The employee assigned to this request, when that is who is signed in. */
    private EmpMaster assignedApprover(EmpLeaveRequest leaveRequest, LeaveApprovalRequest request, String verb) {
        if (leaveRequest.getApprover() == null) {
            throw new ValidationException("No approver assigned to this leave request");
        }

        String actingEmpNo = com.jeevantech.payroll.security.ActingApprover.empNo(request.getApproverEmpNo());
        if (!leaveRequest.getApprover().getEmpNo().equals(actingEmpNo)) {
            throw new ValidationException(
                    "You are not authorized to " + verb + " this request. Assigned approver: " +
                            leaveRequest.getApprover().getEmpName() + " (" + leaveRequest.getApprover().getEmpNo()
                            + ")");
        }

        return empMasterRepository.findById(actingEmpNo)
                .orElseThrow(() -> new ResourceNotFoundException("Approver", "empNo", actingEmpNo));
    }

    // ==================== Cancel Leave ====================

    @Transactional
    public LeaveRequestResponseDTO cancelLeave(Long leaveRequestId, String loggedInEmpNo) {
        log.info("Cancelling leave request: {} by user: {}", leaveRequestId, loggedInEmpNo);

        EmpLeaveRequest leaveRequest = leaveRequestRepository.findByIdWithDetails(leaveRequestId)
                .orElseThrow(() -> new ResourceNotFoundException("LeaveRequest", "leaveRequestId", leaveRequestId));

        // Validate that the user owns this leave request
        if (!leaveRequest.getEmployee().getEmpNo().equals(loggedInEmpNo)) {
            throw new ValidationException("You can only cancel your own leave requests");
        }

        if ("CANCELLED".equals(leaveRequest.getStatus()) || "REJECTED".equals(leaveRequest.getStatus())) {
            throw new ValidationException("Leave request cannot be cancelled");
        }

        // Cancelling an APPROVED leave takes days back off the attendance: refuse if the month is locked.
        if ("APPROVED".equals(leaveRequest.getStatus())) {
            attendanceLockService.assertEditable(leaveRequest.getEmployee().getEmpNo(),
                    leaveRequest.getFromDate(), leaveRequest.getToDate());
        }
        boolean wasApproved = "APPROVED".equals(leaveRequest.getStatus());

        leaveRequest.setStatus("CANCELLED");
        
        // Re-credit based on current status (if approved, deduct from utilized; if pending, deduct from pending)
        updateLeaveBalance(leaveRequest, "CANCELLED");
        leaveRequest = leaveRequestRepository.save(leaveRequest);
        log.info("Leave request {} cancelled", leaveRequestId);
        if (wasApproved) markLeaveMonthsChanged(leaveRequest);

        return mapToResponseDTO(leaveRequest);
    }

    // ==================== Withdraw Leave ====================

    @Transactional
    public LeaveRequestResponseDTO withdrawLeave(Long leaveRequestId, String empNo) {
        log.info("Withdrawing leave request: {} by employee: {}", leaveRequestId, empNo);

        EmpLeaveRequest leaveRequest = leaveRequestRepository.findByIdWithDetails(leaveRequestId)
                .orElseThrow(() -> new ResourceNotFoundException("LeaveRequest", "leaveRequestId", leaveRequestId));

        // Validate that only the employee who created the request can withdraw it
        if (!leaveRequest.getEmployee().getEmpNo().equals(empNo)) {
            throw new ValidationException("You can only withdraw your own leave requests");
        }

        // Only PENDING requests can be withdrawn
        if (!"PENDING".equals(leaveRequest.getStatus())) {
            throw new ValidationException(
                    "Only PENDING requests can be withdrawn. Current status: " + leaveRequest.getStatus());
        }

        // Change status to WITHDRAWN
        leaveRequest.setStatus("WITHDRAWN");
        leaveRequest.setApproverComments("Withdrawn by employee");

        // Re-credit from Pending back to Available
        updateLeaveBalance(leaveRequest, "WITHDRAWN");

        leaveRequest = leaveRequestRepository.save(leaveRequest);
        log.info("Leave request {} withdrawn successfully", leaveRequestId);

        return mapToResponseDTO(leaveRequest);
    }

    /** An approved leave feeds the month's EL days directly, so each month it touches goes stale. */
    private void markLeaveMonthsChanged(EmpLeaveRequest leave) {
        if (leave.getFromDate() == null) return;
        LocalDate end = leave.getToDate() != null ? leave.getToDate() : leave.getFromDate();
        for (java.time.YearMonth ym = java.time.YearMonth.from(leave.getFromDate());
             !ym.isAfter(java.time.YearMonth.from(end)); ym = ym.plusMonths(1)) {
            attendanceChangeTracker.markChanged(leave.getEmployee().getEmpNo(), ym.getYear(), ym.getMonthValue());
        }
    }

    // ==================== Query Methods ====================

    @Transactional(readOnly = true)
    public LeaveRequestResponseDTO getLeaveRequestById(Long leaveRequestId) {
        EmpLeaveRequest leaveRequest = leaveRequestRepository.findByIdWithDetails(leaveRequestId)
                .orElseThrow(() -> new ResourceNotFoundException("LeaveRequest", "leaveRequestId", leaveRequestId));
        return mapToResponseDTO(leaveRequest);
    }

    @Transactional(readOnly = true)
    public Page<LeaveRequestResponseDTO> getLeaveHistory(
            String empNo, 
            String status, 
            Integer leaveTypeId, 
            String leaveType,
            LocalDate startDate, 
            LocalDate endDate, 
            String search,
            Pageable pageable) {
        log.info("Fetching leave history for employee: {} with filters - status: {}, typeId: {}, typeName: {}, from: {}, to: {}, search: {}",
                empNo, status, leaveTypeId, leaveType, startDate, endDate, search);
        return leaveRequestRepository.findByFilters(empNo, search, status, null, null, startDate, endDate, leaveTypeId, leaveType, pageable)
                .map(this::mapToResponseDTO);
    }

    @Transactional(readOnly = true)
    public Page<LeaveRequestResponseDTO> getLeaveHistoryPaginated(String empNo, Pageable pageable) {
        return leaveRequestRepository.findByFilters(empNo, null, null, null, null, null, null, null, null, pageable)
                .map(this::mapToResponseDTO);
    }

    @Transactional(readOnly = true)
    public List<LeaveRequestResponseDTO> getTeamLeaveHistory(
            String managerEmpNo, 
            String status, 
            Integer leaveTypeId, 
            String leaveType,
            LocalDate startDate, 
            LocalDate endDate, 
            String search) {
        log.info("Fetching team leave history for manager: {} with filters - status: {}, typeId: {}, typeName: {}, from: {}, to: {}, search: {}",
                managerEmpNo, status, leaveTypeId, leaveType, startDate, endDate, search);
        return leaveRequestRepository.findByReportingManagerWithFilters(managerEmpNo, status, leaveTypeId, leaveType, startDate, endDate, search)
                .stream()
                .map(this::mapToResponseDTO)
                .collect(Collectors.toList());
    }

    @Transactional(readOnly = true)
    public List<LeaveRequestResponseDTO> getPendingApprovals(String approverEmpNo) {
        return (com.jeevantech.payroll.security.SecurityUtils.currentSupportSignature() != null
                        ? leaveRequestRepository.findAllPending()
                        : leaveRequestRepository.findPendingByApprover(approverEmpNo))
                .stream()
                .map(this::mapToResponseDTO)
                .collect(Collectors.toList());
    }

    @Transactional(readOnly = true)
    public List<LeaveRequestResponseDTO> getAllApprovals(String approverEmpNo) {
        return leaveRequestRepository.findAllByApprover(approverEmpNo)
                .stream()
                .map(this::mapToResponseDTO)
                .collect(Collectors.toList());
    }

    @Transactional(readOnly = true)
    public List<LeaveRequestResponseDTO> getAllApprovalsFiltered(
            String approverEmpNo,
            Integer departmentId,
            LocalDate startDate,
            LocalDate endDate,
            String search,
            Integer leaveTypeId) {
        String assignedTo = com.jeevantech.payroll.security.SecurityUtils.currentSupportSignature() != null ? null : approverEmpNo;
        return leaveRequestRepository.findAllByApproverWithFilters(assignedTo, departmentId, startDate, endDate, search, leaveTypeId)
                .stream()
                .map(this::mapToResponseDTO)
                .collect(Collectors.toList());
    }

    @Transactional(readOnly = true)
    public List<LeaveRequestResponseDTO> getLeavesByDateRange(String empNo, LocalDate startDate, LocalDate endDate) {
        return leaveRequestRepository.findByEmployeeAndDateRange(empNo, startDate, endDate)
                .stream()
                .map(this::mapToResponseDTO)
                .collect(Collectors.toList());
    }

    @Transactional(readOnly = true)
    public List<LeaveRequestResponseDTO> getUpcomingLeaves(String empNo) {
        return leaveRequestRepository.findUpcomingApprovedLeaves(empNo, LocalDate.now())
                .stream()
                .map(this::mapToResponseDTO)
                .collect(Collectors.toList());
    }

    @Transactional(readOnly = true)
    public Page<LeaveRequestResponseDTO> getAllLeaves(String search, String status, Integer departmentId,
            Integer branchId, LocalDate fromDate, LocalDate toDate, Pageable pageable) {
        log.info("Fetching leave report with search: {}, status: {}, departmentId: {}, branchId: {}, from: {}, to: {}", search, status,
                departmentId, branchId, fromDate, toDate);
        requireValidRange(fromDate, toDate);
        return leaveRequestRepository.findReportByFilters(null, search, status, departmentId, branchId, fromDate, toDate, null, null, pageable)
                .map(this::mapToResponseDTO);
    }

    @Transactional(readOnly = true)
    public Page<LeaveRequestResponseDTO> getLeaveReport(LeaveReportFilterRequest filter, Pageable pageable) {
        log.info("Fetching leave report using POST body filter: {}", filter);
        return leaveRequestRepository.findByFilters(
                null,
                filter.getSearch(),
                filter.getStatus(),
                filter.getDepartmentId(),
                filter.getBranchId(),
                filter.getStartDate(),
                filter.getEndDate(),
                null,
                null,
                pageable)
                .map(this::mapToResponseDTO);
    }


    /** Safety limit for a single leave report export; the response says when it was hit. */
    public static final int REPORT_EXPORT_LIMIT = 20000;
    private static final int REPORT_CHUNK = 500;

    private static void requireValidRange(LocalDate fromDate, LocalDate toDate) {
        if (fromDate != null && toDate != null && fromDate.isAfter(toDate)) {
            throw new ValidationException("From date must not be after to date");
        }
    }

    /** Totals over ALL rows matching the report filters (same filters as the list), so tiles never depend on the loaded page. */
    @Transactional(readOnly = true)
    public com.jeevantech.payroll.dto.response.tams.LeaveReportSummaryResponse getLeaveReportSummary(
            String search, String status, Integer departmentId, Integer branchId,
            LocalDate fromDate, LocalDate toDate) {
        requireValidRange(fromDate, toDate);
        LocalDate today = LocalDate.now();
        long total = 0, pending = 0, approved = 0, rejected = 0, onLeaveToday = 0;
        Map<String, Long> byStatus = new java.util.TreeMap<>();
        Map<String, Long> byLeaveType = new java.util.TreeMap<>();
        Map<String, Long> byDepartment = new java.util.TreeMap<>();
        int pageNo = 0;
        Page<EmpLeaveRequest> chunk;
        do {
            chunk = leaveRequestRepository.findReportByFilters(null, search, status, departmentId, branchId,
                    fromDate, toDate, null, null, org.springframework.data.domain.PageRequest.of(pageNo++, REPORT_CHUNK));
            for (EmpLeaveRequest lr : chunk.getContent()) {
                total++;
                String st = lr.getStatus() == null ? "" : lr.getStatus().toString().toUpperCase();
                byStatus.merge(st.isEmpty() ? "UNKNOWN" : st, 1L, Long::sum);
                if (lr.getLeaveType() != null && lr.getLeaveType().getLeaveName() != null) {
                    byLeaveType.merge(lr.getLeaveType().getLeaveName(), 1L, Long::sum);
                }
                if (lr.getEmployee() != null && lr.getEmployee().getJobDetail() != null
                        && lr.getEmployee().getJobDetail().getDepartment() != null
                        && lr.getEmployee().getJobDetail().getDepartment().getLookupValue() != null) {
                    byDepartment.merge(lr.getEmployee().getJobDetail().getDepartment().getLookupValue(), 1L, Long::sum);
                }
                switch (st) {
                    case "PENDING" -> pending++;
                    case "APPROVED" -> {
                        approved++;
                        if (lr.getFromDate() != null && lr.getToDate() != null
                                && !today.isBefore(lr.getFromDate()) && !today.isAfter(lr.getToDate())) {
                            onLeaveToday++;
                        }
                    }
                    case "REJECTED" -> rejected++;
                    default -> { }
                }
            }
        } while (chunk.hasNext());
        return com.jeevantech.payroll.dto.response.tams.LeaveReportSummaryResponse.builder()
                .total(total).pending(pending).approved(approved).rejected(rejected).onLeaveToday(onLeaveToday)
                .byStatus(byStatus).byLeaveType(byLeaveType).byDepartment(byDepartment)
                .build();
    }

    /** Every row matching the report filters, read in chunks, bounded by {@link #REPORT_EXPORT_LIMIT}. */
    @Transactional(readOnly = true)
    public com.jeevantech.payroll.dto.response.tams.LeaveReportExportResponse exportLeaveReport(
            String search, String status, Integer departmentId, Integer branchId,
            LocalDate fromDate, LocalDate toDate) {
        requireValidRange(fromDate, toDate);
        List<LeaveRequestResponseDTO> all = new java.util.ArrayList<>();
        long totalElements = 0;
        int pageNo = 0;
        while (all.size() < REPORT_EXPORT_LIMIT) {
            Page<EmpLeaveRequest> chunk = leaveRequestRepository.findReportByFilters(null, search, status, departmentId,
                    branchId, fromDate, toDate, null, null,
                    org.springframework.data.domain.PageRequest.of(pageNo, REPORT_CHUNK));
            totalElements = chunk.getTotalElements();
            for (EmpLeaveRequest lr : chunk.getContent()) {
                if (all.size() >= REPORT_EXPORT_LIMIT) {
                    break;
                }
                all.add(mapToResponseDTO(lr));
            }
            if (!chunk.hasNext()) {
                break;
            }
            pageNo++;
        }
        return com.jeevantech.payroll.dto.response.tams.LeaveReportExportResponse.builder()
                .rows(all).totalElements(totalElements).truncated(totalElements > all.size())
                .limit(REPORT_EXPORT_LIMIT).build();
    }

    @Transactional(readOnly = true)
    public boolean isEmployeeOnLeave(String empNo, LocalDate date) {
        return leaveRequestRepository.findApprovedLeaveOnDate(empNo, date).isPresent();
    }

    // ==================== Helper Methods ====================

    /**
     * Resolves the approver for a leave request.
     * Priority: 1) Explicit approver from request, 2) Reporting officer, 3) HR_ADMIN fallback
     */
    private EmpMaster resolveApprover(String explicitApproverEmpNo, String employeeEmpNo) {
        // 1. If approver is explicitly provided, use it (employee override)
        if (explicitApproverEmpNo != null && !explicitApproverEmpNo.isBlank()) {
            return empMasterRepository.findById(explicitApproverEmpNo)
                    .orElseThrow(() -> new ResourceNotFoundException("Approver", "empNo", explicitApproverEmpNo));
        }

        // 2. Try to fetch reporting officer from employee's job details
        EmpJobDetail job = jobDetailRepository.findByEmployee_EmpNo(employeeEmpNo).orElse(null);
        if (job != null && job.getReportingManagers() != null && !job.getReportingManagers().isEmpty()) {
            EmpMaster leader = job.getReportingManagers().get(0).getManager();
            log.debug("Auto-assigned reporting officer: {} for employee: {}", leader.getEmpNo(), employeeEmpNo);
            return leader;
        }

        // 3. Fallback to HR_ADMIN if no reporting officer is assigned
        log.warn("No reporting officer found for employee: {}. Falling back to HR_ADMIN.", employeeEmpNo);
        List<AuthUser> hrAdmins = authUserRepository.findActiveUsersByRoleCode("HR_ADMIN");
        if (!hrAdmins.isEmpty()) {
            EmpMaster hrAdmin = hrAdmins.get(0).getEmployee();
            log.info("Assigned HR_ADMIN fallback: {} ({}) for employee: {}", hrAdmin.getEmpName(), hrAdmin.getEmpNo(),
                    employeeEmpNo);
            return hrAdmin;
        }

        log.warn("No HR_ADMIN found for fallback. Leave request will have no assigned approver.");
        return null;
    }

    /**
     * Number of leave days to charge for a range: working days only. The employee's week-off day(s)
     * (job detail) and the branch's mandatory public holidays are excluded; restricted (optional)
     * holidays still count because the employee may choose to work them. Half-day portions count 0.5.
     * This one method is used by apply, the balance check and the calculate-days endpoint.
     */
    public BigDecimal calculateLeaveDays(String empNo, LocalDate fromDate, LocalDate toDate,
            String fromDayPortion, String toDayPortion) {
        if (fromDate == null || toDate == null) {
            throw new ValidationException("Please choose the from and to dates.");
        }
        if (toDate.isBefore(fromDate)) {
            throw new ValidationException("The to date cannot be before the from date.");
        }
        EmpJobDetail job = jobDetailRepository.findByEmployee_EmpNo(empNo).orElse(null);
        String weekOff = job != null ? job.getWeekOffDay() : null;
        Set<LocalDate> holidays = new HashSet<>();
        if (job != null && job.getBranch() != null) {
            holidayRepository.findByBranchAndDateRange(job.getBranch().getBranchId(), fromDate, toDate)
                    .stream()
                    .filter(h -> !Boolean.TRUE.equals(h.getIsRestrictedHoliday()))
                    .forEach(h -> holidays.add(h.getHolidayDate()));
        }
        return LeaveDayCounter.count(fromDate, toDate, fromDayPortion, toDayPortion,
                d -> holidays.contains(d) || LeaveDayCounter.isWeekOff(d, weekOff));
    }

    /** Result for the apply screen: the server's day count plus a message when nothing would be charged. */
    public LeaveDaysResponse previewLeaveDays(String empNo, LocalDate fromDate, LocalDate toDate,
            String fromDayPortion, String toDayPortion) {
        BigDecimal days = calculateLeaveDays(empNo, fromDate, toDate,
                fromDayPortion == null ? "FULL" : fromDayPortion, toDayPortion == null ? "FULL" : toDayPortion);
        long calendarDays = ChronoUnit.DAYS.between(fromDate, toDate) + 1;
        return new LeaveDaysResponse(days, calendarDays,
                days.signum() == 0 ? NO_WORKING_DAYS_MESSAGE : null);
    }

    public static final String NO_WORKING_DAYS_MESSAGE =
            "The selected dates have no working days (all are week-offs or public holidays), so no leave is needed.";

    public record LeaveDaysResponse(BigDecimal numberOfDays, long calendarDays, String message) {
    }

    /**
     * Validate if employee has sufficient leave balance
     */
    private void validateLeaveBalance(String empNo, MasterLeaveType leaveType, BigDecimal requestedDays) {
        String financialYear = getFinancialYear(LocalDate.now());

        EmpLeaveBalance balance = leaveBalanceRepository
                .findByEmployeeEmpNoAndLeaveTypeLeaveTypeIdAndFinancialYear(
                        empNo, leaveType.getLeaveTypeId(), financialYear)
                .orElse(null);

        if (balance == null) {
            log.warn("No leave balance found for employee {} and leave type {}", empNo, leaveType.getLeaveCode());
            // Allow if no balance record exists (might be new employee)
            return;
        }

        BigDecimal availableBalance = balance.getAvailableBalance();
        if (requestedDays.compareTo(availableBalance) > 0) {
            throw new ValidationException(String.format(
                    "Insufficient leave balance. Available: %.1f days, Requested: %.1f days",
                    availableBalance.doubleValue(), requestedDays.doubleValue()));
        }
    }

    /**
     * Validate minimum notice period for leave application
     */
    private void validateNoticePeriod(MasterLeaveType leaveType, LocalDate fromDate) {
        if (leaveType.getMinDaysNotice() != null && leaveType.getMinDaysNotice() > 0) {
            long daysNotice = ChronoUnit.DAYS.between(LocalDate.now(), fromDate);
            if (daysNotice < leaveType.getMinDaysNotice()) {
                throw new ValidationException(String.format(
                        "%s requires at least %d days advance notice",
                        leaveType.getLeaveName(), leaveType.getMinDaysNotice()));
            }
        }
    }

    /**
     * Validate maximum consecutive days for leave type
     */
    private void validateMaxConsecutiveDays(MasterLeaveType leaveType, BigDecimal requestedDays) {
        if (leaveType.getMaxConsecutiveDays() != null && leaveType.getMaxConsecutiveDays() > 0) {
            if (requestedDays.compareTo(BigDecimal.valueOf(leaveType.getMaxConsecutiveDays())) > 0) {
                throw new ValidationException(String.format(
                        "%s allows maximum %d consecutive days",
                        leaveType.getLeaveName(), leaveType.getMaxConsecutiveDays()));
            }
        }
    }

    /**
     * Update leave balance when leave status changes
     * @param leaveRequest The request record
     * @param action The action being performed: "APPLIED", "APPROVED", "REJECTED", "CANCELLED", "WITHDRAWN"
     */
    private void updateLeaveBalance(EmpLeaveRequest leaveRequest, String action) {
        String financialYear = getFinancialYear(leaveRequest.getFromDate());

        EmpLeaveBalance balance = leaveBalanceRepository
                .findByEmployeeEmpNoAndLeaveTypeLeaveTypeIdAndFinancialYear(
                        leaveRequest.getEmployee().getEmpNo(),
                        leaveRequest.getLeaveType().getLeaveTypeId(),
                        financialYear)
                .orElse(null);

        if (balance != null) {
            BigDecimal days = leaveRequest.getNumberOfDays();
            
            switch (action) {
                case "APPLIED":
                    // Initial application: Move into pending (Total Available decreases visually)
                    balance.setPendingCount(balance.getPendingCount().add(days));
                    break;
                    
                case "APPROVED":
                    // Move from Pending into Utilized
                    balance.setPendingCount(balance.getPendingCount().subtract(days));
                    balance.setUtilizedCount(balance.getUtilizedCount().add(days));
                    break;
                    
                case "REJECTED":
                case "WITHDRAWN":
                    // Remove from Pending (Total Available increases visually)
                    balance.setPendingCount(balance.getPendingCount().subtract(days));
                    break;
                    
                case "CANCELLED":
                    // If it was already approved, it's in Utilized. If it was pending, it's in Pending.
                    // (Note: Usually Cancel applies to Approved, Withdraw to Pending)
                    if ("APPROVED".equals(leaveRequest.getStatus())) {
                        balance.setUtilizedCount(balance.getUtilizedCount().subtract(days));
                    } else {
                        balance.setPendingCount(balance.getPendingCount().subtract(days));
                    }
                    break;
            }
            
            balance.setClosingBalance(balance.getAvailableBalance());
            leaveBalanceRepository.save(balance);
            log.info("Leave balance updated for {} - Action: {}, Days: {}",
                    leaveRequest.getEmployee().getEmpNo(), action, days);
        }
    }

    /**
     * Get financial year string (e.g., "2024-25") for a given date
     */
    private String getFinancialYear(LocalDate date) {
        int year = date.getYear();
        int month = date.getMonthValue();
        if (month >= 4) {
            return year + "-" + String.format("%02d", (year + 1) % 100);
        } else {
            return (year - 1) + "-" + String.format("%02d", year % 100);
        }
    }

    /**
     * Map entity to response DTO
     */
    private LeaveRequestResponseDTO mapToResponseDTO(EmpLeaveRequest entity) {
        return LeaveRequestResponseDTO.builder()
                .leaveRequestId(entity.getLeaveRequestId())
                .empNo(entity.getEmployee().getEmpNo())
                .empName(entity.getEmployee().getEmpName())
                .deptName(entity.getEmployee().getJobDetail() != null
                        && entity.getEmployee().getJobDetail().getDepartment() != null
                                ? entity.getEmployee().getJobDetail().getDepartment().getLookupValue()
                                : null)
                .departmentId(entity.getEmployee().getJobDetail() != null && entity.getEmployee().getJobDetail().getDepartment() != null ? entity.getEmployee().getJobDetail().getDepartment().getLookupId() : null)
                .branchId(entity.getEmployee().getJobDetail() != null && entity.getEmployee().getJobDetail().getBranch() != null ? entity.getEmployee().getJobDetail().getBranch().getBranchId() : null)
                .divisionId(entity.getEmployee().getJobDetail() != null && entity.getEmployee().getJobDetail().getDivision() != null ? entity.getEmployee().getJobDetail().getDivision().getLookupId() : null)
                .designationId(entity.getEmployee().getJobDetail() != null && entity.getEmployee().getJobDetail().getDesignation() != null ? entity.getEmployee().getJobDetail().getDesignation().getLookupId() : null)
                .salaryCategoryId(entity.getEmployee().getJobDetail() != null && entity.getEmployee().getJobDetail().getSalaryCategory() != null ? entity.getEmployee().getJobDetail().getSalaryCategory().getId() : null)
                .gender(entity.getEmployee().getGender())
                .accommodationId(entity.getEmployee().getJobDetail() != null && entity.getEmployee().getJobDetail().getAccommodation() != null ? entity.getEmployee().getJobDetail().getAccommodation().getLookupId() : null)
                .leaveTypeId(entity.getLeaveType().getLeaveTypeId())
                .leaveCode(entity.getLeaveType().getLeaveCode())
                .leaveName(entity.getLeaveType().getLeaveName())
                .fromDate(entity.getFromDate())
                .toDate(entity.getToDate())
                .fromDayPortion(entity.getFromDayPortion())
                .toDayPortion(entity.getToDayPortion())
                .numberOfDays(entity.getNumberOfDays())
                .reason(entity.getReason())
                .approverEmpNo(entity.getDecidedBySupport() == null && entity.getApprover() != null
                        ? entity.getApprover().getEmpNo() : null)
                .approverName(entity.getDecidedBySupport() != null ? entity.getDecidedBySupport()
                        : entity.getApprover() != null ? entity.getApprover().getEmpName() : null)
                .approvedAt(entity.getApprovedAt())
                .status(entity.getStatus())
                .approverComments(entity.getApproverComments())
                .alternateContactName(entity.getAlternateContactName())
                .attachmentPath(fileStorageService.toPresignedUrl(entity.getAttachmentPath()))
                .createdBy(entity.getCreatedBy())
                .createdDateTime(entity.getCreatedDateTime())
                .updatedBy(entity.getUpdatedBy())
                .updatedDateTime(entity.getUpdatedDateTime())
                .build();
    }
}



