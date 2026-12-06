package com.jeevantech.payroll.service.salary;

import com.jeevantech.payroll.repository.system.JobRunRepository;
import com.jeevantech.payroll.service.report.ReportRenderer;
import com.jeevantech.payroll.service.salary.PayslipReportService.SheetPlan;
import com.jeevantech.payroll.service.storage.FileStorageService;
import com.jeevantech.payroll.service.system.JobRunService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Renders a queued bulk payslip PDF.
 *
 * <p>Its own bean because {@code @Async} works through a Spring proxy: a service calling its own
 * async method would run inline on the request thread, which is what the job exists to avoid.</p>
 *
 * <p>Slips are rendered in blocks of {@link #SHEETS_PER_BLOCK} sheets and the blocks are merged, so
 * no single render is large enough to hit the renderer's timeout. If a block fails it is retried one
 * sheet at a time, so one bad payslip costs two slips, not the block. Anything still failing is
 * listed by employee number: a missing slip in a printed stack must never go unnoticed.</p>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class PayslipPrintExportRunner {

    static final int SHEETS_PER_BLOCK = 25;

    private final PayslipReportService payslipReportService;
    private final ReportRenderer reportRenderer;
    private final JobRunService jobRunService;
    private final JobRunRepository jobRunRepository;
    private final FileStorageService fileStorageService;

    @Async("reportTaskExecutor")
    public void run(Long runId, List<SheetPlan> sheets, Map<Long, String> empNoById, int totalSlips) {
        log.info("Payslip PDF #{} started: {} slip(s) on {} sheet(s)", runId, totalSlips, sheets.size());
        List<byte[]> parts = new ArrayList<>();
        List<String> failures = new ArrayList<>();
        int ok = 0;
        int failed = 0;

        try {
            for (int from = 0; from < sheets.size(); from += SHEETS_PER_BLOCK) {
                List<SheetPlan> block = sheets.subList(from, Math.min(from + SHEETS_PER_BLOCK, sheets.size()));
                try {
                    parts.add(payslipReportService.renderSheetsPdf(block));
                    ok += slips(block);
                } catch (Exception blockError) {
                    log.warn("Payslip PDF #{}: block starting at sheet {} failed ({}); retrying sheet by sheet",
                            runId, from + 1, blockError.getMessage());
                    for (SheetPlan sheet : block) {
                        try {
                            parts.add(payslipReportService.renderSheetsPdf(List.of(sheet)));
                            ok += slips(List.of(sheet));
                        } catch (Exception sheetError) {
                            failed += slips(List.of(sheet));
                            failures.add(describe(sheet, empNoById));
                            log.warn("Payslip PDF #{}: {} failed: {}", runId, describe(sheet, empNoById),
                                    sheetError.getMessage());
                        }
                    }
                }
                jobRunService.updateJobProgress(runId, totalSlips, ok, failed);
            }

            if (parts.isEmpty()) {
                jobRunService.finishJobRun(runId, "FAILED", totalSlips, ok, failed, 0, summarise(failures));
                return;
            }

            byte[] pdf = reportRenderer.merge(parts);
            String key = fileStorageService.uploadBytes(pdf, "application/pdf", "payslip-bulk",
                    PayslipPrintExportService.filename(periodOf(runId)));
            jobRunRepository.findById(runId).ifPresent(run -> {
                run.setResultStorageKey(key);
                jobRunRepository.save(run);
            });
            jobRunService.finishJobRun(runId, "COMPLETED", totalSlips, ok, failed, 0, summarise(failures));
            log.info("Payslip PDF #{} finished: {} ok, {} failed", runId, ok, failed);
        } catch (Exception e) {
            log.error("Payslip PDF #{} failed: {}", runId, e.getMessage(), e);
            jobRunService.finishJobRun(runId, "FAILED", totalSlips, ok, failed, 0,
                    "The PDF could not be built. Please try again, or contact support if it keeps failing.");
        }
    }

    private String periodOf(Long runId) {
        return jobRunRepository.findById(runId).map(r -> r.getPeriod()).orElse("payslips");
    }

    private static int slips(List<SheetPlan> sheets) {
        int n = 0;
        for (SheetPlan s : sheets) n += s.bottomPayslipId() == null ? 1 : 2;
        return n;
    }

    private static String describe(SheetPlan sheet, Map<Long, String> empNoById) {
        String top = empNoById.getOrDefault(sheet.topPayslipId(), "?");
        if (sheet.bottomPayslipId() == null) return "Employee " + top + " could not be printed";
        return "Employees " + top + " and " + empNoById.getOrDefault(sheet.bottomPayslipId(), "?")
                + " could not be printed";
    }

    private static String summarise(List<String> failures) {
        if (failures.isEmpty()) return null;
        int shown = Math.min(failures.size(), 20);
        String body = String.join("\n", failures.subList(0, shown));
        return failures.size() > shown ? body + "\n… and " + (failures.size() - shown) + " more" : body;
    }
}
