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
import java.util.List;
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

        // Check for overlapping leaves
        if (leaveRequestRepository.hasOverlappingLeave(
                request.getEmpNo(), request.getFromDate(), request.getToDate(), null)) {
            throw new DuplicateResourceException("LeaveRequest", "dateRange",
                    "Overlapping leave request exists for the specified date range");
        }

        // Calculate number of days
        BigDecimal numberOfDays = calculateLeaveDays(
                request.getFromDate(), request.getToDate(),
                request.getFromDayPortion(), request.getToDayPortion());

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

        if (leaveRequest.getApprover() == null) {
            throw new ValidationException("No approver assigned to this leave request");
        }

        if (!leaveRequest.getApprover().getEmpNo().equals(request.getApproverEmpNo())) {
            throw new ValidationException(
                    "You are not authorized to approve this request. Assigned approver: " +
                            leaveRequest.getApprover().getEmpName() + " (" + leaveRequest.getApprover().getEmpNo()
                            + ")");
        }

        EmpMaster approver = empMasterRepository.findById(request.getApproverEmpNo())
                .orElseThrow(() -> new ResourceNotFoundException("Approver", "empNo", request.getApproverEmpNo()));

        // Update leave request
        leaveRequest.setApprover(approver);
        leaveRequest.setApprovedAt(LocalDateTime.now());
        leaveRequest.setStatus("APPROVED");
        leaveRequest.setApproverComments(request.getApproverRemarks());

        // Finalize balance from Pending to Utilized
        updateLeaveBalance(leaveRequest, "APPROVED");

        leaveRequest = leaveRequestRepository.save(leaveRequest);
        log.info("Leave request {} approved by {}", leaveRequestId, request.getApproverEmpNo());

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

        if (leaveRequest.getApprover() == null) {
            throw new ValidationException("No approver assigned to this leave request");
        }

        if (!leaveRequest.getApprover().getEmpNo().equals(request.getApproverEmpNo())) {
            throw new ValidationException(
                    "You are not authorized to reject this request. Assigned approver: " +
                            leaveRequest.getApprover().getEmpName() + " (" + leaveRequest.getApprover().getEmpNo()
                            + ")");
        }

        EmpMaster approver = empMasterRepository.findById(request.getApproverEmpNo())
                .orElseThrow(() -> new ResourceNotFoundException("Approver", "empNo", request.getApproverEmpNo()));

        leaveRequest.setApprover(approver);
        leaveRequest.setApprovedAt(LocalDateTime.now());
        leaveRequest.setStatus("REJECTED");
        leaveRequest.setApproverComments(request.getApproverRemarks());

        // Re-credit from Pending back to Available
        updateLeaveBalance(leaveRequest, "REJECTED");

        leaveRequest = leaveRequestRepository.save(leaveRequest);
        log.info("Leave request {} rejected by {}", leaveRequestId, request.getApproverEmpNo());

        return mapToResponseDTO(leaveRequest);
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

        leaveRequest.setStatus("CANCELLED");
        
        // Re-credit based on current status (if approved, deduct from utilized; if pending, deduct from pending)
        updateLeaveBalance(leaveRequest, "CANCELLED");
        leaveRequest = leaveRequestRepository.save(leaveRequest);
        log.info("Leave request {} cancelled", leaveRequestId);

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
        return leaveRequestRepository.findPendingByApprover(approverEmpNo)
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
        return leaveRequestRepository.findAllByApproverWithFilters(approverEmpNo, departmentId, startDate, endDate, search, leaveTypeId)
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
            Integer branchId, Pageable pageable) {
        log.info("Fetching leave report with search: {}, status: {}, departmentId: {}, branchId: {}", search, status,
                departmentId, branchId);
        return leaveRequestRepository.findByFilters(null, search, status, departmentId, branchId, null, null, null, null, pageable)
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
     * Calculate the number of leave days based on date range and day portions
     */
    private BigDecimal calculateLeaveDays(LocalDate fromDate, LocalDate toDate,
            String fromDayPortion, String toDayPortion) {
        long daysBetween = ChronoUnit.DAYS.between(fromDate, toDate) + 1;
        BigDecimal total = BigDecimal.valueOf(daysBetween);

        // Single day leave
        if (fromDate.equals(toDate)) {
            if (!"FULL".equals(fromDayPortion)) {
                return new BigDecimal("0.5");
            }
            return BigDecimal.ONE;
        }

        // Multi-day leave - adjust for half days
        if (!"FULL".equals(fromDayPortion)) {
            total = total.subtract(new BigDecimal("0.5"));
        }
        if (!"FULL".equals(toDayPortion)) {
            total = total.subtract(new BigDecimal("0.5"));
        }

        return total;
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
                .approverEmpNo(entity.getApprover() != null ? entity.getApprover().getEmpNo() : null)
                .approverName(entity.getApprover() != null ? entity.getApprover().getEmpName() : null)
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



