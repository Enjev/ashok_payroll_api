package com.jeevantech.payroll.service.system;

import com.jeevantech.payroll.dto.system.JobHealthResponseDTO;
import com.jeevantech.payroll.dto.system.JobRunResponseDTO;
import com.jeevantech.payroll.dto.system.SchedulerInfoDTO;
import com.jeevantech.payroll.entity.auth.AuthUser;
import com.jeevantech.payroll.entity.employee.EmpMaster;
import com.jeevantech.payroll.entity.system.JobRun;
import com.jeevantech.payroll.repository.auth.AuthUserRepository;
import com.jeevantech.payroll.repository.system.JobRunRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import jakarta.annotation.PostConstruct;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class JobRunService {

    private final JobRunRepository jobRunRepository;
    private final AuthUserRepository authUserRepository;
    private final NotificationService notificationService;

    @Value("${payroll.scheduling.daily-attendance-cron:0 30 8 * * *}")
    private String dailyAttendanceCron;

    @Value("${payroll.scheduling.monthly-consolidation-cron:0 30 9 1 * *}")
    private String monthlyConsolidationCron;

    @Value("${payroll.scheduling.shift-rotation-cron:0 30 0 * * *}")
    private String shiftRotationCron;

    @Value("${payroll.scheduling.resignation-inactivation-cron:0 0 1 * * *}")
    private String resignationInactivationCron;

    @Value("${payroll.scheduling.enabled:true}")
    private boolean schedulingEnabled;

    /**
     * How long a row may sit in RUNNING before the reaper treats it as an orphan. Must be
     * comfortably longer than the slowest legitimate job, and longer than a rolling deploy,
     * so a job that is genuinely still working on another instance is never reaped.
     */
    @Value("${app.jobs.stale-run-timeout-hours:12}")
    private int staleRunTimeoutHours;

    /**
     * Fails off job rows left RUNNING by a process that died.
     */
    @PostConstruct
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void reapStaleRuns() {
        LocalDateTime cutoff = LocalDateTime.now().minusHours(staleRunTimeoutHours);
        List<JobRun> stale = jobRunRepository.findStaleRunning(cutoff);
        if (stale.isEmpty()) {
            return;
        }
        for (JobRun run : stale) {
            run.setStatus("FAILED");
            run.setFinishedAt(LocalDateTime.now());
            String note = "Marked FAILED on startup: still RUNNING after " + staleRunTimeoutHours
                    + "h, so the process that owned it is gone.";
            run.setRemarks(run.getRemarks() == null ? note : run.getRemarks() + "\n" + note);
        }
        jobRunRepository.saveAll(stale);
        log.warn("Reaped {} orphaned RUNNING job run(s) older than {}h", stale.size(), staleRunTimeoutHours);
    }

    /**
     * Attempts to acquire a lock for a background job by inserting a RUNNING row.
     * Uses REQUIRES_NEW to ensure the lock is committed immediately, before the job starts.
     * Throws an exception if the job is already running for this period.
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public JobRun startJobRun(String jobType, String period, String triggerType, String empNo) {
        log.info("Attempting to start job run: type={}, period={}", jobType, period);

        // Auto-recover if an existing run has been stuck in RUNNING for > 15 minutes (e.g., killed server)
        jobRunRepository.findByJobTypeAndPeriodAndStatus(jobType, period, "RUNNING").ifPresent(existing -> {
            if (existing.getStartedAt() != null && existing.getStartedAt().isBefore(LocalDateTime.now().minusMinutes(15))) {
                existing.setStatus("FAILED");
                existing.setFinishedAt(LocalDateTime.now());
                existing.setRemarks("Marked FAILED: superseded by re-run after 15+ minutes in RUNNING state.");
                jobRunRepository.saveAndFlush(existing);
                log.warn("Auto-reaped stuck RUNNING job #{} for type={}, period={}", existing.getId(), jobType, period);
            }
        });

        EmpMaster triggeredBy = null;
        String triggeredBySupport = null;
        if (empNo != null && !"SYSTEM".equals(empNo)) {
            Optional<AuthUser> userOpt = authUserRepository.findByUsername(empNo);
            if (userOpt.isPresent()) {
                triggeredBy = userOpt.get().getEmployee();
                triggeredBySupport = userOpt.get().supportSignature();
            }
        }

        JobRun run = JobRun.builder()
                .jobType(jobType)
                .period(period)
                .status("RUNNING")
                .triggerType(triggerType)
                .triggeredBy(triggeredBy)
                .triggeredBySupport(triggeredBySupport)
                .startedAt(LocalDateTime.now())
                .employeesTotal(0)
                .employeesOk(0)
                .employeesFailed(0)
                .employeesSkipped(0)
                .build();

        try {
            return jobRunRepository.saveAndFlush(run);
        } catch (DataIntegrityViolationException e) {
            // The lock is a unique index on (job_type, period) WHERE status = 'RUNNING', so a
            // violation USUALLY means a run is in progress — but not always. A label too long for
            // the column raised the same exception and was reported as "already running", which hid
            // the real fault. Say "already running" only when a running row actually exists.
            if (jobRunRepository.findByJobTypeAndPeriodAndStatus(jobType, period, "RUNNING").isPresent()) {
                log.warn("Job already running: type={}, period={}", jobType, period);
                throw new com.jeevantech.payroll.exception.JobAlreadyRunningException(
                        "A job of type '" + jobType + "' is already running for period '" + period + "'.");
            }
            log.error("Could not record job run type={} period={}: {}", jobType, period,
                    e.getMostSpecificCause().getMessage(), e);
            throw new IllegalStateException("The job could not be started. Please try again, or contact support if it keeps failing.");
        }
    }

    /**
     * Updates real-time progress of a running job.
     * Uses REQUIRES_NEW so the progress is immediately committed to the database and readable by polling clients.
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void updateJobProgress(Long runId, int total, int ok, int failed) {
        if (runId == null) return;
        jobRunRepository.findById(runId).ifPresent(run -> {
            run.setEmployeesTotal(total);
            run.setEmployeesOk(ok);
            run.setEmployeesFailed(failed);
            jobRunRepository.saveAndFlush(run);
        });
    }

    /**
     * Marks the job as completed or failed and records the statistics.
     * Uses REQUIRES_NEW to ensure the update commits even if the calling transaction rolls back.
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void finishJobRun(Long runId, String status, int total, int ok, int failed, int skipped, String remarks) {
        log.info("Finishing job run #{}: status={}, total={}, ok={}, failed={}, skipped={}", 
                 runId, status, total, ok, failed, skipped);
                 
        jobRunRepository.findById(runId).ifPresent(run -> {
            run.setStatus(status);
            run.setFinishedAt(LocalDateTime.now());
            run.setEmployeesTotal(total);
            run.setEmployeesOk(ok);
            run.setEmployeesFailed(failed);
            run.setEmployeesSkipped(skipped);
            
            // Append remarks safely
            if (remarks != null && !remarks.isEmpty()) {
                String existing = run.getRemarks();
                run.setRemarks(existing == null ? remarks : existing + "\n" + remarks);
            }
            
            jobRunRepository.saveAndFlush(run);

            // Send in-app notification to all admins
            String title = "Batch Job " + ("COMPLETED".equals(status) ? "Successful" : "Failed");
            String msg = String.format("Job '%s' for period '%s' finished with status %s. Processed: %d, Failed: %d.", 
                                       run.getJobType(), run.getPeriod(), status, ok, failed);
            notificationService.notifyAdmins(title, msg, null);
        });
    }

    /**
     * Get paginated and filtered job runs.
     */
    @Transactional(readOnly = true)
    public Page<JobRunResponseDTO> getFilteredJobs(String jobType, String status, String triggerType, String period, Pageable pageable) {
        String sanitizedJobType = (jobType != null && !jobType.isBlank()) ? jobType.trim() : null;
        String sanitizedStatus = (status != null && !status.isBlank()) ? status.trim() : null;
        String sanitizedTriggerType = (triggerType != null && !triggerType.isBlank()) ? triggerType.trim() : null;
        String sanitizedPeriod = (period != null && !period.isBlank()) ? period.trim() : null;

        return jobRunRepository.findFilteredJobs(sanitizedJobType, sanitizedStatus, sanitizedTriggerType, sanitizedPeriod, pageable)
                .map(this::toResponseDTO);
    }

    /**
     * Get detailed job run by ID.
     */
    @Transactional(readOnly = true)
    public Optional<JobRunResponseDTO> getJobRunById(Long id) {
        return jobRunRepository.findById(id).map(this::toResponseDTO);
    }

    /**
     * Get latest run summary for a specific date or period.
     */
    @Transactional(readOnly = true)
    public Optional<JobRunResponseDTO> getLatestRunByPeriod(String jobType, String period) {
        if (jobType != null && !jobType.isBlank()) {
            return jobRunRepository.findFirstByJobTypeAndPeriodOrderByStartedAtDesc(jobType, period)
                    .map(this::toResponseDTO);
        }
        return jobRunRepository.findFirstByPeriodOrderByStartedAtDesc(period)
                .map(this::toResponseDTO);
    }

    /**
     * Build health and overview statistics for the Cron Dashboard.
     */
    @Transactional(readOnly = true)
    public JobHealthResponseDTO getSystemJobHealth() {
        LocalDateTime startOfToday = LocalDate.now().atStartOfDay();
        LocalDateTime endOfToday = LocalDate.now().atTime(LocalTime.MAX);

        long totalToday = jobRunRepository.countByStartedAtBetween(startOfToday, endOfToday);
        long successToday = jobRunRepository.countByStatusAndStartedAtBetween("COMPLETED", startOfToday, endOfToday);
        long failedToday = jobRunRepository.countByStatusAndStartedAtBetween("FAILED", startOfToday, endOfToday);
        long runningCount = jobRunRepository.countByStatus("RUNNING");

        double successRate = totalToday > 0 ? ((double) successToday / totalToday) * 100.0 : 100.0;

        String systemStatus = "HEALTHY";
        if (failedToday > 0 && failedToday >= (totalToday / 2)) {
            systemStatus = "DEGRADED";
        } else if (runningCount > 0) {
            systemStatus = "RUNNING";
        }

        List<JobRunResponseDTO> recentRuns = jobRunRepository.findTop50ByOrderByStartedAtDesc().stream()
                .limit(10)
                .map(this::toResponseDTO)
                .collect(Collectors.toList());

        List<SchedulerInfoDTO> schedulers = new ArrayList<>();

        // 1. Daily Attendance Processing
        Optional<JobRun> lastDaily = jobRunRepository.findFirstByJobTypeOrderByStartedAtDesc("ATTENDANCE_DAILY");
        schedulers.add(SchedulerInfoDTO.builder()
                .jobType("ATTENDANCE_DAILY")
                .name("Daily Attendance Engine")
                .cronExpression(dailyAttendanceCron)
                .humanSchedule("Daily at 08:30 AM")
                .description("Calculates daily punches, overtime, and flags absences for the previous day")
                .enabled(schedulingEnabled)
                .lastRunStatus(lastDaily.map(JobRun::getStatus).orElse("NEVER_RUN"))
                .lastRunTime(lastDaily.map(JobRun::getStartedAt).orElse(null))
                .lastPeriod(lastDaily.map(JobRun::getPeriod).orElse(null))
                .build());

        // 2. Shift Rotation Engine
        Optional<JobRun> lastRotation = jobRunRepository.findFirstByJobTypeOrderByStartedAtDesc("SHIFT_ROTATION");
        schedulers.add(SchedulerInfoDTO.builder()
                .jobType("SHIFT_ROTATION")
                .name("Shift Rotation Engine")
                .cronExpression(shiftRotationCron)
                .humanSchedule("Daily at 12:30 AM")
                .description("Rotates employee shifts based on pattern schedules before morning punches")
                .enabled(schedulingEnabled)
                .lastRunStatus(lastRotation.map(JobRun::getStatus).orElse("NEVER_RUN"))
                .lastRunTime(lastRotation.map(JobRun::getStartedAt).orElse(null))
                .lastPeriod(lastRotation.map(JobRun::getPeriod).orElse(null))
                .build());

        // 3. Monthly Attendance Consolidation
        Optional<JobRun> lastMonthly = jobRunRepository.findFirstByJobTypeOrderByStartedAtDesc("ATTENDANCE_MONTHLY_CONSOLIDATION");
        schedulers.add(SchedulerInfoDTO.builder()
                .jobType("ATTENDANCE_MONTHLY_CONSOLIDATION")
                .name("Monthly Attendance Consolidation")
                .cronExpression(monthlyConsolidationCron)
                .humanSchedule("1st of every month at 09:30 AM")
                .description("Aggregates previous month's daily attendance records into draft monthly summaries")
                .enabled(schedulingEnabled)
                .lastRunStatus(lastMonthly.map(JobRun::getStatus).orElse("NEVER_RUN"))
                .lastRunTime(lastMonthly.map(JobRun::getStartedAt).orElse(null))
                .lastPeriod(lastMonthly.map(JobRun::getPeriod).orElse(null))
                .build());

        // 4. Password Reset Token Purge
        schedulers.add(SchedulerInfoDTO.builder()
                .jobType("TOKEN_CLEANUP")
                .name("Password Reset Token Cleanup")
                .cronExpression("0 0 2 * * *")
                .humanSchedule("Daily at 02:00 AM")
                .description("Purges expired password reset tokens from database")
                .enabled(true)
                .lastRunStatus("SCHEDULED")
                .lastRunTime(null)
                .lastPeriod(null)
                .build());

        // 5. Resignation Inactivation
        Optional<JobRun> lastResignationInactivation = jobRunRepository.findFirstByJobTypeOrderByStartedAtDesc("RESIGNATION_INACTIVATION");
        schedulers.add(SchedulerInfoDTO.builder()
                .jobType("RESIGNATION_INACTIVATION")
                .name("Resignation Inactivation")
                .cronExpression(resignationInactivationCron)
                .humanSchedule("Daily at 01:00 AM")
                .description("Inactivates employees whose approved resignation has a last working day in the past")
                .enabled(schedulingEnabled)
                .lastRunStatus(lastResignationInactivation.map(JobRun::getStatus).orElse("NEVER_RUN"))
                .lastRunTime(lastResignationInactivation.map(JobRun::getStartedAt).orElse(null))
                .lastPeriod(lastResignationInactivation.map(JobRun::getPeriod).orElse(null))
                .build());

        return JobHealthResponseDTO.builder()
                .status(systemStatus)
                .serverTime(LocalDateTime.now())
                .totalRunsToday(totalToday)
                .successRunsToday(successToday)
                .failedRunsToday(failedToday)
                .runningJobsCount(runningCount)
                .successRatePercent(Math.round(successRate * 100.0) / 100.0)
                .schedulers(schedulers)
                .recentRuns(recentRuns)
                .build();
    }

    /**
     * Map Entity to Response DTO.
     */
    public JobRunResponseDTO toResponseDTO(JobRun run) {
        if (run == null) return null;

        Long durationSeconds = null;
        if (run.getStartedAt() != null && run.getFinishedAt() != null) {
            durationSeconds = Duration.between(run.getStartedAt(), run.getFinishedAt()).getSeconds();
        } else if (run.getStartedAt() != null && "RUNNING".equals(run.getStatus())) {
            durationSeconds = Duration.between(run.getStartedAt(), LocalDateTime.now()).getSeconds();
        }

        String triggeredByName = "SYSTEM";
        if (run.getTriggeredBy() != null) {
            triggeredByName = run.getTriggeredBy().getEmpName() != null 
                    ? run.getTriggeredBy().getEmpName() + " (" + run.getTriggeredBy().getEmpNo() + ")"
                    : run.getTriggeredBy().getEmpNo();
        } else if (run.getTriggeredBySupport() != null) {
            triggeredByName = run.getTriggeredBySupport();
        }

        return JobRunResponseDTO.builder()
                .id(run.getId())
                .jobType(run.getJobType())
                .period(run.getPeriod())
                .status(run.getStatus())
                .triggerType(run.getTriggerType())
                .triggeredBy(triggeredByName)
                .startedAt(run.getStartedAt())
                .finishedAt(run.getFinishedAt())
                .durationSeconds(durationSeconds)
                .employeesTotal(run.getEmployeesTotal() != null ? run.getEmployeesTotal() : 0)
                .employeesOk(run.getEmployeesOk() != null ? run.getEmployeesOk() : 0)
                .employeesFailed(run.getEmployeesFailed() != null ? run.getEmployeesFailed() : 0)
                .employeesSkipped(run.getEmployeesSkipped() != null ? run.getEmployeesSkipped() : 0)
                .remarks(run.getRemarks())
                .resultStorageKey(run.getResultStorageKey())
                .build();
    }
}
