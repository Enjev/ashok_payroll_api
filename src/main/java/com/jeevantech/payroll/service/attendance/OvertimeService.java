package com.jeevantech.payroll.service.attendance;

import com.jeevantech.payroll.dto.request.tams.OvertimeApprovalRequest;
import com.jeevantech.payroll.dto.request.tams.OvertimeReportFilterRequest;
import com.jeevantech.payroll.dto.request.tams.OvertimeRequest;
import com.jeevantech.payroll.dto.response.tams.ApproverInfoResponse;
import com.jeevantech.payroll.dto.response.tams.OvertimeResponse;
import com.jeevantech.payroll.entity.auth.AuthUser;
import com.jeevantech.payroll.entity.employee.EmpJobDetail;
import com.jeevantech.payroll.entity.employee.EmpMaster;
import com.jeevantech.payroll.entity.master.MasterBranch;
import com.jeevantech.payroll.entity.tams.EmpAttendDailySummary;
import com.jeevantech.payroll.entity.tams.EmpOvertime;
import com.jeevantech.payroll.exception.ResourceNotFoundException;
import com.jeevantech.payroll.exception.ValidationException;
import com.jeevantech.payroll.repository.auth.AuthUserRepository;
import com.jeevantech.payroll.repository.employee.EmpJobDetailRepository;
import com.jeevantech.payroll.repository.employee.EmpMasterRepository;
import com.jeevantech.payroll.repository.employee.EmpReportingManagerRepository;
import com.jeevantech.payroll.repository.master.MasterBranchRepository;
import com.jeevantech.payroll.repository.tams.EmpAttendDailySummaryRepository;
import com.jeevantech.payroll.repository.tams.EmpOvertimeRepository;
import com.jeevantech.payroll.repository.master.MasterRateMultiplierRepository;
import com.jeevantech.payroll.entity.master.MasterRateMultiplier;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class OvertimeService {

        private final EmpMasterRepository empMasterRepository;
        private final MasterBranchRepository branchRepository;
        private final EmpOvertimeRepository overtimeRepository;
        private final EmpAttendDailySummaryRepository dailySummaryRepository;
        private final EmpJobDetailRepository jobDetailRepository;
        private final EmpReportingManagerRepository reportingManagerRepository;
        private final AuthUserRepository authUserRepository;
        private final MasterRateMultiplierRepository rateMultiplierRepository;

        @Transactional
        public OvertimeResponse createOvertimeRequest(OvertimeRequest request) {
                log.info("Creating overtime request for employee: {} on {}", request.getEmpNo(),
                                request.getOvertimeDate());

                EmpMaster employee = empMasterRepository.findById(request.getEmpNo())
                                .orElseThrow(() -> new ResourceNotFoundException("Employee", "empNo",
                                                request.getEmpNo()));

                String branchCode = request.getBranchCode();
                if (branchCode == null || branchCode.isBlank()) {
                        log.info("Branch code not provided, resolving from employee: {}", request.getEmpNo());
                        EmpJobDetail jobDetail = jobDetailRepository.findByEmployee_EmpNo(request.getEmpNo())
                                        .orElse(null);

                        if (jobDetail != null && jobDetail.getBranch() != null) {
                                branchCode = jobDetail.getBranch().getBranchCode();
                        } else {
                                log.warn("No branch assigned to employee {} in job details. Using fallback branch.",
                                                request.getEmpNo());
                                branchCode = branchRepository.findByBranchCode("MAIN")
                                                .map(MasterBranch::getBranchCode)
                                                .orElseGet(() -> branchRepository.findByIsActiveTrue().stream()
                                                                .findFirst()
                                                                .map(MasterBranch::getBranchCode)
                                                                .orElse(null));
                        }

                        if (branchCode == null) {
                                throw new ValidationException(
                                                "No active branch found in the system. Please configure a branch first.");
                        }
                        log.info("Resolved branch code: {} for employee: {}", branchCode, request.getEmpNo());
                }

                final String finalBranchCode = branchCode;
                MasterBranch branch = branchRepository.findByBranchCode(finalBranchCode)
                                .orElseThrow(() -> new ResourceNotFoundException("Branch", "branchCode",
                                                finalBranchCode));

                // Auto-assign approver logic with fallback
                EmpMaster approver = resolveApprover(request.getApproverEmpNo(), request.getEmpNo());
                if (approver != null) {
                        log.info("Assigned approver: {} ({}) for employee: {}", approver.getEmpName(),
                                        approver.getEmpNo(), request.getEmpNo());
                }

                // Calculate OT minutes
                Duration duration = Duration.between(request.getOtStartTime(), request.getOtEndTime());
                int otMinutes = (int) duration.toMinutes();
                if (otMinutes <= 0) {
                        throw new ValidationException("OT end time must be after OT start time");
                }

                // Link to daily summary if exists
                EmpAttendDailySummary dailySummary = dailySummaryRepository
                                .findByEmployeeEmpNoAndAttendDate(request.getEmpNo(), request.getOvertimeDate())
                                .orElse(null);

                // Resolve OT Rate Multiplier
                BigDecimal otRateMultiplier = request.getOtRateMultiplier();
                if (otRateMultiplier == null || otRateMultiplier.compareTo(BigDecimal.ONE) == 0) {
                        List<MasterRateMultiplier> otRates = rateMultiplierRepository.findBySalaryCategoryAndStatus("Overtime", 1);
                        if (!otRates.isEmpty() && otRates.get(0).getMultiplier() != null) {
                                try {
                                        String clean = otRates.get(0).getMultiplier().replaceAll("[^0-9.]", "");
                                        otRateMultiplier = new BigDecimal(clean);
                                } catch (NumberFormatException e) {
                                        log.warn("Invalid Overtime multiplier configured globally: {}", otRates.get(0).getMultiplier());
                                        otRateMultiplier = BigDecimal.ONE;
                                }
                        } else {
                                otRateMultiplier = BigDecimal.ONE;
                        }
                }

                EmpOvertime overtime = EmpOvertime.builder()
                                .employee(employee)
                                .branch(branch)
                                .overtimeDate(request.getOvertimeDate())
                                .dailySummary(dailySummary)
                                .otStartTime(request.getOtStartTime())
                                .otEndTime(request.getOtEndTime())
                                .otMinutes(otMinutes)
                                .otRateMultiplier(otRateMultiplier)
                                .approver(approver)
                                .status("PENDING")
                                .reason(request.getComments())
                                .build();

                overtime = overtimeRepository.save(overtime);
                log.info("Overtime request created with ID: {}", overtime.getOvertimeId());
                return mapToOvertimeResponse(overtime);
        }

        @Transactional
        public OvertimeResponse approveOvertime(Long overtimeId, OvertimeApprovalRequest request) {
                log.info("Approving overtime request: {}", overtimeId);

                EmpOvertime overtime = overtimeRepository.findByIdWithDetails(overtimeId)
                                .orElseThrow(() -> new ResourceNotFoundException("Overtime", "overtimeId", overtimeId));

                if (!"PENDING".equals(overtime.getStatus())) {
                        throw new ValidationException("Overtime request is not in PENDING status");
                }

                EmpMaster approver = empMasterRepository.findById(request.getApproverEmpNo())
                                .orElseThrow(() -> new ResourceNotFoundException("Approver", "empNo",
                                                request.getApproverEmpNo()));

                overtime.setApprover(approver);
                overtime.setApprovedAt(LocalDateTime.now());
                overtime.setStatus("APPROVED");
                if (request.getComments() != null && !request.getComments().isBlank()) {
                        overtime.setComments(request.getComments());
                }

                overtime = overtimeRepository.save(overtime);
                return mapToOvertimeResponse(overtime);
        }

        @Transactional
        public OvertimeResponse rejectOvertime(Long overtimeId, OvertimeApprovalRequest request) {
                log.info("Rejecting overtime request: {}", overtimeId);

                EmpOvertime overtime = overtimeRepository.findByIdWithDetails(overtimeId)
                                .orElseThrow(() -> new ResourceNotFoundException("Overtime", "overtimeId", overtimeId));

                if (!"PENDING".equals(overtime.getStatus())) {
                        throw new ValidationException("Overtime request is not in PENDING status");
                }

                EmpMaster approver = empMasterRepository.findById(request.getApproverEmpNo())
                                .orElseThrow(() -> new ResourceNotFoundException("Approver", "empNo",
                                                request.getApproverEmpNo()));

                overtime.setApprover(approver);
                overtime.setApprovedAt(LocalDateTime.now());
                overtime.setStatus("REJECTED");
                if (request.getComments() != null && !request.getComments().isBlank()) {
                        overtime.setComments(request.getComments());
                }

                overtime = overtimeRepository.save(overtime);
                return mapToOvertimeResponse(overtime);
        }

        @Transactional(readOnly = true)
        public List<OvertimeResponse> getOvertimeByEmployee(String empNo) {
                return overtimeRepository.findByEmployeeEmpNoOrderByOvertimeDateDesc(empNo).stream()
                                .map(this::mapToOvertimeResponse)
                                .collect(Collectors.toList());
        }

        @Transactional(readOnly = true)
        public List<OvertimeResponse> getOvertimeByDateRange(String empNo, LocalDate startDate, LocalDate endDate) {
                return overtimeRepository.findByEmployeeAndDateRange(empNo, startDate, endDate).stream()
                                .map(this::mapToOvertimeResponse)
                                .collect(Collectors.toList());
        }

        @Transactional(readOnly = true)
        public List<OvertimeResponse> getPendingApprovals(String approverEmpNo) {
                return overtimeRepository.findPendingByApprover(approverEmpNo).stream()
                                .map(this::mapToOvertimeResponse)
                                .collect(Collectors.toList());
        }

        @Transactional(readOnly = true)
        public List<OvertimeResponse> getAllApprovals(String approverEmpNo) {
                return overtimeRepository.findAllByApprover(approverEmpNo).stream()
                                .map(this::mapToOvertimeResponse)
                                .collect(Collectors.toList());
        }

        @Transactional(readOnly = true)
        public OvertimeResponse getOvertimeById(Long overtimeId) {
                EmpOvertime overtime = overtimeRepository.findByIdWithDetails(overtimeId)
                                .orElseThrow(() -> new ResourceNotFoundException("Overtime", "overtimeId", overtimeId));
                return mapToOvertimeResponse(overtime);
        }

        @Transactional(readOnly = true)
        public Integer getTotalApprovedOvertimeMinutes(String empNo, LocalDate startDate, LocalDate endDate) {
                Integer total = overtimeRepository.sumApprovedOvertimeMinutes(empNo, startDate, endDate);
                return total != null ? total : 0;
        }

        /**
         * Get approver information for an employee to pre-fill overtime form.
         * Returns the reporting manager details from job details.
         */
        @Transactional(readOnly = true)
        public ApproverInfoResponse getApproverInfo(String empNo) {
                log.debug("Fetching approver info for employee: {}", empNo);

                // Verify employee exists
                empMasterRepository.findById(empNo)
                                .orElseThrow(() -> {
                                        log.error("Employee not found with empNo: {}", empNo);
                                        return new ResourceNotFoundException("Employee", "empNo", empNo);
                                });

                // Single optimized JOIN query - all managers + designations in one shot
                List<ApproverInfoResponse.Projection> projections = reportingManagerRepository.findApproversForEmployee(empNo);

                if (projections.isEmpty()) {
                        log.warn("No reporting manager found for employee: {}", empNo);
                        return ApproverInfoResponse.builder()
                                        .approverFound(false)
                                        .message("No reporting manager configured for this employee")
                                        .build();
                }

                // Map projections directly to DTO - no N+1 queries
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

        /**
         * Resolves the approver for an overtime request.
         * Priority: 1) Explicit approver from request, 2) Reporting officer, 3)
         * HR_ADMIN fallback
         */
        private EmpMaster resolveApprover(String explicitApproverEmpNo, String employeeEmpNo) {
                // 1. If approver is explicitly provided, use it (employee override)
                if (explicitApproverEmpNo != null && !explicitApproverEmpNo.isBlank()) {
                        return empMasterRepository.findById(explicitApproverEmpNo)
                                        .orElseThrow(() -> new ResourceNotFoundException("Approver", "empNo",
                                                        explicitApproverEmpNo));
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
                        log.info("Assigned HR_ADMIN fallback: {} ({}) for employee: {}", hrAdmin.getEmpName(),
                                        hrAdmin.getEmpNo(), employeeEmpNo);
                        return hrAdmin;
                }

                log.warn("No HR_ADMIN found for fallback. Overtime request will have no assigned approver.");
                return null;
        }

        @Transactional
        public OvertimeResponse withdrawOvertime(Long overtimeId, String empNo) {
                log.info("Withdrawing overtime request: {} by employee: {}", overtimeId, empNo);

                EmpOvertime overtime = overtimeRepository.findByIdWithDetails(overtimeId)
                                .orElseThrow(() -> new ResourceNotFoundException("Overtime", "overtimeId", overtimeId));

                // Verify the employee is the one who raised the request
                if (!overtime.getEmployee().getEmpNo().equals(empNo)) {
                        throw new ValidationException("You can only withdraw your own overtime requests");
                }

                // Only PENDING requests can be withdrawn
                if (!"PENDING".equals(overtime.getStatus())) {
                        throw new ValidationException(
                                        "Only PENDING requests can be withdrawn. Current status: "
                                                        + overtime.getStatus());
                }

                // Change status to WITHDRAWN
                overtime.setStatus("WITHDRAWN");
                // Keep original reason, no need to set comments

                overtime = overtimeRepository.save(overtime);
                log.info("Overtime request {} withdrawn successfully", overtimeId);
                return mapToOvertimeResponse(overtime);
        }

        /**
         * Get overtime report with flexible filtering
         * Used by HR/Admin for dashboards and reports
         * Supports pagination and filtering by search, status, department, branch, and date range
         */
        @Transactional(readOnly = true)
        public Page<OvertimeResponse> getOvertimeReport(OvertimeReportFilterRequest filter, Pageable pageable) {
                log.info("Fetching overtime report with filter: {}", filter);
                return overtimeRepository.findByFilters(
                                filter.getSearch(),
                                filter.getStatus(),
                                filter.getDepartmentId(),
                                filter.getBranchId(),
                                filter.getStartDate(),
                                filter.getEndDate(),
                                pageable)
                                .map(this::mapToOvertimeResponse);
        }

        private OvertimeResponse mapToOvertimeResponse(EmpOvertime overtime) {
                String otHoursFormatted = String.format("%d:%02d",
                                overtime.getOtMinutes() / 60, overtime.getOtMinutes() % 60);

                // Extract department information from employee's job details
                Integer departmentId = null;
                String deptName = null;
                if (overtime.getEmployee().getJobDetail() != null && 
                    overtime.getEmployee().getJobDetail().getDepartment() != null) {
                        departmentId = overtime.getEmployee().getJobDetail().getDepartment().getLookupId();
                        deptName = overtime.getEmployee().getJobDetail().getDepartment().getLookupValue();
                }

                return OvertimeResponse.builder()
                                .overtimeId(overtime.getOvertimeId())
                                .empNo(overtime.getEmployee().getEmpNo())
                                .empName(overtime.getEmployee().getEmpName())
                                .branchId(overtime.getBranch().getBranchId())
                                .branchName(overtime.getBranch().getBranchName())
                                .departmentId(departmentId)
                                .deptName(deptName)
                                .overtimeDate(overtime.getOvertimeDate())
                                .otStartTime(overtime.getOtStartTime())
                                .otEndTime(overtime.getOtEndTime())
                                .otMinutes(overtime.getOtMinutes())
                                .otHoursFormatted(otHoursFormatted)
                                .otRateMultiplier(overtime.getOtRateMultiplier())
                                .approverEmpNo(overtime.getApprover() != null ? overtime.getApprover().getEmpNo()
                                                : null)
                                .approverName(overtime.getApprover() != null ? overtime.getApprover().getEmpName()
                                                : null)
                                .approvedAt(overtime.getApprovedAt())
                                .status(overtime.getStatus())
                                .reason(overtime.getReason())
                                .comments(overtime.getComments())
                                .createdDateTime(overtime.getCreatedDateTime())
                                .updatedDateTime(overtime.getUpdatedDateTime())
                                .build();
        }
}
