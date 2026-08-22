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
        ResponseEntity<byte[]> response = restTemplate.postForEntity(
                gotenbergUrl + "/forms/chromium/convert/html", request, byte[].class);

        byte[] pdf = response.getBody();
        if (pdf == null || pdf.length == 0) {
            throw new ReportRenderException("Gotenberg returned an empty response");
        }
        return pdf;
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
    }
}
