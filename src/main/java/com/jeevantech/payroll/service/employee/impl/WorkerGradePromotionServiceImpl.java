package com.jeevantech.payroll.service.employee.impl;

import com.jeevantech.payroll.dto.request.employee.WorkerPromotionActionDTO;
import com.jeevantech.payroll.dto.request.employee.WorkerPromotionRequestDTO;
import com.jeevantech.payroll.dto.response.employee.WorkerPromotionAnalyticsDTO;
import com.jeevantech.payroll.dto.response.employee.WorkerPromotionResponseDTO;
import com.jeevantech.payroll.dto.response.employee.WorkerPromotionSummaryDTO;
import com.jeevantech.payroll.entity.employee.*;
import com.jeevantech.payroll.entity.master.MasterMachine;
import com.jeevantech.payroll.entity.master.MasterWorkCapacity;
import com.jeevantech.payroll.entity.master.MasterWorkGrade;
import com.jeevantech.payroll.entity.tams.EmpAttendDailySummary;
import com.jeevantech.payroll.exception.EmployeeNotFoundException;
import com.jeevantech.payroll.exception.ResourceNotFoundException;
import com.jeevantech.payroll.exception.ValidationException;
import com.jeevantech.payroll.repository.employee.*;
import com.jeevantech.payroll.repository.master.MasterMachineRepository;
import com.jeevantech.payroll.repository.master.MasterWorkGradeRepository;
import com.jeevantech.payroll.repository.tams.EmpAttendDailySummaryRepository;
import com.jeevantech.payroll.service.employee.WorkerGradePromotionService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class WorkerGradePromotionServiceImpl implements WorkerGradePromotionService {

    private final EmpWorkerGradePromotionRepository promotionRepository;
    private final EmpMasterRepository empMasterRepository;
    private final MasterWorkGradeRepository masterWorkGradeRepository;
    private final EmpWorkGradeAssignmentRepository gradeAssignmentRepository;
    private final EmpAttendDailySummaryRepository attendDailySummaryRepository;
    private final EmpMachineAssignmentRepository machineAssignmentRepository;
    private final MasterMachineRepository machineRepository;
    private final EmpReportingManagerRepository reportingManagerRepository;
    private final EmpPerformanceLogRepository performanceLogRepository;
    private final com.jeevantech.payroll.service.employee.TaskPerformanceService taskPerformanceService;

    @Override
    @Transactional(readOnly = true)
    public WorkerPromotionAnalyticsDTO getWorkerAnalytics(String empNo) {
        EmpMaster emp = empMasterRepository.findById(empNo)
                .orElseThrow(() -> new EmployeeNotFoundException(empNo, "empNo"));

        EmpJobDetail jd = emp.getJobDetail();
        LocalDate doj = jd != null ? jd.getDateOfJoining() : null;

        // Tenure text
        String tenureText = "Unknown";
        long daysSinceJoining = 90;
        if (doj != null) {
            daysSinceJoining = ChronoUnit.DAYS.between(doj, LocalDate.now());
            long years = daysSinceJoining / 365;
            long months = (daysSinceJoining % 365) / 30;
            if (years > 0) {
                tenureText = years + " yr " + months + " mos";
            } else {
                tenureText = months + " mos (" + daysSinceJoining + " days)";
            }
        }

        // Current grade assignment
        Optional<EmpWorkGradeAssignment> currentAssignmentOpt = gradeAssignmentRepository.findByEmployeeEmpNo(empNo);
        EmpWorkGradeAssignment currentAssignment = currentAssignmentOpt.orElse(null);

        MasterWorkGrade currentGrade = currentAssignment != null ? currentAssignment.getWorkGrade() : null;
        String currentSkill = currentAssignment != null ? currentAssignment.getSkill() : "Trainee";
        BigDecimal currentBaseSalary = (currentGrade != null && currentGrade.getSalary() != null)
                ? currentGrade.getSalary() : BigDecimal.ZERO;
        BigDecimal currentIncrement = (currentAssignment != null && currentAssignment.getIncrementSalary() != null)
                ? currentAssignment.getIncrementSalary() : BigDecimal.ZERO;
        BigDecimal currentTotalSalary = (currentAssignment != null && currentAssignment.getTotalSalary() != null)
                ? currentAssignment.getTotalSalary() : currentBaseSalary.add(currentIncrement);

        List<String> currentAdditionalGradeNames = new ArrayList<>();
        if (currentAssignment != null && currentAssignment.getAdditionalWorkGrades() != null) {
            currentAdditionalGradeNames = currentAssignment.getAdditionalWorkGrades().stream()
                    .map(MasterWorkGrade::getGrade)
                    .collect(Collectors.toList());
        }

        // Attendance past 90 days
        LocalDate endDate = LocalDate.now();
        LocalDate startDate = endDate.minusDays(90);

        int expectedShifts = daysSinceJoining < 90
                ? Math.max(1, (int) Math.round((daysSinceJoining / 90.0) * 75))
                : 75;

        List<EmpAttendDailySummary> attendList = attendDailySummaryRepository.findByEmployeeAndDateRange(empNo, startDate, endDate);

        int presentDays = 0;
        int halfDays = 0;
        int workedHolidays = 0;
        int absentDays = 0;

        for (EmpAttendDailySummary att : attendList) {
            String st = att.getStatus() != null ? att.getStatus().toUpperCase() : "";
            switch (st) {
                case "PRESENT":
                    presentDays++;
                    break;
                case "HALF_DAY":
                    halfDays++;
                    break;
                case "HOLIDAY":
                    if (att.getTotalWorkHours() != null && att.getTotalWorkHours().compareTo(BigDecimal.ZERO) > 0) {
                        workedHolidays++;
                    }
                    break;
                case "ABSENT":
                    absentDays++;
                    break;
            }
        }

        int totalLoggedShifts = presentDays + halfDays + workedHolidays;
        double rawAttendancePct = (totalLoggedShifts / (double) expectedShifts) * 100.0;
        BigDecimal attendancePct = BigDecimal.valueOf(Math.min(100.0, rawAttendancePct)).setScale(2, RoundingMode.HALF_UP);

        // Machine assignments past 90 days
        List<EmpMachineAssignment> machineAssignments = machineAssignmentRepository.findByEmpNoAndDateRange(empNo, startDate, endDate);

        // Collect distinct machine IDs
        List<Integer> allMachIds = machineAssignments.stream()
                .filter(a -> a.getMachineIds() != null)
                .flatMap(a -> a.getMachineIds().stream())
                .distinct()
                .collect(Collectors.toList());

        Map<Integer, String> machineNameMap = new HashMap<>();
        if (!allMachIds.isEmpty()) {
            machineRepository.findAllById(allMachIds)
                    .forEach(m -> machineNameMap.put(m.getMachineId(), m.getMachineName()));
        }

        List<WorkerPromotionAnalyticsDTO.DailyMachineWorkDTO> workHistory = new ArrayList<>();
        double totalEff = 0.0;
        int effCount = 0;
        int totalMachinesAssigned = 0;

        for (EmpMachineAssignment ma : machineAssignments) {
            String machNames = "-";
            int actualMachCount = 0;
            if (ma.getMachineIds() != null && !ma.getMachineIds().isEmpty()) {
                actualMachCount = ma.getMachineIds().size();
                totalMachinesAssigned += actualMachCount;
                machNames = ma.getMachineIds().stream()
                        .map(machineNameMap::get)
                        .filter(Objects::nonNull)
                        .collect(Collectors.joining(", "));
            }

            int expectedMachCount = 0;
            String assignedGrade = "-";
            if (ma.getWorkGrade() != null) {
                assignedGrade = ma.getWorkGrade().getGrade();
                if (ma.getWorkGrade().getWorkCapacities() != null && !ma.getWorkGrade().getWorkCapacities().isEmpty()) {
                    expectedMachCount = ma.getWorkGrade().getWorkCapacities().stream()
                            .mapToInt(c -> c.getMachineCount() != null ? c.getMachineCount() : 0)
                            .max().orElse(0);
                }
            } else if (currentGrade != null) {
                assignedGrade = currentGrade.getGrade();
                if (currentGrade.getWorkCapacities() != null && !currentGrade.getWorkCapacities().isEmpty()) {
                    expectedMachCount = currentGrade.getWorkCapacities().stream()
                            .mapToInt(c -> c.getMachineCount() != null ? c.getMachineCount() : 0)
                            .max().orElse(0);
                }
            }

            String machineCompareStatus = "Equal";
            if (actualMachCount > expectedMachCount) {
                machineCompareStatus = "High";
            } else if (actualMachCount < expectedMachCount) {
                machineCompareStatus = "Low";
            }

            String effText = ma.getEfficiencyText();
            if (effText != null && !effText.trim().isEmpty()) {
                try {
                    String clean = effText.replace("%", "").trim();
                    totalEff += Double.parseDouble(clean);
                    effCount++;
                } catch (Exception ignored) {}
            }

            workHistory.add(WorkerPromotionAnalyticsDTO.DailyMachineWorkDTO.builder()
                    .date(ma.getEffectiveFrom() != null ? ma.getEffectiveFrom().toString() : "-")
                    .shiftName(ma.getShift() != null ? ma.getShift().getShiftName() : "-")
                    .assignedGrade(assignedGrade)
                    .machineNames(machNames)
                    .expectedMachineCount(expectedMachCount)
                    .actualMachineCount(actualMachCount)
                    .machineCompareStatus(machineCompareStatus)
                    .workHours(ma.getWorkHours() != null ? ma.getWorkHours() : "8")
                    .efficiencyText(effText != null ? effText : "-")
                    .performance(ma.getPerformance() != null ? ma.getPerformance() : "-")
                    .attendanceStatus(ma.getStatus() != null ? ma.getStatus() : "-")
                    .build());
        }

        // Task-team days count like machine days: the person's own task efficiency (rating x 10) joins
        // the average, so a worker whose days are mostly tasks is judged on those, not on zero.
        List<WorkerPromotionAnalyticsDTO.DailyTaskWorkDTO> taskHistory = new ArrayList<>();
        double taskEffTotal = 0.0;
        int taskEffCount = 0;
        int taskBetterDays = 0;
        for (var o : taskPerformanceService.memberOutcomes(startDate, endDate)) {
            if (!empNo.equals(o.empNo())) continue;
            taskHistory.add(WorkerPromotionAnalyticsDTO.DailyTaskWorkDTO.builder()
                    .date(o.date().toString())
                    .taskNames(o.taskNames())
                    .estimatedHours(o.estimatedHours())
                    .workedHours(o.workedHours())
                    .overrunHours(o.overrunHours())
                    .teamRating(o.teamRating())
                    .rating(o.rating())
                    .efficiencyPercent(o.efficiencyPercent())
                    .performance(o.band() != null ? o.band() : "-")
                    .teamSize(o.teamSize())
                    .headcountStatus(o.headcountBand())
                    .build());
            if (o.efficiencyPercent() != null) {
                taskEffTotal += o.efficiencyPercent().doubleValue();
                taskEffCount++;
                totalEff += o.efficiencyPercent().doubleValue();
                effCount++;
            }
            if ("Better".equals(o.band())) taskBetterDays++;
        }
        taskHistory.sort(Comparator.comparing(WorkerPromotionAnalyticsDTO.DailyTaskWorkDTO::getDate));
        BigDecimal avgTaskEfficiency = taskEffCount > 0
                ? BigDecimal.valueOf(taskEffTotal / taskEffCount).setScale(1, RoundingMode.HALF_UP)
                : null;

        BigDecimal avgEfficiency = effCount > 0
                ? BigDecimal.valueOf(totalEff / effCount).setScale(2, RoundingMode.HALF_UP)
                : BigDecimal.ZERO;

        BigDecimal targetEfficiency = currentGrade != null && currentGrade.getEfficiency() != null
                ? currentGrade.getEfficiency()
                : BigDecimal.valueOf(90.00);

        int expectedMachineCount = 1;
        if (currentGrade != null && currentGrade.getWorkCapacities() != null && !currentGrade.getWorkCapacities().isEmpty()) {
            expectedMachineCount = currentGrade.getWorkCapacities().stream()
                    .mapToInt(c -> c.getMachineCount() != null ? c.getMachineCount() : 1)
                    .max().orElse(1);
        }

        double avgActualMachines = machineAssignments.isEmpty()
                ? 1.0
                : Math.round((totalMachinesAssigned / (double) machineAssignments.size()) * 10.0) / 10.0;

        // Fetch Merits & Demerits
        Page<EmpPerformanceLog> logsPage = performanceLogRepository.findByEmployeeEmpNo(empNo, PageRequest.of(0, 50));
        List<WorkerPromotionAnalyticsDTO.PerformanceLogDTO> merits = new ArrayList<>();
        List<WorkerPromotionAnalyticsDTO.PerformanceLogDTO> demerits = new ArrayList<>();

        // Resolve every logger's name once rather than per row.
        Set<String> loggerEmpNos = logsPage.getContent().stream()
                .map(EmpPerformanceLog::getManagerEmpNo)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Map<String, String> loggerNames = new HashMap<>();
        if (!loggerEmpNos.isEmpty()) {
            for (Object[] row : empMasterRepository.findEmpNamesByEmpNoIn(loggerEmpNos)) {
                if (row != null && row.length >= 2 && row[0] != null) {
                    loggerNames.put((String) row[0], (String) row[1]);
                }
            }
        }

        for (EmpPerformanceLog pl : logsPage.getContent()) {
            WorkerPromotionAnalyticsDTO.PerformanceLogDTO dto = WorkerPromotionAnalyticsDTO.PerformanceLogDTO.builder()
                    .id(pl.getId())
                    .logType(pl.getLogType())
                    .title(pl.getTitle())
                    .description(pl.getDescription())
                    .logDate(pl.getLogDate())
                    .managerEmpNo(pl.getManagerEmpNo())
                    .managerName(loggerNames.get(pl.getManagerEmpNo()))
                    .build();

            if ("MERIT".equalsIgnoreCase(pl.getLogType())) {
                merits.add(dto);
            } else if ("DEMERIT".equalsIgnoreCase(pl.getLogType())) {
                demerits.add(dto);
            }
        }

        // Calculate Intelligent Fit Score based on Work Management Performance Logs
        // A task day is a worked day; one rated Better (8+) is the counterpart of a machine day
        // where the person ran more than the grade expects.
        int totalWorkedDays = workHistory.size() + taskHistory.size();
        int highCapacityDays = taskBetterDays;
        for (WorkerPromotionAnalyticsDTO.DailyMachineWorkDTO dto : workHistory) {
            if ("High".equalsIgnoreCase(dto.getMachineCompareStatus())) {
                highCapacityDays++;
            }
        }

        double worthiness = 0.0;
        if (totalWorkedDays > 0) {
            worthiness = ((double) highCapacityDays / totalWorkedDays) * 100.0;
        }

        // Deduct penalty for active demerits
        if (!demerits.isEmpty()) {
            worthiness = Math.max(0.0, worthiness - (demerits.size() * 5.0));
        }

        BigDecimal worthinessPct = BigDecimal.valueOf(Math.min(100.0, Math.max(0.0, worthiness))).setScale(2, RoundingMode.HALF_UP);
        BigDecimal notRecommendedPct = BigDecimal.valueOf(100.00).subtract(worthinessPct);

        String recommendationStatus;
        String recommendationReason;
        if (worthinessPct.doubleValue() >= 85.0) {
            recommendationStatus = "HIGH_FIT";
            recommendationReason = "Consistent attendance (" + attendancePct + "%) and high operational efficiency (" + avgEfficiency + "%). Ready for grade promotion.";
        } else if (worthinessPct.doubleValue() >= 70.0) {
            recommendationStatus = "MODERATE_FIT";
            recommendationReason = "Acceptable attendance, but efficiency or machine capacity is slightly below target grade expectation. Floor review recommended.";
        } else {
            recommendationStatus = "NOT_RECOMMENDED";
            recommendationReason = "Critical deficit in 90-day attendance (" + attendancePct + "%) or efficiency benchmarks. Not recommended for upward promotion at this time.";
        }

        // Reporting hierarchy
        List<EmpReportingManager> rms = reportingManagerRepository.findByEmpNoOrderByPriorityAsc(empNo);
        String supEmpNo = "-";
        String supName = "-";
        String mgrEmpNo = "-";
        String mgrName = "-";

        if (!rms.isEmpty()) {
            EmpReportingManager rm1 = rms.get(0);
            if (rm1.getManager() != null) {
                supEmpNo = rm1.getManager().getEmpNo();
                supName = rm1.getManager().getEmpName();
            }
        }
        if (rms.size() > 1) {
            EmpReportingManager rm2 = rms.get(1);
            if (rm2.getManager() != null) {
                mgrEmpNo = rm2.getManager().getEmpNo();
                mgrName = rm2.getManager().getEmpName();
            }
        }

        return WorkerPromotionAnalyticsDTO.builder()
                .empNo(emp.getEmpNo())
                .empName(emp.getEmpName())
                .dateOfJoining(doj)
                .tenureText(tenureText)
                .departmentName(jd != null && jd.getDepartment() != null ? jd.getDepartment().getLookupValue() : "-")
                .divisionName(jd != null && jd.getDivision() != null ? jd.getDivision().getLookupValue() : "-")
                .branchName(jd != null && jd.getBranch() != null ? jd.getBranch().getBranchName() : "-")
                .currentGradeId(currentGrade != null ? currentGrade.getWorkGradeId() : null)
                .currentGradeName(currentGrade != null ? currentGrade.getGrade() : "-")
                .currentSkill(currentSkill)
                .currentBaseSalary(currentBaseSalary)
                .currentIncrement(currentIncrement)
                .currentTotalSalary(currentTotalSalary)
                .currentAdditionalGradeNames(currentAdditionalGradeNames)
                .totalCalendarDays(90)
                .expectedShifts(expectedShifts)
                .totalLoggedShifts(totalLoggedShifts)
                .presentDays(presentDays)
                .halfDays(halfDays)
                .workedHolidays(workedHolidays)
                .absentDays(absentDays)
                .attendancePercentage(attendancePct)
                .avgEfficiencyPercentage(avgEfficiency)
                .targetEfficiencyPercentage(targetEfficiency)
                .expectedMachineCount(expectedMachineCount)
                .avgActualMachineCount(avgActualMachines)
                .worthinessPercentage(worthinessPct)
                .notRecommendedPercentage(notRecommendedPct)
                .recommendationStatus(recommendationStatus)
                .recommendationReason(recommendationReason)
                .machineWorkHistory(workHistory)
                .taskWorkHistory(taskHistory)
                .avgTaskEfficiencyPercentage(avgTaskEfficiency)
                .taskDays(taskHistory.size())
                .merits(merits)
                .demerits(demerits)
                .supervisorEmpNo(supEmpNo)
                .supervisorName(supName)
                .managerEmpNo(mgrEmpNo)
                .managerName(mgrName)
                .build();
    }

    @Override
    @Transactional
    public WorkerPromotionResponseDTO createPromotionRequest(WorkerPromotionRequestDTO request, String currentUserEmpNo) {
        String empNo = request.getEmpNo();
        if (empNo == null || empNo.trim().isEmpty()) {
            throw new com.jeevantech.payroll.exception.ValidationException("Employee ID is required");
        }

        // Check for existing pending request
        Optional<EmpWorkerGradePromotion> existingPending = promotionRepository
                .findFirstByEmployee_EmpNoAndStatusIn(empNo, List.of("PENDING_SUPERVISOR", "PENDING_MANAGER", "PENDING_GM", "PENDING_MD"));
        if (existingPending.isPresent()) {
            throw new com.jeevantech.payroll.exception.ValidationException("A promotion request is already pending review for employee " + empNo);
        }

        EmpMaster emp = empMasterRepository.findById(empNo)
                .orElseThrow(() -> new EmployeeNotFoundException(empNo, "empNo"));

        MasterWorkGrade proposedGrade = masterWorkGradeRepository.findById(request.getProposedGradeId())
                .orElseThrow(() -> new ResourceNotFoundException("MasterWorkGrade", "id", request.getProposedGradeId()));

        // Current assignment snapshot
        Optional<EmpWorkGradeAssignment> currentAssignmentOpt = gradeAssignmentRepository.findByEmployeeEmpNo(empNo);
        EmpWorkGradeAssignment currentAssignment = currentAssignmentOpt.orElse(null);

        MasterWorkGrade currentGrade = currentAssignment != null ? currentAssignment.getWorkGrade() : proposedGrade;
        String currentSkill = currentAssignment != null ? currentAssignment.getSkill() : "Trainee";
        BigDecimal currentBaseSalary = currentGrade != null && currentGrade.getSalary() != null ? currentGrade.getSalary() : BigDecimal.ZERO;
        BigDecimal currentIncrement = currentAssignment != null && currentAssignment.getIncrementSalary() != null ? currentAssignment.getIncrementSalary() : BigDecimal.ZERO;
        BigDecimal currentTotalSalary = currentAssignment != null && currentAssignment.getTotalSalary() != null ? currentAssignment.getTotalSalary() : currentBaseSalary.add(currentIncrement);

        // Snapshot of the worker's additional (multiskill) grades at request time
        Set<MasterWorkGrade> currentAdditionalGrades = new HashSet<>();
        if (currentAssignment != null && currentAssignment.getAdditionalWorkGrades() != null) {
            currentAdditionalGrades = new HashSet<>(currentAssignment.getAdditionalWorkGrades());
        }

        // Proposed salary calculation
        BigDecimal proposedBaseSalary = proposedGrade.getSalary() != null ? proposedGrade.getSalary() : BigDecimal.ZERO;
        BigDecimal proposedIncrement = BigDecimal.ZERO;

        Set<MasterWorkGrade> additionalGrades = new HashSet<>();
        if ("Multiskill".equalsIgnoreCase(request.getProposedSkill())) {
            proposedIncrement = request.getIncrementSalary() != null ? request.getIncrementSalary() : BigDecimal.ZERO;
            if (request.getAdditionalWorkGradeIds() != null && !request.getAdditionalWorkGradeIds().isEmpty()) {
                additionalGrades = new HashSet<>(masterWorkGradeRepository.findAllById(request.getAdditionalWorkGradeIds()));
            }
        }

        BigDecimal proposedTotalSalary = proposedBaseSalary.add(proposedIncrement);

        // Pull analytics for frozen snapshot
        WorkerPromotionAnalyticsDTO analytics = getWorkerAnalytics(empNo);

        EmpWorkerGradePromotion promotion = EmpWorkerGradePromotion.builder()
                .employee(emp)
                .requestDate(LocalDate.now())
                .currentGrade(currentGrade)
                .proposedGrade(proposedGrade)
                .currentSkill(currentSkill)
                .proposedSkill(request.getProposedSkill())
                .currentBaseSalary(currentBaseSalary)
                .proposedBaseSalary(proposedBaseSalary)
                .currentIncrement(currentIncrement)
                .proposedIncrement(proposedIncrement)
                .currentTotalSalary(currentTotalSalary)
                .proposedTotalSalary(proposedTotalSalary)
                .additionalProposedWorkGrades(additionalGrades)
                .additionalCurrentWorkGrades(currentAdditionalGrades)
                .attendance90dPct(analytics.getAttendancePercentage())
                .totalLoggedShifts(analytics.getTotalLoggedShifts())
                .expectedShifts(analytics.getExpectedShifts())
                .avgEfficiency90d(analytics.getAvgEfficiencyPercentage())
                .worthinessPct(analytics.getWorthinessPercentage())
                .notRecommendedPct(analytics.getNotRecommendedPercentage())
                .recommendationStatus(analytics.getRecommendationStatus())
                // Raising the request IS the supervisor's sign-off.
                //
                // The creator is the supervisor, and their emp no, justification and timestamp are
                // recorded right here — so parking the request at PENDING_SUPERVISOR/L1 asked the
                // same person to sign off a second time on something they had just authored, and
                // the queue showed a "Supervisor Sign-off" button for a level that was already
                // satisfied. It starts at the Head of the Department instead.
                //
                // Level 1 remains a legal state: rows created before this change are still sitting
                // at PENDING_SUPERVISOR and must stay approvable.
                .status("PENDING_MANAGER")
                .currentLevel(2)
                .supervisorEmpNo(currentUserEmpNo)
                .supervisorNotes(request.getSupervisorNotes())
                .supervisorActionAt(LocalDateTime.now())
                .build();

        promotion = promotionRepository.save(promotion);
        log.info("Created worker grade promotion request ID {} for employee {}", promotion.getId(), empNo);

        return mapToResponse(promotion);
    }

    @Override
    @Transactional
    public WorkerPromotionResponseDTO processApproval(Long id, WorkerPromotionActionDTO action, String currentUserEmpNo, Set<String> roles) {
        EmpWorkerGradePromotion promotion = promotionRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("WorkerPromotion", "id", id));

        if (!promotion.getStatus().startsWith("PENDING_")) {
            throw new com.jeevantech.payroll.exception.ValidationException("Promotion request " + id + " is already in finalized status: " + promotion.getStatus());
        }

        int currentLevel = promotion.getCurrentLevel() != null ? promotion.getCurrentLevel() : 1;

        // Every stage of the chain owns its permission (V2_121): L1 APPROVE, L2 APPROVE_HOD,
        // L3 APPROVE_GM, L4 APPROVE_MD. The endpoint gate only proves the caller holds SOME
        // stage permission; the stage the record actually stands at must be theirs, or a
        // supervisor holding L1 could sign rows waiting on the HOD, the GM or the MD.
        String requiredAuthority = switch (currentLevel) {
            case 1 -> "WORKER_PROMOTION:APPROVE";
            case 2 -> "WORKER_PROMOTION:APPROVE_HOD";
            case 3 -> "WORKER_PROMOTION:APPROVE_GM";
            default -> "WORKER_PROMOTION:APPROVE_MD";
        };
        if (roles == null || !roles.contains(requiredAuthority)) {
            throw new AccessDeniedException(String.format(
                    "Sign-off at level %d (%s) requires %s",
                    currentLevel, levelName(currentLevel), requiredAuthority));
        }

        // No level may be acted on out of turn, and no level may be skipped.
        //
        // The record's current_level is the source of truth; action.level is what the screen
        // believed when the reviewer clicked. Previously nothing compared the two, so a reviewer
        // signing off as HOD on a request that was still awaiting its supervisor was silently
        // recorded AS the supervisor, with their remarks stored in supervisor_notes. The screen
        // then advanced to a level the record had never reached, and snapped back on the next
        // refresh. Rejecting the mismatch turns that silent corruption into a plain error.
        if (action.getLevel() != null && action.getLevel() != currentLevel) {
            throw new ValidationException(String.format(
                    "This request is awaiting %s (level %d). You tried to act at level %d. "
                            + "Reload the list to see its current stage — approval levels cannot be "
                            + "taken out of order or skipped.",
                    levelName(currentLevel), currentLevel, action.getLevel()));
        }

        boolean reject = "REJECT".equalsIgnoreCase(action.getAction());
        if ((action.getRevisedGradeId() != null || action.getRevisedIncrement() != null)
                && (currentLevel != 4 || reject)) {
            throw new ValidationException(
                    "The grade and the Multiskill increment can only be changed by the Managing Director when approving");
        }

        if (reject) {
            if (action.getRejectionReason() == null || action.getRejectionReason().trim().isEmpty()) {
                throw new com.jeevantech.payroll.exception.ValidationException("Rejection reason is mandatory when rejecting a promotion request");
            }
            promotion.setStatus("REJECTED");
            promotion.setRejectionReason(action.getRejectionReason());
            promotion.setRejectedBy(currentUserEmpNo);
            promotion.setRejectedAt(LocalDateTime.now());
            // Record the level explicitly. A rejection is not a sign-off, so we deliberately do
            // not stamp this level's ...ActionAt, and current_level is deliberately left where
            // it is. That left the dossier screen inferring the rejecting level from whichever
            // ...ActionAt timestamps existed — which names the last level that APPROVED, always
            // one below the level that actually rejected (an MD rejection at L4 read as L3).
            promotion.setRejectedAtLevel(currentLevel);
            promotion = promotionRepository.save(promotion);
            log.info("Worker grade promotion request ID {} rejected by {} at level {} ({})",
                    id, currentUserEmpNo, currentLevel, levelName(currentLevel));
            return mapToResponse(promotion);
        }

        // Handle APPROVE across 4 levels (level already validated above)
        if (currentLevel == 1) { // Supervisor Approved -> Forward to Manager
            promotion.setSupervisorEmpNo(currentUserEmpNo);
            promotion.setSupervisorNotes(action.getNotes());
            promotion.setSupervisorActionAt(LocalDateTime.now());
            promotion.setCurrentLevel(2);
            promotion.setStatus("PENDING_MANAGER");
            log.info("Promotion ID {} approved by Supervisor {}, now PENDING_MANAGER", id, currentUserEmpNo);

        } else if (currentLevel == 2) { // Manager Approved -> Forward to GM
            promotion.setManagerEmpNo(currentUserEmpNo);
            promotion.setManagerNotes(action.getNotes());
            promotion.setManagerActionAt(LocalDateTime.now());
            promotion.setCurrentLevel(3);
            promotion.setStatus("PENDING_GM");
            log.info("Promotion ID {} approved by Manager {}, now PENDING_GM", id, currentUserEmpNo);

        } else if (currentLevel == 3) { // GM Approved -> Forward to MD
            promotion.setGmEmpNo(currentUserEmpNo);
            promotion.setGmNotes(action.getNotes());
            promotion.setGmActionAt(LocalDateTime.now());
            promotion.setCurrentLevel(4);
            promotion.setStatus("PENDING_MD");
            log.info("Promotion ID {} approved by GM {}, now PENDING_MD", id, currentUserEmpNo);

        } else if (currentLevel == 4) { // MD Final Approval -> Apply Grade & Wage Update
            applyMdRevision(promotion, action);
            promotion.setMdEmpNo(currentUserEmpNo);
            promotion.setMdNotes(action.getNotes());
            promotion.setMdActionAt(LocalDateTime.now());
            promotion.setStatus("APPROVED");

            // Apply update to emp_grade_assignment
            applyGradePromotionToWorker(promotion);
            log.info("Promotion ID {} fully APPROVED by MD {}, grade assignment updated!", id, currentUserEmpNo);
        }

        promotion = promotionRepository.save(promotion);
        return mapToResponse(promotion);
    }

    /** Human-readable name of a workflow level, for error messages and audit text. */
    private String levelName(int level) {
        switch (level) {
            case 1:  return "Supervisor sign-off";
            case 2:  return "Head of the Department review";
            case 3:  return "General Manager review";
            case 4:  return "Managing Director approval";
            default: return "level " + level;
        }
    }

    /**
     * The MD's changes to the grade and the Multiskill increment. The wage is worked out here from the
     * grade master, never taken from the client, and what was proposed is kept in the original fields.
     */
    private void applyMdRevision(EmpWorkerGradePromotion promotion, WorkerPromotionActionDTO action) {
        MasterWorkGrade proposed = promotion.getProposedGrade();
        BigDecimal proposedIncrement = promotion.getProposedIncrement() != null
                ? promotion.getProposedIncrement() : BigDecimal.ZERO;

        boolean gradeChanged = action.getRevisedGradeId() != null
                && !action.getRevisedGradeId().equals(proposed.getWorkGradeId());
        boolean incrementChanged = action.getRevisedIncrement() != null
                && action.getRevisedIncrement().compareTo(proposedIncrement) != 0;
        if (!gradeChanged && !incrementChanged) {
            return;
        }

        MasterWorkGrade grade = proposed;
        BigDecimal base = promotion.getProposedBaseSalary() != null
                ? promotion.getProposedBaseSalary() : BigDecimal.ZERO;
        if (gradeChanged) {
            grade = masterWorkGradeRepository.findById(action.getRevisedGradeId())
                    .orElseThrow(() -> new ResourceNotFoundException("MasterWorkGrade", "id", action.getRevisedGradeId()));
            if (!Integer.valueOf(1).equals(grade.getIsActive())) {
                throw new ValidationException("Grade " + grade.getGrade() + " is not active. Select another grade.");
            }
            if (grade.getSalary() == null || grade.getSalary().signum() <= 0) {
                throw new ValidationException("Grade " + grade.getGrade() + " has no daily wage set. Select another grade.");
            }
            boolean alreadyAdditional = promotion.getAdditionalProposedWorkGrades() != null
                    && promotion.getAdditionalProposedWorkGrades().stream()
                            .anyMatch(g -> action.getRevisedGradeId().equals(g.getWorkGradeId()));
            if (alreadyAdditional) {
                throw new ValidationException("Grade " + grade.getGrade()
                        + " is already one of this worker's additional grades. Select another grade.");
            }
            base = grade.getSalary();
        }

        BigDecimal increment = proposedIncrement;
        if (incrementChanged) {
            if (!"Multiskill".equalsIgnoreCase(promotion.getProposedSkill())) {
                throw new ValidationException("The increment can only be changed for a Multiskill worker");
            }
            if (action.getRevisedIncrement().signum() < 0) {
                throw new ValidationException("The Multiskill increment cannot be negative");
            }
            increment = action.getRevisedIncrement().setScale(2, RoundingMode.HALF_UP);
        }

        promotion.setOriginalGrade(proposed);
        promotion.setOriginalIncrement(proposedIncrement);
        promotion.setOriginalTotalSalary(promotion.getProposedTotalSalary());

        promotion.setProposedGrade(grade);
        promotion.setProposedBaseSalary(base);
        promotion.setProposedIncrement(increment);
        promotion.setProposedTotalSalary(base.add(increment));
        log.info("Promotion ID {} changed by MD at final approval: grade {} -> {}, increment {} -> {}",
                promotion.getId(), proposed.getGrade(), grade.getGrade(), proposedIncrement, increment);
    }

    private void applyGradePromotionToWorker(EmpWorkerGradePromotion promotion) {
        String empNo = promotion.getEmployee().getEmpNo();
        Optional<EmpWorkGradeAssignment> existingOpt = gradeAssignmentRepository.findByEmployeeEmpNo(empNo);

        EmpWorkGradeAssignment assignment;
        if (existingOpt.isPresent()) {
            assignment = existingOpt.get();
        } else {
            assignment = EmpWorkGradeAssignment.builder()
                    .employee(promotion.getEmployee())
                    .build();
        }

        assignment.setWorkGrade(promotion.getProposedGrade());
        assignment.setSkill(promotion.getProposedSkill());
        assignment.setEffectiveDate(promotion.getRequestDate() != null ? promotion.getRequestDate() : LocalDate.now());
        assignment.setStatus("ACTIVE");
        assignment.setIncrementSalary(promotion.getProposedIncrement());
        assignment.setTotalSalary(promotion.getProposedTotalSalary());

        if (promotion.getAdditionalProposedWorkGrades() != null && !promotion.getAdditionalProposedWorkGrades().isEmpty()) {
            if (assignment.getAdditionalWorkGrades() == null) {
                assignment.setAdditionalWorkGrades(new HashSet<>(promotion.getAdditionalProposedWorkGrades()));
            } else {
                assignment.getAdditionalWorkGrades().clear();
                assignment.getAdditionalWorkGrades().addAll(promotion.getAdditionalProposedWorkGrades());
            }
        } else if (assignment.getAdditionalWorkGrades() != null) {
            assignment.getAdditionalWorkGrades().clear();
        }

        gradeAssignmentRepository.save(assignment);
    }

    @Override
    @Transactional(readOnly = true)
    public WorkerPromotionResponseDTO getPromotionById(Long id) {
        EmpWorkerGradePromotion promotion = promotionRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("WorkerPromotion", "id", id));
        return mapToResponse(promotion);
    }

    @Override
    @Transactional(readOnly = true)
    public Page<WorkerPromotionResponseDTO> searchPromotions(String search, String status, Integer level, Integer branchId, Integer departmentId, Integer divisionId, Pageable pageable) {
        Page<EmpWorkerGradePromotion> page = promotionRepository.searchPromotions(search, status, level, branchId, departmentId, divisionId, pageable);

        // Resolve every approver name on the page up front. Four approvers per row resolved
        // individually would be four round trips per row.
        Map<String, String> approverNames = resolveApproverNames(page.getContent());
        return page.map(p -> mapToResponse(p, approverNames));
    }

    @Override
    @Transactional(readOnly = true)
    public WorkerPromotionSummaryDTO getSummaryCounts() {
        long total = promotionRepository.count();
        long pending = promotionRepository.countPending();
        long approved = promotionRepository.countByStatus("APPROVED");
        long rejected = promotionRepository.countByStatus("REJECTED");

        return WorkerPromotionSummaryDTO.builder()
                .totalRequests(total)
                .pendingApprovals(pending)
                .approved(approved)
                .rejected(rejected)
                .build();
    }

    /**
     * Employee number to name for every approver referenced by these promotions, in one query.
     */
    private Map<String, String> resolveApproverNames(List<EmpWorkerGradePromotion> promotions) {
        Set<String> empNos = new HashSet<>();
        for (EmpWorkerGradePromotion p : promotions) {
            if (p.getSupervisorEmpNo() != null) empNos.add(p.getSupervisorEmpNo());
            if (p.getManagerEmpNo() != null)    empNos.add(p.getManagerEmpNo());
            if (p.getGmEmpNo() != null)         empNos.add(p.getGmEmpNo());
            if (p.getMdEmpNo() != null)         empNos.add(p.getMdEmpNo());
            if (p.getRejectedBy() != null)      empNos.add(p.getRejectedBy());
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

    private WorkerPromotionResponseDTO mapToResponse(EmpWorkerGradePromotion p) {
        return mapToResponse(p, resolveApproverNames(List.of(p)));
    }

    private WorkerPromotionResponseDTO mapToResponse(EmpWorkerGradePromotion p, Map<String, String> approverNames) {
        EmpMaster emp = p.getEmployee();
        EmpJobDetail jd = emp.getJobDetail();

        String tenure = "-";
        if (jd != null && jd.getDateOfJoining() != null) {
            long days = ChronoUnit.DAYS.between(jd.getDateOfJoining(), LocalDate.now());
            tenure = (days / 365) + " yr " + ((days % 365) / 30) + " mos";
        }

        List<Integer> additionalIds = new ArrayList<>();
        List<String> additionalNames = new ArrayList<>();
        if (p.getAdditionalProposedWorkGrades() != null) {
            for (MasterWorkGrade wg : p.getAdditionalProposedWorkGrades()) {
                additionalIds.add(wg.getWorkGradeId());
                additionalNames.add(wg.getGrade());
            }
        }

        List<Integer> currentAdditionalIds = new ArrayList<>();
        List<String> currentAdditionalNames = new ArrayList<>();
        if (p.getAdditionalCurrentWorkGrades() != null && !p.getAdditionalCurrentWorkGrades().isEmpty()) {
            for (MasterWorkGrade wg : p.getAdditionalCurrentWorkGrades()) {
                currentAdditionalIds.add(wg.getWorkGradeId());
                currentAdditionalNames.add(wg.getGrade());
            }
        } else if (p.getStatus() != null && p.getStatus().startsWith("PENDING_")) {
            // Legacy requests created before the current-grade snapshot existed:
            // while still under review, reflect the worker's live additional grades.
            gradeAssignmentRepository.findByEmployeeEmpNo(emp.getEmpNo()).ifPresent(live -> {
                if (live.getAdditionalWorkGrades() != null) {
                    for (MasterWorkGrade wg : live.getAdditionalWorkGrades()) {
                        currentAdditionalIds.add(wg.getWorkGradeId());
                        currentAdditionalNames.add(wg.getGrade());
                    }
                }
            });
        }

        return WorkerPromotionResponseDTO.builder()
                .id(p.getId())
                .empNo(emp.getEmpNo())
                .empName(emp.getEmpName())
                .dateOfJoining(jd != null ? jd.getDateOfJoining() : null)
                .tenureText(tenure)
                .departmentName(jd != null && jd.getDepartment() != null ? jd.getDepartment().getLookupValue() : "-")
                .divisionName(jd != null && jd.getDivision() != null ? jd.getDivision().getLookupValue() : "-")
                .branchName(jd != null && jd.getBranch() != null ? jd.getBranch().getBranchName() : "-")
                .requestDate(p.getRequestDate())
                .currentGradeId(p.getCurrentGrade() != null ? p.getCurrentGrade().getWorkGradeId() : null)
                .currentGradeName(p.getCurrentGrade() != null ? p.getCurrentGrade().getGrade() : "-")
                .currentSkill(p.getCurrentSkill())
                .currentBaseSalary(p.getCurrentBaseSalary())
                .currentIncrement(p.getCurrentIncrement())
                .currentTotalSalary(p.getCurrentTotalSalary())
                .currentAdditionalGradeIds(currentAdditionalIds)
                .currentAdditionalGradeNames(currentAdditionalNames)
                .proposedGradeId(p.getProposedGrade() != null ? p.getProposedGrade().getWorkGradeId() : null)
                .proposedGradeName(p.getProposedGrade() != null ? p.getProposedGrade().getGrade() : "-")
                .proposedSkill(p.getProposedSkill())
                .proposedBaseSalary(p.getProposedBaseSalary())
                .proposedIncrement(p.getProposedIncrement())
                .proposedTotalSalary(p.getProposedTotalSalary())
                .additionalProposedGradeIds(additionalIds)
                .additionalProposedGradeNames(additionalNames)
                .attendance90dPct(p.getAttendance90dPct())
                .totalLoggedShifts(p.getTotalLoggedShifts())
                .expectedShifts(p.getExpectedShifts())
                .avgEfficiency90d(p.getAvgEfficiency90d())
                .worthinessPct(p.getWorthinessPct())
                .notRecommendedPct(p.getNotRecommendedPct())
                .recommendationStatus(p.getRecommendationStatus())
                .status(p.getStatus())
                .currentLevel(p.getCurrentLevel())
                .rejectionReason(p.getRejectionReason())
                .rejectedBy(p.getRejectedBy())
                .rejectedAt(p.getRejectedAt())
                .rejectedAtLevel(p.getRejectedAtLevel())
                .rejectedByName(approverNames.get(p.getRejectedBy()))
                .supervisorEmpNo(p.getSupervisorEmpNo())
                .supervisorName(approverNames.get(p.getSupervisorEmpNo()))
                .supervisorNotes(p.getSupervisorNotes())
                .supervisorActionAt(p.getSupervisorActionAt())
                .managerEmpNo(p.getManagerEmpNo())
                .managerName(approverNames.get(p.getManagerEmpNo()))
                .managerNotes(p.getManagerNotes())
                .managerActionAt(p.getManagerActionAt())
                .gmEmpNo(p.getGmEmpNo())
                .gmName(approverNames.get(p.getGmEmpNo()))
                .gmNotes(p.getGmNotes())
                .gmActionAt(p.getGmActionAt())
                .mdEmpNo(p.getMdEmpNo())
                .mdName(approverNames.get(p.getMdEmpNo()))
                .mdNotes(p.getMdNotes())
                .mdActionAt(p.getMdActionAt())
                .originalGradeName(p.getOriginalGrade() != null ? p.getOriginalGrade().getGrade() : null)
                .originalIncrement(p.getOriginalIncrement())
                .originalTotalSalary(p.getOriginalTotalSalary())
                .build();
    }
}
