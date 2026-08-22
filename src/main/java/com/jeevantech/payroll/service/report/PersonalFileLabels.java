package com.jeevantech.payroll.service.report;

import java.util.Map;

/**
 * English -> {Tamil, Hindi} label dictionary for the personal-file report templates.
 * Same shape and same authored translations as the frontend's employeeProfileLabels.ts
 * dictionary used for the (separate, jsPDF-based) profile export — kept as a second copy
 * rather than shared, since one lives in a TS bundle and the other in a Thymeleaf-rendered
 * Java service with no code path between them.
 *
 * Only covers documents ported so far. Extend alongside each new document template;
 * PersonalFileReportService.labelsFor(lang) fails loudly (not silently) on a missing key
 * so a template referencing an unregistered label is caught at generation time, not
 * shipped as a blank cell.
 */
public final class PersonalFileLabels {

    private PersonalFileLabels() {
    }

    public record Translation(String ta, String hi) {
    }

    private static final Map<String, Translation> LABELS = Map.ofEntries(
            // Section titles
            Map.entry("Application Form", new Translation("விண்ணப்ப படிவம்", "आवेदन पत्र")),

            // Application Form fields
            Map.entry("Name", new Translation("பெயர்", "नाम")),
            Map.entry("Father's / Husband's Name", new Translation("தகப்பனார் /கணவர் பெயர்", "पिता / पति का नाम")),
            Map.entry("Age & Date of Birth", new Translation("வயது மற்றும் பிறந்த தேதி", "आयु एवं जन्म तिथि")),
            Map.entry("Sex", new Translation("இனம்", "लिंग")),
            Map.entry("Religion", new Translation("மதம்", "धर्म")),
            Map.entry("Educational Qualification", new Translation("கல்வித் தகுதி", "शैक्षणिक योग्यता")),
            Map.entry("Job opted for", new Translation("விரும்பும் வேலை", "वांछित पद")),
            Map.entry("Present Address", new Translation("தற்காலிக முகவரி", "वर्तमान पता")),
            Map.entry("Mobile Number", new Translation("கைபேசி எண்", "मोबाइल नंबर")),
            Map.entry("Permanent Address", new Translation("நிரந்தர முகவரி", "स्थायी पता")),
            Map.entry("Identification Marks", new Translation("அங்க மச்ச அடையாளங்கள்", "पहचान चिह्न")),
            Map.entry("Blood Group", new Translation("இரத்தப்பிரிவு", "रक्त समूह")),
            Map.entry("Block Letters Notice", new Translation(
                    "(பெரிய எழுத்துக்களால் எழுதப்படுதல் வேண்டும்)",
                    "(विवरण बड़े अक्षरों में भरा जाना चाहिए)")),
            Map.entry("Certify Statement", new Translation(
                    "மேலே நான் கொடுக்கப்பட்டுள்ள விபரங்கள் அனைத்தும் உண்மையானவை என்று உறுதி அளிக்கிறேன்.",
                    "मैं प्रमाणित करता/करती हूं कि इस आवेदन में मेरे द्वारा दी गई सभी जानकारी मेरी सर्वोत्तम जानकारी और विश्वास के अनुसार सत्य है।")),
            Map.entry("Signature of the Applicant", new Translation("விண்ணப்பதாரரின் கையொப்பம்", "आवेदक के हस्ताक्षर")),
            Map.entry("Left Thumb Impression", new Translation("இடது பெருவிரல் ரேகை", "बायें अंगूठे का निशान"))
    );

    public static String get(String englishKey, String lang) {
        Translation t = LABELS.get(englishKey);
        if (t == null) {
            throw new IllegalStateException(
                    "No " + lang + " translation registered for label \"" + englishKey + "\" — add it to PersonalFileLabels");
        }
        return "hi".equals(lang) ? t.hi() : t.ta();
    }
}
