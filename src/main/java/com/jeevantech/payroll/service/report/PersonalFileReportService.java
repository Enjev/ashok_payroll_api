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
import org.thymeleaf.context.Context;
import org.thymeleaf.spring6.SpringTemplateEngine;

import java.io.IOException;
import java.io.InputStream;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Orchestrates the personal-file report: assemble data -> render via Gotenberg ->
 * store the PDF -> cache the storage key. "Latest only" per product decision — a
 * regenerate overwrites the previous PDF for that (employee, lang) pair rather than
 * keeping a version history, matching {@link EmpPersonalFileReport}'s unique constraint.
 *
 * Only the Checklist + Application Form pages are wired up so far (the first vertical
 * slice through the new pipeline). The remaining ~18 documents from the reference pack
 * get added to the same template as their own data assembly lands.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PersonalFileReportService {

    private static final List<String> SUPPORTED_LANGS = List.of("ta", "hi");
    private static final String TEMPLATE_NAME = "reports/personal-file/personal-file";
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
        validateLang(lang);
        PersonalFileReportData data = personalFileDataService.assemble(empNo);
        String html = renderHtml(data, lang);
        byte[] pdf = reportRenderer.renderToPdf(html, loadFontAssets());
        String storageKey = fileStorageService.uploadBytes(pdf, "application/pdf", "personal-file-reports",
                empNo + "-" + lang + ".pdf");
        LocalDateTime generatedAt = saveCacheRow(empNo, lang, storageKey, generatedBy);

        log.info("Generated personal-file report for {} ({}): {}", empNo, lang, storageKey);
        return PersonalFileReportResponse.builder()
                .downloadUrl(fileStorageService.toPresignedUrl(storageKey))
                .generatedAt(generatedAt)
                .regenerated(true)
                .build();
    }

    private String renderHtml(PersonalFileReportData data, String lang) {
        Context context = new Context();
        context.setVariable("data", data);
        context.setVariable("labels", labelsFor(lang));
        context.setVariable("trClass", "hi".equals(lang) ? "hi" : "ta");
        return templateEngine.process(TEMPLATE_NAME, context);
    }

    private Map<String, String> labelsFor(String lang) {
        Map<String, String> labels = new HashMap<>();
        labels.put("applicationForm", PersonalFileLabels.get("Application Form", lang));
        labels.put("name", PersonalFileLabels.get("Name", lang));
        labels.put("fatherHusbandName", PersonalFileLabels.get("Father's / Husband's Name", lang));
        labels.put("ageDob", PersonalFileLabels.get("Age & Date of Birth", lang));
        labels.put("sex", PersonalFileLabels.get("Sex", lang));
        labels.put("religion", PersonalFileLabels.get("Religion", lang));
        labels.put("eduQualification", PersonalFileLabels.get("Educational Qualification", lang));
        labels.put("jobOptedFor", PersonalFileLabels.get("Job opted for", lang));
        labels.put("presentAddress", PersonalFileLabels.get("Present Address", lang));
        labels.put("mobileNumber", PersonalFileLabels.get("Mobile Number", lang));
        labels.put("permanentAddress", PersonalFileLabels.get("Permanent Address", lang));
        labels.put("idMarks", PersonalFileLabels.get("Identification Marks", lang));
        labels.put("bloodGroup", PersonalFileLabels.get("Blood Group", lang));
        labels.put("blockLetters", PersonalFileLabels.get("Block Letters Notice", lang));
        labels.put("certifyStatement", PersonalFileLabels.get("Certify Statement", lang));
        labels.put("signatureOfApplicant", PersonalFileLabels.get("Signature of the Applicant", lang));
        labels.put("leftThumbImpression", PersonalFileLabels.get("Left Thumb Impression", lang));
        return labels;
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
