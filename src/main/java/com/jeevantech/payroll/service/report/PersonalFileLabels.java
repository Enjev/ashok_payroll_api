package com.jeevantech.payroll.service.report;

import jakarta.annotation.PostConstruct;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.TreeSet;

/**
 * Tamil / Hindi label bundles for the personal-file form pack, loaded from
 * {@code classpath:reports/personal-file/labels-{lang}.properties}.
 *
 * <p>These live in resource bundles rather than a Java map because most of the pack's
 * translated content is whole boilerplate clauses — appointment-letter terms, works
 * rules, declaration undertakings — not short field labels. Keeping them as resources
 * means a wording correction is a text edit, not a recompile, and keeps a ~120-entry
 * dictionary out of the source.
 *
 * <p>Fails loudly in two places, deliberately: at startup if the two bundles don't
 * carry exactly the same key set (so a label added in one language can't ship
 * half-translated), and at lookup if a template asks for a key that doesn't exist
 * (so a typo surfaces as an error at generation time rather than a blank cell on a
 * legal form).
 */
@Slf4j
@Component
public class PersonalFileLabels {

    private static final String BUNDLE_PATH = "reports/personal-file/labels-%s.properties";
    private static final Set<String> SUPPORTED_LANGS = Set.of("ta", "hi");

    private final Map<String, Map<String, String>> byLang = new HashMap<>();

    @PostConstruct
    void load() {
        for (String lang : SUPPORTED_LANGS) {
            byLang.put(lang, Collections.unmodifiableMap(readBundle(lang)));
        }
        verifyBundlesAgree();
        log.info("Loaded personal-file label bundles: {} keys per language {}",
                byLang.get("ta").size(), SUPPORTED_LANGS);
    }

    private Map<String, String> readBundle(String lang) {
        String path = String.format(BUNDLE_PATH, lang);
        ClassPathResource resource = new ClassPathResource(path);
        Properties props = new Properties();
        try (InputStream in = resource.getInputStream()) {
            // Explicit UTF-8: these bundles are almost entirely Tamil and Devanagari,
            // and the platform default would mangle them.
            props.load(new InputStreamReader(in, StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new IllegalStateException("Missing or unreadable report label bundle: " + path, e);
        }

        Map<String, String> labels = new HashMap<>();
        props.forEach((k, v) -> labels.put(String.valueOf(k), String.valueOf(v)));
        if (labels.isEmpty()) {
            throw new IllegalStateException("Report label bundle is empty: " + path);
        }
        return labels;
    }

    /**
     * A label present in one language but not the other would print blank on one
     * variant of a statutory form and be missed in review, so treat divergence as a
     * startup failure rather than something to discover in a generated PDF.
     */
    private void verifyBundlesAgree() {
        Set<String> ta = byLang.get("ta").keySet();
        Set<String> hi = byLang.get("hi").keySet();
        if (ta.equals(hi)) {
            return;
        }
        Set<String> onlyTa = new TreeSet<>(ta);
        onlyTa.removeAll(hi);
        Set<String> onlyHi = new TreeSet<>(hi);
        onlyHi.removeAll(ta);
        throw new IllegalStateException(
                "Personal-file label bundles disagree — every key must exist in both. "
                        + "Only in labels-ta: " + onlyTa + ". Only in labels-hi: " + onlyHi);
    }

    /**
     * The full label map for a language, handed to the template as {@code labels}.
     * Returns a map that throws on an unknown key instead of yielding null, so a
     * mistyped key in the template surfaces as a failed generation.
     */
    public Map<String, String> forLang(String lang) {
        Map<String, String> labels = byLang.get(lang);
        if (labels == null) {
            throw new IllegalArgumentException(
                    "No label bundle for language: " + lang + " (expected one of " + SUPPORTED_LANGS + ")");
        }
        return new StrictLabelMap(labels, lang);
    }

    public String get(String key, String lang) {
        return forLang(lang).get(key);
    }

    /** Keys registered in the bundles, for diagnostics. */
    public Set<String> keys() {
        return new LinkedHashSet<>(byLang.get("ta").keySet());
    }

    /**
     * Read-only view that refuses unknown keys. Thymeleaf resolves {@code labels.get('x')}
     * through {@link Map#get(Object)}, so overriding it here is what turns a silent blank
     * into a loud failure.
     */
    private static final class StrictLabelMap extends HashMap<String, String> {

        private final String lang;

        private StrictLabelMap(Map<String, String> source, String lang) {
            super(source);
            this.lang = lang;
        }

        @Override
        public String get(Object key) {
            String value = super.get(key);
            if (value == null) {
                throw new IllegalStateException("No " + lang + " translation registered for report label \""
                        + key + "\" — add it to reports/personal-file/labels-" + lang + ".properties "
                        + "(and the sibling bundle for the other language)");
            }
            return value;
        }
    }
}
