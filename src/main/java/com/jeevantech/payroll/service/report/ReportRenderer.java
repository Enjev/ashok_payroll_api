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

    /**
     * Concatenates PDFs in the order given. Needed because a scanned supporting
     * document that arrives as a PDF can't be inlined into HTML the way an image can
     * — the generated pack is rendered first, then the attachment PDFs are appended.
     *
     * @param pdfs two or more PDF byte arrays; the first is the base document
     * @return the concatenated PDF, or the single input unchanged when only one is given
     */
    byte[] merge(List<byte[]> pdfs);

    record TemplateAsset(String filename, byte[] content) {
    }
}
