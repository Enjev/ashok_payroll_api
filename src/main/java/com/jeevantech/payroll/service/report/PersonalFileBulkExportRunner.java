package com.jeevantech.payroll.service.report;

import com.jeevantech.payroll.repository.system.JobRunRepository;
import com.jeevantech.payroll.service.storage.FileStorageService;
import com.jeevantech.payroll.service.system.JobRunService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * Executes a queued bulk personal-file export.
 *
 * <p>Its own bean rather than a method on {@link PersonalFileBulkExportService} because
 * {@code @Async} works through a Spring proxy: a service calling its own async method
 * would bypass the proxy and run the work inline on the request thread, which is exactly
 * what this design exists to avoid.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class PersonalFileBulkExportRunner {

    private final PersonalFileReportService personalFileReportService;
    private final JobRunService jobRunService;
    private final JobRunRepository jobRunRepository;
    private final FileStorageService fileStorageService;

    /**
     * Generates each report in turn and zips the results.
     *
     * <p>Deliberately sequential. Gotenberg is a single shared sidecar that also serves
     * interactive single-report requests, so a wide fan-out here would make the UI feel
     * broken for everyone else in order to shave minutes off a background job. The
     * executor is sized to match (see {@code AsyncConfig.reportTaskExecutor}).
     *
     * <p>One employee's failure is recorded and skipped rather than aborting the run: an
     * export over hundreds of records must not be lost to a single malformed one.
     */
    @Async("reportTaskExecutor")
    public void run(Long runId, List<String> empNos, String lang, boolean forceRegenerate,
                    String triggeredBy) {
        log.info("Bulk personal-file export #{} started: {} employee(s), lang={}, forceRegenerate={}",
                runId, empNos.size(), lang, forceRegenerate);

        int ok = 0;
        int failed = 0;
        List<String> failures = new ArrayList<>();
        ByteArrayOutputStream zipBytes = new ByteArrayOutputStream();

        try (ZipOutputStream zip = new ZipOutputStream(zipBytes)) {
            for (String empNo : empNos) {
                try {
                    // Reuse the bytes from a fresh render; only fall back to reading
                    // storage when we're serving an already-cached report (which skipped
                    // rendering entirely, so there are no bytes in hand).
                    byte[] pdf;
                    String entryName;
                    if (forceRegenerate) {
                        var generated = personalFileReportService.regenerateReturningPdf(empNo, lang, triggeredBy);
                        pdf = generated.pdf();
                        entryName = generated.filename();
                    } else {
                        personalFileReportService.getOrGenerate(empNo, lang, triggeredBy);
                        pdf = personalFileReportService.downloadGenerated(empNo, lang);
                        entryName = personalFileReportService.filenameFor(empNo, lang);
                    }

                    if (pdf == null) {
                        failed++;
                        failures.add(empNo + ": generated report could not be read back");
                        continue;
                    }

                    zip.putNextEntry(new ZipEntry(entryName));
                    zip.write(pdf);
                    zip.closeEntry();
                    ok++;
                } catch (Exception e) {
                    failed++;
                    failures.add(empNo + ": Report could not be generated");
                    log.warn("Bulk export #{}: {} failed: {}", runId, empNo, e.getMessage());
                }
            }
        } catch (IOException e) {
            log.error("Bulk export #{} failed while building the archive: {}", runId, e.getMessage(), e);
            jobRunService.finishJobRun(runId, "FAILED", empNos.size(), ok, failed, 0,
                    "Could not build the export archive. Please contact support.");
            return;
        }

        if (ok > 0) {
            try {
                // Stored, not linked: presigned URLs live ~15 minutes, and a long run would
                // otherwise finish holding a link that had already expired. The caller's
                // status poll mints a fresh one from this key.
                String storageKey = fileStorageService.uploadBytes(zipBytes.toByteArray(),
                        "application/zip", "personal-file-reports/bulk",
                        PersonalFileFilenames.bulkZip(lang));
                recordResult(runId, storageKey);
            } catch (Exception e) {
                log.error("Bulk export #{}: reports generated but archive upload failed: {}",
                        runId, e.getMessage(), e);
                jobRunService.finishJobRun(runId, "FAILED", empNos.size(), ok, failed, 0,
                        "Reports generated but the archive could not be stored. Please try again.");
                return;
            }
        }

        String status = (ok > 0) ? "COMPLETED" : "FAILED";
        jobRunService.finishJobRun(runId, status, empNos.size(), ok, failed, 0, summarise(failures));
        log.info("Bulk personal-file export #{} {}: {} ok, {} failed", runId, status, ok, failed);
    }

    @Transactional
    public void recordResult(Long runId, String storageKey) {
        jobRunRepository.findById(runId).ifPresent(run -> {
            run.setResultStorageKey(storageKey);
            jobRunRepository.save(run);
        });
    }

    /**
     * Truncated on purpose — a run over hundreds of employees that fails broadly would
     * otherwise write an unbounded blob into an audit column.
     */
    private String summarise(List<String> failures) {
        if (failures.isEmpty()) {
            return null;
        }
        int shown = Math.min(failures.size(), 20);
        String body = String.join("\n", failures.subList(0, shown));
        if (failures.size() > shown) {
            body += "\n… and " + (failures.size() - shown) + " more";
        }
        return body;
    }
}
