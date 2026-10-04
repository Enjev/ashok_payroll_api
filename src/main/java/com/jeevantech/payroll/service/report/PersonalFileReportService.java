package com.jeevantech.payroll.service.report;

import com.jeevantech.payroll.dto.response.report.PersonalFileReportResponse;
import com.jeevantech.payroll.entity.employee.EmpPersonalFileReport;
import com.jeevantech.payroll.repository.employee.EmpMasterRepository;
import com.jeevantech.payroll.repository.employee.EmpPersonalFileReportRepository;
import com.jeevantech.payroll.service.storage.FileStorageService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.io.Resource;
import org.springframework.core.io.ResourceLoader;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.thymeleaf.context.Context;
import org.thymeleaf.spring6.SpringTemplateEngine;

import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;

/**
 * Orchestrates the personal-file report: assemble data -> render via Gotenberg ->
 * store the PDF -> cache the storage key. "Latest only" per product decision — a
 * regenerate overwrites the previous PDF for that (employee, lang) pair rather than
 * keeping a version history, matching {@link EmpPersonalFileReport}'s unique constraint.
 *
 * The pack is assembled as one Thymeleaf document per language (see the fragments under
 * templates/reports/personal-file/fragments), then any supporting document that arrived
 * as a PDF is merged onto the end — images are inlined into the HTML instead.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PersonalFileReportService {

    private static final List<String> SUPPORTED_LANGS = List.of("ta", "hi");
    private static final String TEMPLATE_NAME = "reports/personal-file/personal-file";

    /** A full pack with an inlined photo and merged scans; generous, but bounded so a
     *  pathological row can't be pulled entirely into heap during a bulk run. */
    private static final long MAX_REPORT_BYTES = 64L * 1024 * 1024;
    private static final String[] FONT_ASSET_FILES = {
            "NotoSansTamil-Regular.ttf", "NotoSansTamil-Bold.ttf",
            "NotoSansDevanagari-Regular.ttf", "NotoSansDevanagari-Bold.ttf"
    };

    private final PersonalFileDataService personalFileDataService;
    private final ReportRenderer reportRenderer;
    private final SpringTemplateEngine templateEngine;
    private final FileStorageService fileStorageService;
    private final EmpPersonalFileReportRepository reportRepository;
    private final EmpMasterRepository empMasterRepository;
    private final ResourceLoader resourceLoader;
    private final PersonalFileLabels personalFileLabels;

    /**
     * Serves the cached PDF if one exists for this (employee, lang); generates it
     * on first request otherwise. Callers who want a fresh copy of an existing
     * report should call {@link #regenerate} explicitly instead.
     */
    public PersonalFileReportResponse getOrGenerate(String empNo, String lang, String generatedBy) {
        validateLang(lang);
        Optional<EmpPersonalFileReport> existing = reportRepository.findByEmployee_EmpNoAndLang(empNo, lang);
        if (existing.isPresent()) {
            EmpPersonalFileReport row = existing.get();
            return PersonalFileReportResponse.builder()
                    .downloadUrl(fileStorageService.toPresignedUrl(row.getStorageKey()))
                    .generatedAt(row.getGeneratedAt())
                    .regenerated(false)
                    .build();
        }
        return regenerate(empNo, lang, generatedBy);
    }

    public PersonalFileReportResponse regenerate(String empNo, String lang, String generatedBy) {
        return regenerateReturningPdf(empNo, lang, generatedBy).response();
    }

    /**
     * Same as {@link #regenerate} but also hands back the PDF bytes it just produced.
     *
     * <p>For the bulk export, which needs the bytes to build its archive: without this it
     * would have to read each report straight back out of object storage after uploading
     * it, paying a needless round-trip per employee on a job that runs hundreds of times.
     */
    public GeneratedReport regenerateReturningPdf(String empNo, String lang, String generatedBy) {
        validateLang(lang);
        PersonalFileReportData data = personalFileDataService.assemble(empNo);
        String html = renderHtml(data, lang);
        byte[] pdf = appendPdfAttachments(reportRenderer.renderToPdf(html, loadFontAssets()), data);
        String filename = PersonalFileFilenames.reportPdf(
                data.employee().firstName(), empNo, lang);
        String storageKey = fileStorageService.uploadBytes(pdf, "application/pdf",
                "personal-file-reports", filename);
        LocalDateTime generatedAt = saveCacheRow(empNo, lang, storageKey, generatedBy);

        log.info("Generated personal-file report for {} ({}): {}", empNo, lang, storageKey);
        return new GeneratedReport(
                PersonalFileReportResponse.builder()
                        .downloadUrl(fileStorageService.toPresignedUrl(storageKey))
                        .generatedAt(generatedAt)
                        .regenerated(true)
                        .warnings(warningsFor(data))
                        .build(),
                pdf,
                filename);
    }

    /** A freshly generated report plus the bytes and its file name, so a caller that needs
     *  them isn't forced to re-fetch or re-derive what was just written. */
    public record GeneratedReport(PersonalFileReportResponse response, byte[] pdf, String filename) {
    }

    /**
     * Things HR should know about this pack that aren't visible from the PDF alone —
     * chiefly, data that is missing and will therefore print blank on a statutory form.
     * Returned with the report so the UI can say so at generation time rather than
     * leaving someone to notice a blank nominee table after printing.
     */
    private List<String> warningsFor(PersonalFileReportData data) {
        List<String> warnings = new ArrayList<>();
        if (data.nominee() == null) {
            warnings.add("No family member is flagged as heir, so Form 34, Form F and "
                    + "EPF Form 2 will print with blank nominee rows.");
        }
        if (data.wageRows() == null || data.wageRows().isEmpty()) {
            warnings.add("No approved salary assignment on record, so the Wages History "
                    + "sheet prints empty and the appointment letter shows no wage.");
        }
        if (data.employee() != null && data.employee().photoDataUri() == null) {
            warnings.add("No employee photo on record — the application form and ID card "
                    + "print an empty photo box.");
        }
        if (data.attachments() != null) {
            data.attachments().inOrder()
                    .filter(a -> a != null && a.oversized())
                    .forEach(a -> warnings.add("\"" + a.label() + "\" is " + a.pageCount()
                            + " pages and was not merged into the pack — check that the "
                            + "uploaded file is the right document."));
        }
        return warnings;
    }

    /**
     * Reports whether a PDF is already cached for this pair, and when it was made —
     * without generating one.
     *
     * <p>Exists so the UI can show "last generated ..." when an employee page opens.
     * {@link #getOrGenerate} would render on a miss, which would mean every page view of
     * an employee who has no report yet silently kicks off a render.
     *
     * @return the cache state; {@code generatedAt} is null when nothing is cached
     */
    @Transactional(readOnly = true)
    public PersonalFileReportResponse peek(String empNo, String lang) {
        validateLang(lang);
        return reportRepository.findByEmployee_EmpNoAndLang(empNo, lang)
                .map(row -> PersonalFileReportResponse.builder()
                        .generatedAt(row.getGeneratedAt())
                        .regenerated(false)
                        .build())
                .orElseGet(() -> PersonalFileReportResponse.builder().regenerated(false).build());
    }

    /**
     * Reads back the stored PDF for an already-generated report. Used by the bulk export to
     * put each report into the zip: it needs the bytes, and re-rendering to get them would
     * double the work and defeat the cache.
     *
     * @return the PDF bytes, or null if no report is cached for this pair or it can't be read
     */
    public byte[] downloadGenerated(String empNo, String lang) {
        validateLang(lang);
        return reportRepository.findByEmployee_EmpNoAndLang(empNo, lang)
                .map(row -> fileStorageService.downloadBytes(row.getStorageKey(), MAX_REPORT_BYTES))
                .orElse(null);
    }

    /**
     * The pack's bytes and file name, generating it first if nothing is cached.
     *
     * <p>For serving the download over the API's own origin. The response from
     * {@link #getOrGenerate} carries a presigned storage URL, but a browser cannot use it
     * here: storage answers on plain http while the app is on https, so the click either
     * dies as a blocked insecure download or lands on a certificate error. Streaming the
     * bytes through the API keeps the download same-origin, lets the Bearer token ride
     * along, and puts a real file name on the saved file.
     *
     * <p>Falls back to a regenerate when the cache row exists but its object cannot be
     * read — a report whose stored object was pruned or replaced would otherwise be
     * permanently undownloadable, with nothing in the UI to explain why.
     */
    public GeneratedReport downloadOrGenerate(String empNo, String lang, String generatedBy) {
        validateLang(lang);
        byte[] cached = downloadGenerated(empNo, lang);
        if (cached != null && cached.length > 0) {
            return new GeneratedReport(peek(empNo, lang), cached, filenameFor(empNo, lang));
        }
        log.info("No readable cached report for {} ({}); generating for download", empNo, lang);
        return regenerateReturningPdf(empNo, lang, generatedBy);
    }

    /**
     * File name for an employee's pack without generating or reading it — for the bulk
     * export's cache-hit path, which has the bytes from storage but not the assembled data
     * the name is derived from.
     */
    @Transactional(readOnly = true)
    public String filenameFor(String empNo, String lang) {
        validateLang(lang);
        String firstName = empMasterRepository.findById(empNo)
                .map(e -> e.getFirstName() != null && !e.getFirstName().isBlank()
                        ? e.getFirstName()
                        : (e.getEmpName() == null || e.getEmpName().isBlank()
                                ? null : e.getEmpName().trim().split("\\s+")[0]))
                .orElse(null);
        return PersonalFileFilenames.reportPdf(firstName, empNo, lang);
    }

    private String renderHtml(PersonalFileReportData data, String lang) {
        Context context = new Context();
        context.setVariable("data", data);
        context.setVariable("labels", personalFileLabels.forLang(lang));
        context.setVariable("trClass", "hi".equals(lang) ? "hi" : "ta");
        // Computed here rather than on PersonalFileReportData.Job itself: the words belong
        // in the pack's second language, and that's a property of this render call (lang),
        // not of the employee's data, which the same Job record could in principle be
        // asked to render into either language.
        context.setVariable("wagesInWords", wagesInWords(data, lang));
        return templateEngine.process(TEMPLATE_NAME, context);
    }

    private String wagesInWords(PersonalFileReportData data, String lang) {
        BigDecimal wages = data.job() != null ? data.job().wages() : null;
        return wages != null ? RupeesInWords.forAmount(wages, lang) : "";
    }

    /**
     * Appends any supporting document that arrived as a PDF. Images are already inlined
     * into the HTML by the data assembly; PDFs can't be, so they're concatenated onto the
     * rendered pack in the same order the checklist lists them.
     *
     * <p>Each one is preceded by a divider page naming it. Without that, a merged scan is
     * indistinguishable from the generated pack — a reader of a 40-page file has no way to
     * tell where our forms stop and someone's upload begins.
     */
    private byte[] appendPdfAttachments(byte[] pack, PersonalFileReportData data) {
        PersonalFileReportData.Attachments attachments = data.attachments();
        if (attachments == null || !attachments.hasPdf()) {
            return pack;
        }

        List<byte[]> parts = new ArrayList<>();
        parts.add(pack);
        // Arrays.asList, not List.of — every one of these is nullable and List.of
        // rejects nulls outright.
        for (PersonalFileReportData.Attachment attachment : Arrays.asList(
                attachments.ageProofFront(), attachments.ageProofBack(),
                attachments.epfForm2(), attachments.esicPehchan())) {
            if (attachment != null && attachment.isMergeable()) {
                parts.add(renderAttachmentDivider(attachment));
                parts.add(attachment.bytes());
            }
        }
        return reportRenderer.merge(parts);
    }

    /**
     * A one-page divider introducing a merged scan. Rendered separately rather than as
     * part of the main document because merged PDFs land at the end: a divider inside the
     * main render would sit before *all* of them instead of before its own.
     */
    private byte[] renderAttachmentDivider(PersonalFileReportData.Attachment attachment) {
        String pages = attachment.pageCount() > 0
                ? attachment.pageCount() + (attachment.pageCount() == 1 ? " page" : " pages")
                : "scanned document";
        String html = """
                <!DOCTYPE html><html><head><meta charset="utf-8"/><style>
                @page { size: A4; margin: 0; }
                html, body { margin:0; padding:0; }
                body { font-family:"Times New Roman", Times, serif; }
                .page { width:210mm; height:297mm; padding:14mm 17mm; text-align:center; }
                .label { font-size:13pt; font-weight:700; margin-top:80mm;
                         text-transform:uppercase; letter-spacing:.04em; }
                .meta { font-size:10pt; color:#444; margin-top:6mm; }
                .rule { border-top:.7pt solid #000; width:80mm; margin:10mm auto 0; }
                </style></head><body><div class="page">
                <div class="label">ATTACHED DOCUMENT</div>
                <div class="label" style="margin-top:4mm;">%s</div>
                <div class="meta">%s follow this sheet.</div>
                <div class="rule"></div>
                </div></body></html>
                """.formatted(escapeHtml(attachment.label()), pages);
        return reportRenderer.renderToPdf(html, List.of());
    }

    /** The label comes from a lookup value, so it can't be trusted into raw HTML. */
    private String escapeHtml(String value) {
        if (value == null) {
            return "";
        }
        return value.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }

    private List<ReportRenderer.TemplateAsset> loadFontAssets() {
        List<ReportRenderer.TemplateAsset> assets = new ArrayList<>();
        for (String filename : FONT_ASSET_FILES) {
            Resource resource = resourceLoader.getResource("classpath:reports/fonts/" + filename);
            try (InputStream in = resource.getInputStream()) {
                assets.add(new ReportRenderer.TemplateAsset(filename, in.readAllBytes()));
            } catch (IOException e) {
                throw new IllegalStateException("Missing report font asset: " + filename, e);
            }
        }
        return assets;
    }

    private LocalDateTime saveCacheRow(String empNo, String lang, String storageKey, String generatedBy) {
        EmpPersonalFileReport row = reportRepository.findByEmployee_EmpNoAndLang(empNo, lang)
                .orElseGet(() -> EmpPersonalFileReport.builder()
                        .employee(empMasterRepository.getReferenceById(empNo))
                        .lang(lang)
                        .build());
        String previousKey = row.getStorageKey();
        LocalDateTime now = LocalDateTime.now();
        row.setStorageKey(storageKey);
        row.setGeneratedAt(now);
        row.setGeneratedBy(generatedBy);
        reportRepository.save(row);

        if (previousKey != null && !previousKey.equals(storageKey)) {
            fileStorageService.deleteFile(previousKey);
        }
        return now;
    }

    private void validateLang(String lang) {
        if (!SUPPORTED_LANGS.contains(lang)) {
            throw new com.jeevantech.payroll.exception.ValidationException("Unsupported report language: " + lang + " (expected one of " + SUPPORTED_LANGS + ")");
        }
    }
}
