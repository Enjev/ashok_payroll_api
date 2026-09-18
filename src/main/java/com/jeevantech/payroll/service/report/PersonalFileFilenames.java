package com.jeevantech.payroll.service.report;

import java.text.Normalizer;

/**
 * Names generated personal-file packs: {@code FirstName_EmpNo_Language.pdf}.
 *
 * <p>One place on purpose. The same string is used as the stored object name, as the entry
 * name inside a bulk-export archive, and as the {@code Content-Disposition} filename on
 * download — three call sites that must not drift apart, because a user who downloads the
 * same report two ways should get the same file name.
 */
public final class PersonalFileFilenames {

    private PersonalFileFilenames() {
    }

    /**
     * @param firstName employee's first name; blank or null falls back to "Employee"
     * @param empNo     employee number — always retained, and the only part guaranteed
     *                  unique, so two people sharing a first name can't collide inside
     *                  an archive
     * @param lang      "ta" or "hi"
     */
    public static String reportPdf(String firstName, String empNo, String lang) {
        return sanitise(firstName) + "_" + sanitise(empNo) + "_" + language(lang) + ".pdf";
    }

    /** Archive holding one run's worth of packs. */
    public static String bulkZip(String lang) {
        return "PersonalFiles_" + language(lang) + ".zip";
    }

    private static String language(String lang) {
        return "hi".equals(lang) ? "Hindi" : "Tamil";
    }

    /**
     * Strips this to something safe in a ZIP entry, an S3 key and a Content-Disposition
     * header all at once — a slash or a quote in a name would corrupt at least one of
     * them. Diacritics are folded rather than dropped so "Bhāvana" stays "Bhavana"
     * instead of losing letters.
     */
    private static String sanitise(String value) {
        if (value == null || value.isBlank()) {
            return "Employee";
        }
        String folded = Normalizer.normalize(value.trim(), Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "")
                .replaceAll("[^A-Za-z0-9]", "");
        return folded.isEmpty() ? "Employee" : folded;
    }
}
