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
        String storageKey = fileStorageService.uploadBytes(pdf, "application/pdf", "personal-file-reports",
                empNo + "-" + lang + ".pdf");
        LocalDateTime generatedAt = saveCacheRow(empNo, lang, storageKey, generatedBy);

        log.info("Generated personal-file report for {} ({}): {}", empNo, lang, storageKey);
        return new GeneratedReport(
                PersonalFileReportResponse.builder()
                        .downloadUrl(fileStorageService.toPresignedUrl(storageKey))
                        .generatedAt(generatedAt)
                        .regenerated(true)
                        .build(),
                pdf);
    }

    /** A freshly generated report plus the bytes, so a caller that needs both isn't
     *  forced to re-fetch what was just written. */
    public record GeneratedReport(PersonalFileReportResponse response, byte[] pdf) {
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

    private String renderHtml(PersonalFileReportData data, String lang) {
        Context context = new Context();
        context.setVariable("data", data);
        context.setVariable("labels", personalFileLabels.forLang(lang));
        context.setVariable("trClass", "hi".equals(lang) ? "hi" : "ta");
        return templateEngine.process(TEMPLATE_NAME, context);
    }

    /**
     * Appends any supporting document that arrived as a PDF. Images are already inlined
     * into the HTML by the data assembly; PDFs can't be, so they're concatenated onto the
     * rendered pack in the same order the checklist lists them.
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
            if (attachment != null && attachment.isPdf() && attachment.bytes() != null) {
                parts.add(attachment.bytes());
            }
        }
        return reportRenderer.merge(parts);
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
            throw new IllegalArgumentException("Unsupported report language: " + lang + " (expected one of " + SUPPORTED_LANGS + ")");
        }
    }
}
