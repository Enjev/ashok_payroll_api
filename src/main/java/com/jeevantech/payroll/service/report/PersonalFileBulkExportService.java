package com.jeevantech.payroll.service.report;

import com.jeevantech.payroll.dto.response.report.PersonalFileBulkJobResponse;
import com.jeevantech.payroll.entity.system.JobRun;
import com.jeevantech.payroll.exception.ResourceNotFoundException;
import com.jeevantech.payroll.repository.system.JobRunRepository;
import com.jeevantech.payroll.service.storage.FileStorageService;
import com.jeevantech.payroll.service.system.JobRunService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;

/**
 * Bulk personal-file export — queueing and progress.
 *
 * <p>Asynchronous, unlike the single-employee path. One report is about a second end-to-end,
 * fine to serve inline; a run across the whole workforce is minutes, well past any HTTP or
 * proxy timeout. So this starts a tracked job and returns its id, and the client polls.
 * {@link PersonalFileBulkExportRunner} does the work.
 *
 * <p>Progress and locking reuse {@code sys_job_run}, which already carries per-employee
 * ok/failed/skipped counters and a partial unique index on (job_type, period) WHERE
 * status='RUNNING' acting as a distributed lock, so two overlapping runs can't start.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PersonalFileBulkExportService {

    static final String JOB_TYPE = "PERSONAL_FILE_BULK_EXPORT";

    /**
     * sys_job_run's lock is on (job_type, period). There's no payroll period here, so the
     * language plays that role: a Tamil and a Hindi run may proceed together, while two
     * runs of the same language cannot.
     */
    private static final String PERIOD_PREFIX = "lang-";

    private final PersonalFileBulkExportRunner runner;
    private final JobRunService jobRunService;
    private final JobRunRepository jobRunRepository;
    private final FileStorageService fileStorageService;

    /**
     * Queues a run and returns immediately. Throws if a run for this language is already in
     * flight — better to surface that than to queue a second one, since both would contend
     * for the same shared renderer.
     */
    public PersonalFileBulkJobResponse start(List<String> empNos, String lang, boolean forceRegenerate,
                                             String triggeredBy) {
        // LinkedHashSet: drop a selection that repeats an employee without losing order.
        List<String> targets = new ArrayList<>(new LinkedHashSet<>(empNos));
        if (targets.isEmpty()) {
            throw new IllegalArgumentException("No employees selected for bulk export");
        }

        JobRun run = jobRunService.startJobRun(JOB_TYPE, PERIOD_PREFIX + lang, "MANUAL", triggeredBy);
        runner.run(run.getId(), targets, lang, forceRegenerate, triggeredBy);

        return PersonalFileBulkJobResponse.builder()
                .jobId(run.getId())
                .status(run.getStatus())
                .total(targets.size())
                .ok(0)
                .failed(0)
                .skipped(0)
                .startedAt(run.getStartedAt())
                .build();
    }

    @Transactional(readOnly = true)
    public PersonalFileBulkJobResponse status(Long jobId) {
        JobRun run = jobRunRepository.findById(jobId)
                .orElseThrow(() -> new ResourceNotFoundException("No bulk export job with id " + jobId));
        if (!JOB_TYPE.equals(run.getJobType())) {
            throw new ResourceNotFoundException("Job " + jobId + " is not a personal-file bulk export");
        }

        return PersonalFileBulkJobResponse.builder()
                .jobId(run.getId())
                .status(run.getStatus())
                .total(orZero(run.getEmployeesTotal()))
                .ok(orZero(run.getEmployeesOk()))
                .failed(orZero(run.getEmployeesFailed()))
                .skipped(orZero(run.getEmployeesSkipped()))
                .startedAt(run.getStartedAt())
                .finishedAt(run.getFinishedAt())
                .remarks(run.getRemarks())
                .downloadUrl(run.getResultStorageKey() != null
                        ? fileStorageService.toPresignedUrl(run.getResultStorageKey()) : null)
                .build();
    }

    private int orZero(Integer value) {
        return value != null ? value : 0;
    }
}
