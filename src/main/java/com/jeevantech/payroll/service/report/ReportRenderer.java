package com.jeevantech.payroll.service.report;

import java.util.List;

/**
 * Converts a rendered HTML document to PDF. Behind an interface so the actual renderer
 * (Gotenberg today) is a config swap, not a rewrite, if that ever changes.
 */
public interface ReportRenderer {

    /**
     * @param html   the fully rendered HTML document (already has real data bound in)
     * @param assets extra files the HTML references by relative path — fonts, in our case.
     *               Uploaded alongside the HTML so relative @font-face url(...) references
     *               resolve exactly as they do for a local file, without needing font files
     *               baked into the renderer's own image.
     * @return the rendered PDF bytes
     */
    byte[] renderToPdf(String html, List<TemplateAsset> assets);

    record TemplateAsset(String filename, byte[] content) {
    }
}
