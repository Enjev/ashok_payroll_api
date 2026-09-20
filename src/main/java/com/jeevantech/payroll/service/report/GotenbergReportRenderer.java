package com.jeevantech.payroll.service.report;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestTemplate;

import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * Renders HTML to PDF via a Gotenberg sidecar's Chromium module
 * (https://gotenberg.dev/docs/routes#convert-with-chromium).
 *
 * Gotenberg shells out to the same headless-Chromium rendering pipeline we already
 * proved renders Tamil/Devanagari correctly (proper pre-base vowel shaping via
 * HarfBuzz) when generating the prototype form pack locally — it isn't a different
 * rendering engine, just an HTTP wrapper around one. The one real integration risk is
 * its multipart contract: the main document must be uploaded as a part literally named
 * "index.html"; every other part (our embedded fonts) is written alongside it in the
 * same working directory Chromium renders from, so relative @font-face url(...)
 * references resolve exactly as they did for the local file:// case.
 */
@Slf4j
@Service
public class GotenbergReportRenderer implements ReportRenderer {

    private final String gotenbergUrl;
    private final RestTemplate restTemplate;

    public GotenbergReportRenderer(
            @Value("${app.gotenberg.url}") String gotenbergUrl,
            @Value("${app.gotenberg.timeout-seconds:25}") int timeoutSeconds) {
        this.gotenbergUrl = gotenbergUrl;
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(5_000);
        requestFactory.setReadTimeout(timeoutSeconds * 1000);
        this.restTemplate = new RestTemplate(requestFactory);
    }

    @Override
    public byte[] renderToPdf(String html, List<TemplateAsset> assets) {
        MultiValueMap<String, Object> body = new LinkedMultiValueMap<>();
        body.add("files", namedResource("index.html", html.getBytes(StandardCharsets.UTF_8)));
        for (TemplateAsset asset : assets) {
            body.add("files", namedResource(asset.filename(), asset.content()));
        }
        // A4 to match the scanned reference forms (593 x 841pt); margins in inches per
        // Gotenberg's convention, matched to the 14-17mm padding baked into the templates
        // themselves, so we don't get it applied twice.
        body.add("paperWidth", "8.27");
        body.add("paperHeight", "11.7");
        body.add("marginTop", "0");
        body.add("marginBottom", "0");
        body.add("marginLeft", "0");
        body.add("marginRight", "0");
        body.add("preferCssPageSize", "true");

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.MULTIPART_FORM_DATA);
        HttpEntity<MultiValueMap<String, Object>> request = new HttpEntity<>(body, headers);

        log.info("Rendering PDF via Gotenberg at {} ({} asset file(s))", gotenbergUrl, assets.size());
        ResponseEntity<byte[]> response;
        try {
            response = restTemplate.postForEntity(
                    gotenbergUrl + "/forms/chromium/convert/html", request, byte[].class);
        } catch (org.springframework.web.client.RestClientException e) {
            // Say plainly that the renderer is unreachable, and where we looked.
            //
            // Gotenberg lives on the deployment's internal Docker network, so it is typically
            // absent on a developer machine. The raw failure surfaced as a bare 500 carrying
            // Gotenberg's own 404 HTML — and when the configured URL happened to point at
            // something else that WAS listening (a dev server on the same port, say), the message
            // was actively misleading about what had gone wrong.
            throw new ReportRenderException(
                    "PDF rendering service (Gotenberg) is not reachable at " + gotenbergUrl
                            + ". This report is rendered from HTML by Gotenberg, which runs as a "
                            + "sidecar in the deployed environments. Set app.gotenberg.url / "
                            + "GOTENBERG_URL to a reachable instance to render it here.", e);
        }

        byte[] pdf = response.getBody();
        if (pdf == null || pdf.length == 0) {
            throw new ReportRenderException("Gotenberg returned an empty response");
        }
        return pdf;
    }

    /**
     * Uses Gotenberg's PDF engine rather than pulling in a PDF library: the service is
     * already deployed and reachable, and the alternative (PDFBox) would add a dependency
     * to do something the sidecar does in milliseconds.
     * (https://gotenberg.dev/docs/routes#merge-pdfs-route)
     */
    @Override
    public byte[] merge(List<byte[]> pdfs) {
        if (pdfs == null || pdfs.isEmpty()) {
            throw new ReportRenderException("Nothing to merge");
        }
        if (pdfs.size() == 1) {
            return pdfs.get(0);
        }

        MultiValueMap<String, Object> body = new LinkedMultiValueMap<>();
        // Gotenberg merges in the alphabetical order of the part filenames, not the
        // order they're added, so the names have to carry the sequence explicitly.
        for (int i = 0; i < pdfs.size(); i++) {
            body.add("files", namedResource(String.format("%03d.pdf", i), pdfs.get(i)));
        }

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.MULTIPART_FORM_DATA);
        HttpEntity<MultiValueMap<String, Object>> request = new HttpEntity<>(body, headers);

        log.info("Merging {} PDF(s) via Gotenberg at {}", pdfs.size(), gotenbergUrl);
        ResponseEntity<byte[]> response = restTemplate.postForEntity(
                gotenbergUrl + "/forms/pdfengines/merge", request, byte[].class);

        byte[] merged = response.getBody();
        if (merged == null || merged.length == 0) {
            throw new ReportRenderException("Gotenberg returned an empty response when merging PDFs");
        }
        return merged;
    }

    private ByteArrayResource namedResource(String filename, byte[] content) {
        return new ByteArrayResource(content) {
            @Override
            public String getFilename() {
                return filename;
            }
        };
    }

    public static class ReportRenderException extends RuntimeException {
        public ReportRenderException(String message) {
            super(message);
        }

        /** Keeps the underlying transport failure attached, so the cause survives into the log. */
        public ReportRenderException(String message, Throwable cause) {
            super(message, cause);
        }
    }
}
