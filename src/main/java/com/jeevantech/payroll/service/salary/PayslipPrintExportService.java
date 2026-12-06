package com.jeevantech.payroll.service.salary;

import com.jeevantech.payroll.dto.response.salary.PayslipPrintJobResponse;
import com.jeevantech.payroll.dto.response.salary.PayslipPrintPlan;
import com.jeevantech.payroll.entity.system.JobRun;
import com.jeevantech.payroll.exception.ResourceNotFoundException;
import com.jeevantech.payroll.exception.ValidationException;
import com.jeevantech.payroll.repository.system.JobRunRepository;
import com.jeevantech.payroll.service.salary.PayslipReportService.SheetPlan;
import com.jeevantech.payroll.service.storage.FileStorageService;
import com.jeevantech.payroll.service.system.JobRunService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Starts and tracks the bulk payslip PDF.
 *
 * <p>A month for the whole workforce is thousands of slips, far past any HTTP or proxy timeout, so
 * this queues a tracked job and the page polls it, the same way the bulk personal-file export works.
 * {@link PayslipPrintExportRunner} does the rendering.</p>
 */
@Service
@RequiredArgsConstructor
public class PayslipPrintExportService {

    static final String JOB_TYPE = "PAYSLIP_BULK_PDF";
    private static final long MAX_PDF_BYTES = 512L * 1024 * 1024;
    private static final int PERIOD_MAX = 64;

    private final PayslipPrintService printService;
    private final PayslipPrintExportRunner runner;
    private final JobRunService jobRunService;
    private final JobRunRepository jobRunRepository;
    private final FileStorageService fileStorageService;

    public PayslipPrintJobResponse start(PayslipPrintFilter filter, String triggeredBy) {
        PayslipPrintPlan plan = printService.plan(filter);
        if (plan.total() == 0) {
            throw new ValidationException("There are no published payslips to print for these filters");
        }

        // A sheet holds two slips; a group never shares a sheet with another group.
        List<SheetPlan> sheets = new ArrayList<>();
        Map<Long, String> empNoById = new HashMap<>();
        for (PayslipPrintPlan.Group g : plan.groups()) {
            String label = plan.groupingLabel() + ": " + g.name();
            int count = g.count();
            int sheetCount = (count + 1) / 2;
            for (int i = 0; i < count; i += 2) {
                PayslipPrintPlan.Row top = g.rows().get(i);
                PayslipPrintPlan.Row bottom = i + 1 < count ? g.rows().get(i + 1) : null;
                empNoById.put(top.payslipId(), top.empNo());
                if (bottom != null) empNoById.put(bottom.payslipId(), bottom.empNo());
                sheets.add(new SheetPlan(label, i / 2 + 1, sheetCount, top.payslipId(),
                        bottom == null ? null : bottom.payslipId()));
            }
        }

        JobRun run = jobRunService.startJobRun(JOB_TYPE, period(filter), "MANUAL", triggeredBy);
        runner.run(run.getId(), sheets, empNoById, plan.total());

        return PayslipPrintJobResponse.builder()
                .jobId(run.getId())
                .status(run.getStatus())
                .total(plan.total())
                .startedAt(run.getStartedAt())
                .build();
    }

    @Transactional(readOnly = true)
    public PayslipPrintJobResponse status(Long jobId) {
        JobRun run = find(jobId);
        return PayslipPrintJobResponse.builder()
                .jobId(run.getId())
                .status(run.getStatus())
                .total(orZero(run.getEmployeesTotal()))
                .ok(orZero(run.getEmployeesOk()))
                .failed(orZero(run.getEmployeesFailed()))
                .startedAt(run.getStartedAt())
                .finishedAt(run.getFinishedAt())
                .remarks(run.getRemarks())
                .ready(run.getResultStorageKey() != null)
                .build();
    }

    /** The finished PDF and a file name for it. */
    @Transactional(readOnly = true)
    public Artifact loadArtifact(Long jobId) {
        JobRun run = find(jobId);
        if (run.getResultStorageKey() == null) {
            throw new ResourceNotFoundException(
                    "Payslip job " + jobId + " has no PDF (status " + run.getStatus() + ")");
        }
        byte[] bytes = fileStorageService.downloadBytes(run.getResultStorageKey(), MAX_PDF_BYTES);
        if (bytes == null) {
            throw new ResourceNotFoundException("The PDF for payslip job " + jobId + " could no longer be read");
        }
        return new Artifact(filename(run.getPeriod()), bytes);
    }

    public record Artifact(String filename, byte[] bytes) {
    }

    /**
     * The job lock is on (job_type, period), so the period says what is being printed: the month,
     * the grouping and, when only one group is wanted, which. Two people printing different groups
     * can run side by side; printing the same thing twice at once is refused.
     */
    static String period(PayslipPrintFilter f) {
        String period = f.payMonth() + "|" + f.grouping().name();
        if (f.groups() != null && f.groups().size() == 1) {
            period += "|" + f.groups().iterator().next();
        }
        return period.length() > PERIOD_MAX ? period.substring(0, PERIOD_MAX) : period;
    }

    static String filename(String period) {
        String[] parts = period.split("\\|", 3);
        String name = "Payslips_" + parts[0] + (parts.length > 1 ? "_by-" + parts[1].toLowerCase().replace('_', '-') : "");
        if (parts.length > 2) name += "_" + parts[2].replaceAll("[^A-Za-z0-9._-]+", "-");
        return name + ".pdf";
    }

    private JobRun find(Long jobId) {
        JobRun run = jobRunRepository.findById(jobId)
                .orElseThrow(() -> new ResourceNotFoundException("No payslip job with id " + jobId));
        if (!JOB_TYPE.equals(run.getJobType())) {
            throw new ResourceNotFoundException("Job " + jobId + " is not a payslip PDF job");
        }
        return run;
    }

    private static int orZero(Integer v) {
        return v == null ? 0 : v;
    }
}
