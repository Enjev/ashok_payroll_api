package com.jeevantech.payroll.service.attendance;

import com.jeevantech.payroll.dto.request.tams.OvertimeApprovalRequest;
import com.jeevantech.payroll.dto.request.tams.OvertimeReportFilterRequest;
import com.jeevantech.payroll.dto.request.tams.OvertimeRequest;
import com.jeevantech.payroll.dto.response.tams.ApproverInfoResponse;
import com.jeevantech.payroll.dto.response.tams.OvertimeReportExportResponse;
import com.jeevantech.payroll.dto.response.tams.OvertimeReportSummaryResponse;
import com.jeevantech.payroll.dto.response.tams.OvertimeDayContextResponse;
import com.jeevantech.payroll.dto.response.tams.OvertimeResponse;
import com.jeevantech.payroll.entity.auth.AuthUser;
import com.jeevantech.payroll.entity.master.MasterShift;
import com.jeevantech.payroll.entity.employee.EmpExitDetail;
import com.jeevantech.payroll.entity.employee.EmpJobDetail;
import com.jeevantech.payroll.entity.employee.EmpMaster;
import com.jeevantech.payroll.entity.master.MasterBranch;
import com.jeevantech.payroll.entity.tams.EmpAttendDailySummary;
import com.jeevantech.payroll.entity.tams.EmpAttendDecideStaging;
import com.jeevantech.payroll.entity.tams.EmpOvertime;
import com.jeevantech.payroll.exception.ResourceNotFoundException;
import com.jeevantech.payroll.exception.ValidationException;
import com.jeevantech.payroll.repository.auth.AuthUserRepository;
import com.jeevantech.payroll.repository.employee.EmpExitDetailRepository;
import com.jeevantech.payroll.repository.employee.EmpJobDetailRepository;
import com.jeevantech.payroll.repository.employee.EmpMasterRepository;
import com.jeevantech.payroll.repository.employee.EmpReportingManagerRepository;
import com.jeevantech.payroll.repository.master.MasterBranchRepository;
import com.jeevantech.payroll.repository.tams.EmpAttendDailySummaryRepository;
import com.jeevantech.payroll.repository.tams.EmpOvertimeRepository;
import com.jeevantech.payroll.repository.tams.EmpShiftRosterRepository;
import com.jeevantech.payroll.repository.master.MasterRateMultiplierRepository;
import com.jeevantech.payroll.entity.master.MasterRateMultiplier;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class OvertimeService {

        /** Same switch as manual punch: a site with one attendance admin may let the raiser approve. */
        @org.springframework.beans.factory.annotation.Value("${manual-punch.allow-self-approval:false}")
        private boolean allowSelfApproval;

        private final EmpMasterRepository empMasterRepository;
        private final MasterBranchRepository branchRepository;
        private final EmpOvertimeRepository overtimeRepository;
        private final EmpAttendDailySummaryRepository dailySummaryRepository;
        private final EmpJobDetailRepository jobDetailRepository;
        private final EmpReportingManagerRepository reportingManagerRepository;
        private final AuthUserRepository authUserRepository;
        private final MasterRateMultiplierRepository rateMultiplierRepository;
        private final EmpShiftRosterRepository shiftRosterRepository;
        private final OvertimeEligibilityPolicy overtimeEligibility;
        private final AttendanceLockService attendanceLockService;
        private final EmpExitDetailRepository exitDetailRepository;

        @Transactional
        public OvertimeResponse createOvertimeRequest(OvertimeRequest request) {
                log.info("Creating overtime request for employee: {} on {}", request.getEmpNo(),
                                request.getOvertimeDate());

                // A day whose attendance is finalized (or in a payroll run) can never have overtime approved, so
                // refuse the request now with the reason instead of leaving a request that blocks the month.
                attendanceLockService.assertEditable(request.getEmpNo(), request.getOvertimeDate());

                EmpMaster employee = empMasterRepository.findById(request.getEmpNo())
                                .orElseThrow(() -> new ResourceNotFoundException("Employee", "empNo",
                                                request.getEmpNo()));

                // Same rule as punches: only an Active employee can have time added.
                if (!"ACTIVE".equalsIgnoreCase(employee.getStatus())) {
                        throw new ValidationException("Overtime cannot be added: employee [" + request.getEmpNo()
                                        + "] is not active (status: " + employee.getStatus() + ")");
                }
                // Still Active while serving notice: nothing may be dated after they leave.
                assertNotAfterLastWorkingDay(request.getEmpNo(), request.getOvertimeDate());

                // Link to daily summary if exists
                EmpAttendDailySummary dailySummary = dailySummaryRepository
                                .findByEmployeeEmpNoAndAttendDate(request.getEmpNo(), request.getOvertimeDate())
                                .orElse(null);

                assertEarnsOvertime(request.getEmpNo(), request.getOvertimeDate(),
                                dailySummary != null ? dailySummary.getStatus() : null);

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
                if (otMinutes < 0) otMinutes += 24 * 60;
                if (otMinutes <= 0 || otMinutes >= 24 * 60) {
                        throw new ValidationException("OT duration must be between 1 minute and 24 hours");
                }

                assertNoOverlap(request.getEmpNo(), request.getOvertimeDate(),
                                request.getOtStartTime(), request.getOtEndTime());
                assertOutsideRecordedHours(dailySummary, request.getOtStartTime(), request.getOtEndTime());

                // Resolve OT Rate Multiplier
                BigDecimal otRateMultiplier = request.getOtRateMultiplier();
                if (otRateMultiplier == null || otRateMultiplier.compareTo(BigDecimal.ONE) == 0) {
                        otRateMultiplier = resolveDefaultOtMultiplier(employee);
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
                                .source(EmpOvertime.SOURCE_EMPLOYEE_REQUEST)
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

                attendanceLockService.assertEditable(overtime.getEmployee().getEmpNo(), overtime.getOvertimeDate());

                // A request raised before the category rule, or before the category was changed, must
                // not be approvable into pay. Rejecting it stays possible.
                String empNo = overtime.getEmployee().getEmpNo();
                // The resignation may have been approved after the request was raised.
                assertNotAfterLastWorkingDay(empNo, overtime.getOvertimeDate());
                assertEarnsOvertime(empNo, overtime.getOvertimeDate(), dailySummaryRepository
                                .findByEmployeeEmpNoAndAttendDate(empNo, overtime.getOvertimeDate())
                                .map(EmpAttendDailySummary::getStatus)
                                .orElse(null));

                EmpMaster approver = resolveActingApprover(request, overtime);

                overtime.setApprover(approver);
                overtime.setDecidedBySupport(com.jeevantech.payroll.security.SecurityUtils.currentSupportSignature());
                overtime.setApprovedAt(LocalDateTime.now());
                overtime.setStatus("APPROVED");
                if (request.getComments() != null && !request.getComments().isBlank()) {
                        overtime.setComments(request.getComments());
                }

                overtime = overtimeRepository.save(overtime);

                // This approval is what makes correction-sourced OT payable: the payout engine
                // reads emp_attend_daily_summary.overtime_mins, and the correction deliberately
                // left it at zero when it raised the request.
                applyCorrectionOtToSummary(overtime, overtime.getOtMinutes());
                adjustManualOtOnSummary(overtime, overtime.getOtMinutes() != null ? overtime.getOtMinutes() : 0);

                return mapToOvertimeResponse(overtime);
        }


        /**
         * Who is approving. A login that belongs to an employee can only act as that employee, so the
         * approver cannot be named in the request body to stand in for someone else. A login with no
         * employee record (an admin account) must name the approver. Nobody may approve or reject
         * overtime raised for themselves or raised by their own login.
         */
        private EmpMaster resolveActingApprover(OvertimeApprovalRequest request, EmpOvertime overtime) {
                // Support never stands in as an employee: the assigned approver stays as it was.
                if (com.jeevantech.payroll.security.SecurityUtils.currentSupportSignature() != null) {
                        assertNotRaisedByCaller(overtime);
                        return overtime.getApprover();
                }
                String actorEmpNo = com.jeevantech.payroll.security.SecurityUtils.currentEmpNo().orElse(null);
                String named = request.getApproverEmpNo() == null || request.getApproverEmpNo().isBlank()
                                ? null : request.getApproverEmpNo().trim();
                String approverEmpNo;
                if (actorEmpNo != null) {
                        if (named != null && !named.equals(actorEmpNo)) {
                                throw new ValidationException("You can only approve or reject overtime as yourself.");
                        }
                        approverEmpNo = actorEmpNo;
                } else {
                        if (named == null) {
                                throw new ValidationException("Choose who is approving this overtime.");
                        }
                        approverEmpNo = named;
                }
                if (approverEmpNo.equals(overtime.getEmployee().getEmpNo())) {
                        throw new ValidationException("An employee cannot approve or reject their own overtime.");
                }
                assertNotRaisedByCaller(overtime);
                return empMasterRepository.findById(approverEmpNo)
                                .orElseThrow(() -> new ResourceNotFoundException("Approver", "empNo", approverEmpNo));
        }

        private void assertNotRaisedByCaller(EmpOvertime overtime) {
                var auth = org.springframework.security.core.context.SecurityContextHolder.getContext().getAuthentication();
                if (!allowSelfApproval && auth != null && overtime.getCreatedBy() != null
                                && overtime.getCreatedBy().equals(auth.getName())) {
                        throw new ValidationException("You raised this overtime request, so it must be approved or rejected by someone else.");
                }
        }

        @Transactional
        public OvertimeResponse rejectOvertime(Long overtimeId, OvertimeApprovalRequest request) {
                log.info("Rejecting overtime request: {}", overtimeId);

                EmpOvertime overtime = overtimeRepository.findByIdWithDetails(overtimeId)
                                .orElseThrow(() -> new ResourceNotFoundException("Overtime", "overtimeId", overtimeId));

                if (!"PENDING".equals(overtime.getStatus())) {
                        throw new ValidationException("Overtime request is not in PENDING status");
                }

                EmpMaster approver = resolveActingApprover(request, overtime);

                overtime.setApprover(approver);
                overtime.setDecidedBySupport(com.jeevantech.payroll.security.SecurityUtils.currentSupportSignature());
                overtime.setApprovedAt(LocalDateTime.now());
                overtime.setStatus("REJECTED");
                if (request.getComments() != null && !request.getComments().isBlank()) {
                        overtime.setComments(request.getComments());
                }

                overtime = overtimeRepository.save(overtime);

                // Rejected correction OT stays unpaid. The summary is already at zero, but assert it
                // in case the day was re-processed from punches between the correction and this call.
                applyCorrectionOtToSummary(overtime, 0);

                return mapToOvertimeResponse(overtime);
        }

        @Transactional(readOnly = true)
        public List<OvertimeResponse> getOvertimeByEmployee(String empNo) {
                return overtimeRepository.findByEmployeeEmpNoOrderByOvertimeDateDesc(empNo).stream()
                                .map(this::mapToOvertimeResponse)
                                .collect(Collectors.toList());
        }

        /** Overtime that still counts for a day: anything not rejected or withdrawn. */
        private List<EmpOvertime> liveOvertimeOn(String empNo, LocalDate date) {
                return overtimeRepository.findByEmployeeAndDateRange(empNo, date, date).stream()
                                .filter(o -> !"REJECTED".equals(o.getStatus()) && !"WITHDRAWN".equals(o.getStatus()))
                                .collect(Collectors.toList());
        }

        /** Minutes after midnight at which a window ends; a window that wraps past midnight ends the next day. */
        private static int[] windowMins(java.time.LocalTime start, java.time.LocalTime end) {
                int s = start.toSecondOfDay() / 60;
                int e = end.toSecondOfDay() / 60;
                if (e <= s) e += 24 * 60;
                return new int[] { s, e };
        }

        /** A second request over hours already claimed on the day would pay them twice. */
        private void assertNoOverlap(String empNo, LocalDate date, java.time.LocalTime start, java.time.LocalTime end) {
                int[] mine = windowMins(start, end);
                for (EmpOvertime o : liveOvertimeOn(empNo, date)) {
                        if (o.getOtStartTime() == null || o.getOtEndTime() == null) continue;
                        // Its times are only a label for a length of work; it is never added to another claim.
                        if (EmpOvertime.SOURCE_WORK_MANAGEMENT.equals(o.getSource())) continue;
                        int[] other = windowMins(o.getOtStartTime(), o.getOtEndTime());
                        if (mine[0] < other[1] && other[0] < mine[1]) {
                                throw new ValidationException(String.format(
                                                "Overtime %s - %s already exists for %s on %s (%s). Withdraw or reject it first, or choose a time outside it.",
                                                o.getOtStartTime(), o.getOtEndTime(), empNo, date, o.getStatus()));
                        }
                }
        }

        /**
         * On a working day with attendance, overtime is time outside the shift. Time the punches
         * already show as overtime is approved in Attendance Correction, not claimed a second time here.
         * A week off or holiday has no shift hours to protect.
         */
        private void assertOutsideRecordedHours(EmpAttendDailySummary day,
                        java.time.LocalTime start, java.time.LocalTime end) {
                if (day == null || day.getShift() == null || day.getFirstInTime() == null
                                || List.of("WEEK_OFF", "HOLIDAY", "HOLIDAY_WORKED").contains(String.valueOf(day.getStatus()))) {
                        return;
                }
                MasterShift shift = day.getShift();
                if (shift.getStartTime() == null || shift.getEndTime() == null) return;
                int[] claim = windowMins(start, end);
                if (overlapsOnTheClock(claim, windowMins(shift.getStartTime(), shift.getEndTime()))) {
                        throw new ValidationException(String.format(
                                        "Overtime %s - %s falls inside the %s hours (%s - %s). Overtime starts after the shift ends.",
                                        start, end, shift.getShiftName(), shift.getStartTime(), shift.getEndTime()));
                }
                int counted = day.getOvertimeMins() != null ? day.getOvertimeMins() : 0;
                int fromPunches = counted - getApprovedManualOtMins(day.getEmployee().getEmpNo(), day.getAttendDate());
                if (fromPunches >= 60 && day.getLastOutTime() != null
                                && overlapsOnTheClock(claim, windowMins(day.getFirstInTime(), day.getLastOutTime()))) {
                        throw new ValidationException(
                                        "These hours are already counted as overtime from the punches. Approve them in Attendance Correction.");
                }
        }

        /** Whether two windows share any time, allowing for either of them running past midnight. */
        private static boolean overlapsOnTheClock(int[] a, int[] b) {
                for (int shift : new int[] { -24 * 60, 0, 24 * 60 }) {
                        if (a[0] < b[1] + shift && b[0] + shift < a[1]) return true;
                }
                return false;
        }

        /** What the manual overtime form needs for an employee-day: shift, punches, eligibility, what is already booked. */
        @Transactional(readOnly = true)
        public OvertimeDayContextResponse getDayContext(String empNo, LocalDate date) {
                empMasterRepository.findById(empNo)
                                .orElseThrow(() -> new ResourceNotFoundException("Employee", "empNo", empNo));

                EmpAttendDailySummary day = dailySummaryRepository
                                .findByEmployeeEmpNoAndAttendDate(empNo, date).orElse(null);
                String dayStatus = day != null ? day.getStatus() : null;

                MasterShift shift = day != null ? day.getShift() : null;
                if (shift == null) {
                        shift = shiftRosterRepository.findCurrentRosterByEmployee(empNo, date)
                                        .map(r -> r.getShift()).orElse(null);
                }

                boolean eligible = overtimeEligibility == null
                                || overtimeEligibility.earnsOvertime(empNo, date, dayStatus);

                return OvertimeDayContextResponse.builder()
                                .empNo(empNo)
                                .date(date)
                                .dayStatus(dayStatus)
                                .shiftName(shift != null ? shift.getShiftName() : null)
                                .shiftStart(shift != null ? shift.getStartTime() : null)
                                .shiftEnd(shift != null ? shift.getEndTime() : null)
                                .firstIn(day != null ? day.getFirstInTime() : null)
                                .lastOut(day != null ? day.getLastOutTime() : null)
                                .eligible(eligible)
                                .notEligibleMessage(eligible ? null : overtimeEligibility.notApplicableMessage(empNo))
                                .existing(liveOvertimeOn(empNo, date).stream()
                                                .map(o -> OvertimeDayContextResponse.ExistingOvertime.builder()
                                                                .startTime(o.getOtStartTime())
                                                                .endTime(o.getOtEndTime())
                                                                .minutes(o.getOtMinutes())
                                                                .status(o.getStatus())
                                                                .build())
                                                .collect(Collectors.toList()))
                                .build();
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

        /** Every pending request, for a caller who can see all overtime rather than only what is assigned to them. */
        @Transactional(readOnly = true)
        public List<OvertimeResponse> getAllPendingApprovals() {
                return overtimeRepository.findAllPending().stream()
                                .map(this::mapToOvertimeResponse)
                                .collect(Collectors.toList());
        }

        /** How far back the all-overtime history reaches; older months are in the overtime report. */
        private static final int ALL_HISTORY_DAYS = 400;

        /** Every request of the last {@value #ALL_HISTORY_DAYS} days, for a caller who can see all overtime. */
        @Transactional(readOnly = true)
        public List<OvertimeResponse> getAllApprovalHistory() {
                return overtimeRepository.findAllSince(LocalDate.now().minusDays(ALL_HISTORY_DAYS)).stream()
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

        // ══════════════════════════════════════════════════════════════
        // WORK-MANAGEMENT SOURCED EXTRA
        // ══════════════════════════════════════════════════════════════

        /**
         * Raises, updates or withdraws the extra request for an employee-day's work beyond shift
         * hours. A changed number of minutes goes back to PENDING, even if it had been approved or
         * rejected: the approver decided on a number. Nothing changes on a day whose attendance is
         * closed, and saving the job never fails because of this request.
         *
         * @param minutes the extra the recorded work now adds up to; 0 when there is none
         */
        @Transactional
        public void syncWorkExtra(String empNo, LocalDate date, int minutes, java.time.LocalTime from, String reason) {
                EmpOvertime existing = overtimeRepository.findWorkRequest(empNo, date).orElse(null);
                boolean live = existing != null && !"WITHDRAWN".equals(existing.getStatus());
                if (minutes <= 0 && !live) return;
                minutes = Math.min(minutes, 24 * 60 - 1);
                if (minutes > 0 && live && existing.getOtMinutes() != null && existing.getOtMinutes() == minutes) return;

                if (attendanceLockService.status(empNo, date).locked()) {
                        log.warn("Work extra for emp={} date={} left unchanged: attendance is closed", empNo, date);
                        return;
                }

                if (minutes <= 0) {
                        existing.setStatus("WITHDRAWN");
                        existing.setComments("The recorded work no longer passes the shift hours");
                        overtimeRepository.save(existing);
                        return;
                }

                EmpOvertime request = existing;
                if (request == null) {
                        EmpMaster employee = empMasterRepository.findById(empNo).orElse(null);
                        if (employee == null || !"ACTIVE".equalsIgnoreCase(employee.getStatus())) return;
                        MasterBranch branch = jobDetailRepository.findByEmployee_EmpNo(empNo)
                                        .map(EmpJobDetail::getBranch)
                                        .orElseGet(() -> branchRepository.findByIsActiveTrue().stream().findFirst().orElse(null));
                        if (branch == null) {
                                log.warn("Work extra for emp={} date={} not raised: no branch", empNo, date);
                                return;
                        }
                        request = EmpOvertime.builder()
                                        .employee(employee)
                                        .branch(branch)
                                        .overtimeDate(date)
                                        .dailySummary(dailySummaryRepository
                                                        .findByEmployeeEmpNoAndAttendDate(empNo, date).orElse(null))
                                        .otRateMultiplier(resolveDefaultOtMultiplier(employee))
                                        .approver(resolveApprover(null, empNo))
                                        .source(EmpOvertime.SOURCE_WORK_MANAGEMENT)
                                        .build();
                }
                request.setOtStartTime(from);
                request.setOtEndTime(from.plusMinutes(minutes));
                request.setOtMinutes(minutes);
                request.setReason(reason);
                request.setStatus("PENDING");
                request.setApprovedAt(null);
                request.setDecidedBySupport(null);
                request.setComments(null);
                overtimeRepository.save(request);
                log.info("Work extra for emp={} date={}: {} mins waiting for approval", empNo, date, minutes);
        }

        // ══════════════════════════════════════════════════════════════
        // ATTENDANCE-CORRECTION SOURCED OT
        // ══════════════════════════════════════════════════════════════

        /**
         * Raises (or refreshes) the overtime request that an attendance correction is asking for,
         * so the minutes land in the Overtime Approvals queue instead of going straight to payroll.
         *
         * One request per employee-day: a single day can carry several staging flags and each is
         * decided separately, so a second flag on the same day updates this request rather than
         * adding a duplicate the day would then be paid twice for.
         *
         * Re-raising with different minutes resets an already-decided request to PENDING — the
         * approver signed off on a number, and a new number has to be signed off again.
         *
         * @return the pending/updated request, or {@code null} if nothing could be raised.
         */
        @Transactional
        public EmpOvertime raiseFromAttendanceCorrection(EmpAttendDecideStaging decide, int otMinutes) {
                if (decide == null || otMinutes <= 0) return null;

                String empNo = decide.getEmployee().getEmpNo();
                LocalDate otDate = decide.getAttendDate();

                EmpOvertime existing = overtimeRepository.findCorrectionRequest(empNo, otDate).orElse(null);

                // OT window shown to the approver: counted back from the punch-out the correction
                // settled on, so they see which slice of the day is being claimed.
                java.time.LocalTime otEnd = decide.getDecidedOutTime() != null
                                ? decide.getDecidedOutTime()
                                : decide.getOriginalOutTime();
                if (otEnd == null) otEnd = java.time.LocalTime.MIDNIGHT;
                java.time.LocalTime otStart = otEnd.minusMinutes(otMinutes);

                String reason = String.format(
                                "Raised from attendance correction (%s) on %s by %s. Awaiting OT approval before it is payable.",
                                decide.getFlagType(), otDate, decide.getDecidedBy() != null ? decide.getDecidedBy() : "SYSTEM");

                if (existing != null) {
                        boolean minutesChanged = existing.getOtMinutes() == null
                                        || existing.getOtMinutes() != otMinutes;

                        if (!minutesChanged) {
                                existing.setDecideId(decide.getDecideId());
                                // Update rate multiplier in case it changed since the request was raised
                                existing.setOtRateMultiplier(resolveDefaultOtMultiplier(existing.getEmployee()));
                                return overtimeRepository.save(existing);
                        }

                        existing.setOtMinutes(otMinutes);
                        existing.setOtStartTime(otStart);
                        existing.setOtEndTime(otEnd);
                        existing.setDecideId(decide.getDecideId());
                        existing.setReason(reason);
                        existing.setStatus("PENDING");
                        existing.setApprovedAt(null);
                        existing.setComments(null);
                        log.info("Correction OT request {} reset to PENDING for emp={} date={} ({} mins)",
                                        existing.getOvertimeId(), empNo, otDate, otMinutes);
                        return overtimeRepository.save(existing);
                }

                EmpAttendDailySummary summary = decide.getDailySummary() != null
                                ? dailySummaryRepository.findById(decide.getDailySummary().getSummaryId()).orElse(null)
                                : null;

                EmpOvertime raised = EmpOvertime.builder()
                                .employee(decide.getEmployee())
                                .branch(decide.getBranch())
                                .overtimeDate(otDate)
                                .dailySummary(summary)
                                .otStartTime(otStart)
                                .otEndTime(otEnd)
                                .otMinutes(otMinutes)
                                .otRateMultiplier(resolveDefaultOtMultiplier(decide.getEmployee()))
                                .approver(resolveApprover(null, empNo))
                                .status("PENDING")
                                .reason(reason)
                                .source(EmpOvertime.SOURCE_ATTENDANCE_CORRECTION)
                                .decideId(decide.getDecideId())
                                .build();

                raised = overtimeRepository.save(raised);
                log.info("Raised correction OT request {} for emp={} date={} ({} mins) — pending OT approval",
                                raised.getOvertimeId(), empNo, otDate, otMinutes);
                return raised;
        }

        /**
         * Withdraws the correction-sourced request for an employee-day, used when a correction
         * removes the OT (decided OT of zero) or is reverted to pending. Leaves employee-raised
         * requests alone.
         */
        @Transactional
        public void cancelCorrectionOvertime(String empNo, LocalDate otDate, String why) {
                EmpOvertime existing = overtimeRepository.findCorrectionRequest(empNo, otDate).orElse(null);
                if (existing == null || "WITHDRAWN".equals(existing.getStatus())) return;

                existing.setStatus("WITHDRAWN");
                existing.setComments(why);
                overtimeRepository.save(existing);

                applyCorrectionOtToSummary(existing, 0);
                log.info("Withdrew correction OT request {} for emp={} date={}: {}",
                                existing.getOvertimeId(), empNo, otDate, why);
        }

        /**
         * The status of the correction-sourced request for an employee-day, or {@code null} when
         * none has been raised. Read by the correction page so an admin can see that the OT they
         * approved is still waiting on the overtime chain.
         */
        @Transactional(readOnly = true)
        public String getCorrectionOtStatus(String empNo, LocalDate otDate) {
                return overtimeRepository.findCorrectionRequest(empNo, otDate)
                                .map(EmpOvertime::getStatus)
                                .orElse(null);
        }

        /**
         * Which staging record raised the correction OT request for an employee-day, or
         * {@code null} if none has been raised. Lets the correction page tell "this flag is the
         * one that owns the day's OT" from "this flag merely happens to sit on the same day".
         */
        @Transactional(readOnly = true)
        public Long getCorrectionOtDecideId(String empNo, LocalDate otDate) {
                return overtimeRepository.findCorrectionRequest(empNo, otDate)
                                .map(EmpOvertime::getDecideId)
                                .orElse(null);
        }

        /**
         * Approved minutes of the correction-sourced request for an employee-day, or 0 when there
         * is none or it has not been approved. This is the only value that may sit in
         * {@code emp_attend_daily_summary.overtime_mins} for a corrected day.
         */
        @Transactional(readOnly = true)
        public int getApprovedCorrectionOtMins(String empNo, LocalDate otDate) {
                return overtimeRepository.findCorrectionRequest(empNo, otDate)
                                .filter(o -> "APPROVED".equals(o.getStatus()))
                                .map(o -> o.getOtMinutes() != null ? o.getOtMinutes() : 0)
                                .orElse(0);
        }

        /**
         * Minutes of approved employee- or manually-raised overtime for an employee-day. The day's
         * {@code overtime_mins} is what the engine derived from the punches plus this, so a
         * recompute that starts again from the punches must add it back.
         */
        @Transactional(readOnly = true)
        public int getApprovedManualOtMins(String empNo, LocalDate otDate) {
                Long mins = overtimeRepository.sumApprovedManualMinutes(empNo, otDate);
                return mins != null ? mins.intValue() : 0;
        }

        /**
         * Adds {@code deltaMins} (negative to take minutes off) to the daily summary for an
         * employee- or manually-raised request, so approved manual overtime shows on the register
         * and in the payout. Overlap with the punch-derived minutes is kept down by the overlap
         * check when the request is raised.
         */
        private void adjustManualOtOnSummary(EmpOvertime overtime, int deltaMins) {
                if (overtime == null || deltaMins == 0
                                || !EmpOvertime.SOURCE_EMPLOYEE_REQUEST.equals(overtime.getSource())) {
                        return;
                }
                String empNo = overtime.getEmployee().getEmpNo();
                EmpAttendDailySummary summary = dailySummaryRepository
                                .findByEmployeeEmpNoAndAttendDate(empNo, overtime.getOvertimeDate()).orElse(null);
                if (summary == null) {
                        log.warn("No daily summary for overtime {} (emp={} date={}) — overtime minutes not applied",
                                        overtime.getOvertimeId(), empNo, overtime.getOvertimeDate());
                        return;
                }
                int current = summary.getOvertimeMins() != null ? summary.getOvertimeMins() : 0;
                summary.setOvertimeMins(Math.max(0, current + deltaMins));
                dailySummaryRepository.save(summary);
                log.info("Manual OT {} ({}): overtime_mins {} -> {} for emp={} date={}", overtime.getOvertimeId(),
                                overtime.getStatus(), current, summary.getOvertimeMins(), empNo, overtime.getOvertimeDate());
        }

        /**
         * Writes {@code otMins} onto the daily summary behind a correction-sourced request.
         * No-op for employee-raised requests: those are added to the day by
         * {@link #adjustManualOtOnSummary}, since writing an absolute value here would replace the
         * minutes the attendance engine derived from the punches.
         */
        private void applyCorrectionOtToSummary(EmpOvertime overtime, int otMins) {
                if (overtime == null || !EmpOvertime.SOURCE_ATTENDANCE_CORRECTION.equals(overtime.getSource())) {
                        return;
                }

                EmpAttendDailySummary summary = overtime.getDailySummary();
                Long summaryId = summary != null ? summary.getSummaryId() : null;
                EmpAttendDailySummary managed = summaryId != null
                                ? dailySummaryRepository.findById(summaryId).orElse(null)
                                : dailySummaryRepository.findByEmployeeEmpNoAndAttendDate(
                                                overtime.getEmployee().getEmpNo(), overtime.getOvertimeDate())
                                                .orElse(null);
                if (managed == null) {
                        log.warn("No daily summary for correction OT {} (emp={} date={}) — overtime minutes not applied",
                                        overtime.getOvertimeId(), overtime.getEmployee().getEmpNo(),
                                        overtime.getOvertimeDate());
                        return;
                }

                managed.setOvertimeMins(otMins);
                dailySummaryRepository.save(managed);
                log.info("Correction OT {} ({}): set emp_attend_daily_summary.overtime_mins={} for emp={} date={}",
                                overtime.getOvertimeId(), overtime.getStatus(), otMins,
                                overtime.getEmployee().getEmpNo(), overtime.getOvertimeDate());
        }

        /** No overtime after the last working day of an approved resignation; that day itself counts. */
        private void assertNotAfterLastWorkingDay(String empNo, LocalDate date) {
                exitDetailRepository.findByEmployeeEmpNoAndStatus(empNo, "APPROVED").stream()
                                .map(EmpExitDetail::getLastWorkingDay)
                                .filter(Objects::nonNull)
                                .max(Comparator.naturalOrder())
                                .filter(date::isAfter)
                                .ifPresent(lastDay -> {
                                        throw new ValidationException("Overtime cannot be dated after the employee's last working day ("
                                                        + lastDay.format(DateTimeFormatter.ofPattern("dd MMM yyyy", java.util.Locale.ENGLISH)) + ").");
                                });
        }

        /** Staff and Trainees earn no overtime on a working day; see OvertimeEligibilityPolicy. */
        private void assertEarnsOvertime(String empNo, LocalDate date, String dayStatus) {
                if (overtimeEligibility != null && !overtimeEligibility.earnsOvertime(empNo, date, dayStatus)) {
                        throw new ValidationException(overtimeEligibility.notApplicableMessage(empNo));
                }
        }

        /**
         * Overtime multiplier for an employee: the employee's salary category rule if there is one,
         * otherwise the latest-updated active global rule (no category), otherwise 1x. Invalid stored
         * values are skipped.
         */
        private BigDecimal resolveDefaultOtMultiplier(EmpMaster employee) {
                List<MasterRateMultiplier> candidates = new java.util.ArrayList<>();
                if (employee != null && employee.getJobDetail() != null && employee.getJobDetail().getSalaryCategory() != null) {
                        candidates.addAll(rateMultiplierRepository.findBySalaryCategoryAndMasterSalaryCategory_IdAndStatusOrderByUpdatedDateTimeDescIdDesc(
                                        "Overtime", employee.getJobDetail().getSalaryCategory().getId(), 1));
                }
                candidates.addAll(rateMultiplierRepository.findBySalaryCategoryAndStatusAndMasterSalaryCategoryIsNullOrderByUpdatedDateTimeDescIdDesc("Overtime", 1));
                for (MasterRateMultiplier r : candidates) {
                        BigDecimal v = com.jeevantech.payroll.service.master.RateMultiplierParser.parseOrNull(r.getMultiplier());
                        if (v != null) {
                                return v;
                        }
                        log.warn("Ignoring invalid Overtime multiplier id={} value={}", r.getId(), r.getMultiplier());
                }
                return BigDecimal.ONE;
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
                Pageable unpagedSort = PageRequest.of(pageable.getPageNumber(), pageable.getPageSize());
                return overtimeRepository.findByFilters(
                                filter.getSearch(),
                                filter.getStatus(),
                                filter.getDivisionId(),
                                filter.getDepartmentId(),
                                filter.getDesignationId(),
                                filter.getBranchId(),
                                filter.getStartDate(),
                                filter.getEndDate(),
                                unpagedSort)
                                .map(this::mapToOvertimeResponse);
        }

        /** Safety limit for a single export; the response says when it was hit. */
        public static final int REPORT_EXPORT_LIMIT = 20000;
        private static final int REPORT_EXPORT_CHUNK = 500;

        /** Totals over ALL rows matching the filters, so the tiles never depend on the loaded page. */
        @Transactional(readOnly = true)
        public OvertimeReportSummaryResponse getOvertimeReportSummary(OvertimeReportFilterRequest filter) {
                List<Object[]> rows = overtimeRepository.summarizeByFilters(
                                filter.getSearch(), filter.getStatus(), filter.getDivisionId(),
                                filter.getDepartmentId(), filter.getDesignationId(), filter.getBranchId(),
                                filter.getStartDate(), filter.getEndDate());
                long total = 0, pending = 0, approved = 0, rejected = 0;
                long pendingMin = 0, approvedMin = 0, totalMin = 0;
                for (Object[] r : rows) {
                        String st = r[0] == null ? "" : r[0].toString().toUpperCase();
                        long count = ((Number) r[1]).longValue();
                        long mins = ((Number) r[2]).longValue();
                        total += count;
                        totalMin += mins;
                        switch (st) {
                                case "PENDING" -> { pending += count; pendingMin += mins; }
                                case "APPROVED" -> { approved += count; approvedMin += mins; }
                                case "REJECTED" -> rejected += count;
                                default -> { }
                        }
                }
                return OvertimeReportSummaryResponse.builder()
                                .total(total).pending(pending).approved(approved).rejected(rejected)
                                .pendingHours(minutesToHours(pendingMin))
                                .approvedHours(minutesToHours(approvedMin))
                                .totalHours(minutesToHours(totalMin))
                                .build();
        }

        private static java.math.BigDecimal minutesToHours(long minutes) {
                return java.math.BigDecimal.valueOf(minutes).divide(java.math.BigDecimal.valueOf(60), 2,
                                java.math.RoundingMode.HALF_UP);
        }

        /**
         * Every row matching the filters, read in chunks on the server so the browser never has to
         * ask for a huge page. Bounded by {@link #REPORT_EXPORT_LIMIT}; {@code truncated} tells the
         * caller when more rows exist than were returned.
         */
        @Transactional(readOnly = true)
        public OvertimeReportExportResponse exportOvertimeReport(OvertimeReportFilterRequest filter) {
                List<OvertimeResponse> all = new java.util.ArrayList<>();
                long totalElements = 0;
                int pageNo = 0;
                while (all.size() < REPORT_EXPORT_LIMIT) {
                        Page<EmpOvertime> chunk = overtimeRepository.findByFilters(
                                        filter.getSearch(), filter.getStatus(), filter.getDivisionId(),
                                        filter.getDepartmentId(), filter.getDesignationId(), filter.getBranchId(),
                                        filter.getStartDate(), filter.getEndDate(),
                                        PageRequest.of(pageNo, REPORT_EXPORT_CHUNK));
                        totalElements = chunk.getTotalElements();
                        for (EmpOvertime o : chunk.getContent()) {
                                if (all.size() >= REPORT_EXPORT_LIMIT) {
                                        break;
                                }
                                all.add(mapToOvertimeResponse(o));
                        }
                        if (!chunk.hasNext()) {
                                break;
                        }
                        pageNo++;
                }
                return OvertimeReportExportResponse.builder()
                                .rows(all)
                                .totalElements(totalElements)
                                .truncated(totalElements > all.size())
                                .limit(REPORT_EXPORT_LIMIT)
                                .build();
        }

        private OvertimeResponse mapToOvertimeResponse(EmpOvertime overtime) {
                int otMins = overtime.getOtMinutes() != null ? overtime.getOtMinutes() : 0;
                String otHoursFormatted = String.format("%d:%02d", otMins / 60, otMins % 60);

                // Extract department, division, designation from job details
                Integer departmentId = null;
                String deptName = null;
                Integer divisionId = null;
                String divisionName = null;
                Integer designationId = null;
                String designationName = null;
                Integer salaryCategoryId = null;
                String salaryCategoryName = null;
                Integer accommodationId = null;
                String accommodationName = null;
                String genderValue = overtime.getEmployee() != null ? overtime.getEmployee().getGender() : null;
                if (overtime.getEmployee() != null && overtime.getEmployee().getJobDetail() != null) {
                        EmpJobDetail jd = overtime.getEmployee().getJobDetail();
                        if (jd.getDepartment() != null) {
                                departmentId = jd.getDepartment().getLookupId();
                                deptName = jd.getDepartment().getLookupValue();
                        }
                        if (jd.getDivision() != null) {
                                divisionId = jd.getDivision().getLookupId();
                                divisionName = jd.getDivision().getLookupValue();
                        }
                        if (jd.getDesignation() != null) {
                                designationId = jd.getDesignation().getLookupId();
                                designationName = jd.getDesignation().getLookupValue();
                        }
                        if (jd.getSalaryCategory() != null) {
                                salaryCategoryId = jd.getSalaryCategory().getId();
                                salaryCategoryName = jd.getSalaryCategory().getCategoryName();
                        }
                        if (jd.getAccommodation() != null) {
                                accommodationId = jd.getAccommodation().getLookupId();
                                accommodationName = jd.getAccommodation().getLookupValue();
                        }
                }

                // Extract shift information
                String shiftName = "-";
                String shiftCode = "-";
                EmpAttendDailySummary ds = overtime.getDailySummary();
                if (ds == null && overtime.getEmployee() != null && overtime.getOvertimeDate() != null) {
                        ds = dailySummaryRepository.findByEmployeeEmpNoAndAttendDate(
                                        overtime.getEmployee().getEmpNo(), overtime.getOvertimeDate())
                                        .orElse(null);
                }
                if (ds != null && ds.getShift() != null) {
                        shiftName = ds.getShift().getShiftName() != null ? ds.getShift().getShiftName() : "-";
                        shiftCode = ds.getShift().getShiftCode() != null ? ds.getShift().getShiftCode() : "-";
                } else if (overtime.getEmployee() != null && overtime.getOvertimeDate() != null && shiftRosterRepository != null) {
                        try {
                                var rosterOpt = shiftRosterRepository.findCurrentRosterByEmployee(
                                                overtime.getEmployee().getEmpNo(), overtime.getOvertimeDate());
                                if (rosterOpt.isPresent() && rosterOpt.get().getShift() != null) {
                                        shiftName = rosterOpt.get().getShift().getShiftName() != null ? rosterOpt.get().getShift().getShiftName() : "-";
                                        shiftCode = rosterOpt.get().getShift().getShiftCode() != null ? rosterOpt.get().getShift().getShiftCode() : "-";
                                }
                        } catch (Exception ignored) {}
                }

                return OvertimeResponse.builder()
                                .overtimeId(overtime.getOvertimeId())
                                .empNo(overtime.getEmployee() != null ? overtime.getEmployee().getEmpNo() : null)
                                .empName(overtime.getEmployee() != null ? overtime.getEmployee().getEmpName() : null)
                                .branchId(overtime.getBranch() != null ? overtime.getBranch().getBranchId() : null)
                                .branchName(overtime.getBranch() != null ? overtime.getBranch().getBranchName() : null)
                                .departmentId(departmentId)
                                .deptName(deptName)
                                .divisionId(divisionId)
                                .division(divisionName)
                                .designationId(designationId)
                                .designation(designationName)
                                .salaryCategoryId(salaryCategoryId)
                                .salaryCategory(salaryCategoryName)
                                .gender(genderValue)
                                .accommodationId(accommodationId)
                                .accommodation(accommodationName)
                                .shift(shiftName)
                                .shiftCode(shiftCode)
                                .overtimeDate(overtime.getOvertimeDate())
                                .otStartTime(overtime.getOtStartTime())
                                .otEndTime(overtime.getOtEndTime())
                                .otMinutes(overtime.getOtMinutes())
                                .otHoursFormatted(otHoursFormatted)
                                .otRateMultiplier(overtime.getOtRateMultiplier())
                                .approverEmpNo(overtime.getDecidedBySupport() == null && overtime.getApprover() != null
                                                ? overtime.getApprover().getEmpNo() : null)
                                .approverName(overtime.getDecidedBySupport() != null ? overtime.getDecidedBySupport()
                                                : overtime.getApprover() != null ? overtime.getApprover().getEmpName() : null)
                                .approvedAt(overtime.getApprovedAt())
                                .status(overtime.getStatus())
                                .reason(overtime.getReason())
                                .comments(overtime.getComments())
                                .source(overtime.getSource())
                                .decideId(overtime.getDecideId())
                                .createdDateTime(overtime.getCreatedDateTime())
                                .updatedDateTime(overtime.getUpdatedDateTime())
                                .build();
        }

    @Transactional
    public void deleteOvertime(Long overtimeId) {
        log.info("Deleting overtime request: {}", overtimeId);
        EmpOvertime overtime = overtimeRepository.findByIdWithDetails(overtimeId)
                .orElseThrow(() -> new ResourceNotFoundException("Overtime", "overtimeId", overtimeId));

        attendanceLockService.assertEditable(overtime.getEmployee().getEmpNo(), overtime.getOvertimeDate());
        if ("APPROVED".equals(overtime.getStatus())) {
            applyCorrectionOtToSummary(overtime, 0);
            adjustManualOtOnSummary(overtime, -(overtime.getOtMinutes() != null ? overtime.getOtMinutes() : 0));
        }

        overtimeRepository.delete(overtime);
        log.info("Overtime request {} deleted successfully", overtimeId);
    }

    @Transactional
    public int deleteOvertimeBatch(List<Long> overtimeIds) {
        if (overtimeIds == null || overtimeIds.isEmpty()) {
            return 0;
        }
        log.info("Deleting batch overtime requests: {}", overtimeIds);
        int count = 0;
        for (Long id : overtimeIds) {
            try {
                deleteOvertime(id);
                count++;
            } catch (Exception e) {
                log.error("Failed to delete overtime request {}: {}", id, e.getMessage());
            }
        }
        return count;
    }
}


