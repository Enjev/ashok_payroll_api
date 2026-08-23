package com.jeevantech.payroll.service.system;

import com.jeevantech.payroll.entity.auth.AuthUser;
import com.jeevantech.payroll.entity.employee.EmpMaster;
import com.jeevantech.payroll.entity.system.JobRun;
import com.jeevantech.payroll.repository.auth.AuthUserRepository;
import com.jeevantech.payroll.repository.system.JobRunRepository;
import com.jeevantech.payroll.service.system.NotificationService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import jakarta.annotation.PostConstruct;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

@Slf4j
@Service
@RequiredArgsConstructor
public class JobRunService {

    private final JobRunRepository jobRunRepository;
    private final AuthUserRepository authUserRepository;
    private final NotificationService notificationService;

    /**
     * How long a row may sit in RUNNING before the reaper treats it as an orphan. Must be
     * comfortably longer than the slowest legitimate job, and longer than a rolling deploy,
     * so a job that is genuinely still working on another instance is never reaped.
     */
    @Value("${app.jobs.stale-run-timeout-hours:12}")
    private int staleRunTimeoutHours;

    /**
     * Fails off job rows left RUNNING by a process that died.
     *
     * <p>A row goes RUNNING before the work starts and is updated when it ends, so a crash,
     * OOM or redeploy mid-run strands it. That matters beyond tidiness: the partial unique
     * index on (job_type, period) WHERE status = 'RUNNING' is the lock, so one stranded row
     * blocks that job type from ever starting again. Reaping at startup is the natural
     * place — this process is by definition not the one that stranded them.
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

        EmpMaster triggeredBy = null;
        if (empNo != null && !"SYSTEM".equals(empNo)) {
            Optional<AuthUser> userOpt = authUserRepository.findByUsername(empNo);
            if (userOpt.isPresent()) {
                triggeredBy = userOpt.get().getEmployee();
            }
        }

        JobRun run = JobRun.builder()
                .jobType(jobType)
                .period(period)
                .status("RUNNING")
                .triggerType(triggerType)
                .triggeredBy(triggeredBy)
                .startedAt(LocalDateTime.now())
                .build();

        try {
            return jobRunRepository.saveAndFlush(run);
        } catch (DataIntegrityViolationException e) {
            log.warn("Job already running: type={}, period={}", jobType, period);
            throw new IllegalStateException("A job of type '" + jobType + "' is already running for period '" + period + "'.");
        }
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
            String msg = String.format("Job '%s' for period '%s' finished with status %s. Employees Processed: %d, Failed: %d.", 
                                       run.getJobType(), run.getPeriod(), status, ok, failed);
            notificationService.notifyAdmins(title, msg, null);
        });
    }
}
