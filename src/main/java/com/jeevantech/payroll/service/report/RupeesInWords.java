package com.jeevantech.payroll.service.report;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * Spells out a whole-rupee amount the way an Indian statutory form does — grouped by the
 * Indian numbering convention (crore, lakh, thousand, not the Western million/billion) and
 * closed with "Only" — in the pack's own language, since this ships bilingual (English +
 * Tamil, or English + Hindi) and the amount belongs on the same line as the rest of that
 * language's text.
 *
 * <p>Exists for the blank "( ... )" gap after the wage figure on the appointment letter.
 * That line states the wage as a written amount specifically so a later alteration of the
 * digits is visibly inconsistent with the words — the printed digits and the written words
 * are meant to cross-check each other, the way a cheque states an amount twice. A blank gap
 * defeated that purpose outright.
 *
 * <p>Tamil and Hindi are not transliterations of the English algorithm: both languages have
 * irregular, largely non-compositional words for 1–99 (Hindi "इक्कीस" for 21 bears no
 * resemblance to "बीस" + "एक"; Tamil sandhi-fuses a decade word with a following digit word,
 * e.g. "இருபது" + "ஒன்று" becomes "இருபத்தொன்று"), so each keeps its own lookup table for
 * 0–99 rather than deriving compounds from smaller pieces. Two further points of divergence,
 * kept deliberately narrow to stay confident of correctness at the magnitudes a wage figure
 * actually reaches:
 * <ul>
 *   <li>Tamil fuses "நூறு" (hundred) to "நூற்று" immediately before a nonzero remainder
 *       (500+20 is "ஐந்நூற்று இருபது", not "ஐந்நூறு இருபது") — this is the one sandhi rule
 *       applied beyond the fixed 0–99 and hundred-multiple tables, chosen because it is the
 *       rule a two- or three-digit wage will actually exercise.</li>
 *   <li>Thousand/lakh/crore are deliberately NOT sandhi-fused with what follows (kept as
 *       separate words, e.g. "ஆயிரம் இருபது" rather than the classical "ஆயிரத்து இருபது").
 *       Slightly more literal Tamil, but unambiguous, and it avoids extending the same
 *       fusion rule to magnitudes this report has no real cases to check it against.</li>
 * </ul>
 */
public final class RupeesInWords {

    private RupeesInWords() {
    }

    /**
     * @param amount any non-negative amount; fractional paise are rounded away, since the
     *               wage figure itself already prints with no decimals
     * @param lang   "ta" or "hi" for the pack's second language; anything else (including
     *               null) falls back to English
     * @return e.g. "Five Hundred Twenty Rupees Only" / "ஐந்நூற்று இருபது ரூபாய் மட்டும்" /
     *         "पांच सौ बीस रुपये केवल", or "" for a null or negative amount (negative can't
     *         occur for a wage, but failing quietly here beats throwing out of a template)
     */
    public static String forAmount(BigDecimal amount, String lang) {
        if (amount == null || amount.signum() < 0) {
            return "";
        }
        long rupees = amount.setScale(0, RoundingMode.HALF_UP).longValueExact();
        if ("ta".equalsIgnoreCase(lang)) {
            return Tamil.rupees(rupees);
        }
        if ("hi".equalsIgnoreCase(lang)) {
            return Hindi.rupees(rupees);
        }
        return English.rupees(rupees);
    }

    /** The Indian grouping shared by all three languages: crore / lakh / thousand / hundred
     *  / remainder(0-99). Each group's own multiplier (crore, lakh, thousand counts) is
     *  itself always under 100, so it can be spelled with the same 0-99 table as the
     *  remainder. */
    private record Groups(long crore, long lakh, long thousand, long hundred, long remainder) {
        static Groups of(long value) {
            long crore = value / 1_00_00_000;
            value %= 1_00_00_000;
            long lakh = value / 1_00_000;
            value %= 1_00_000;
            long thousand = value / 1_000;
            value %= 1_000;
            long hundred = value / 100;
            long remainder = value % 100;
            return new Groups(crore, lakh, thousand, hundred, remainder);
        }
    }

    // ─────────────────────────────────────────── English ───────────────────────────────

    private static final class English {
        private static final String[] UNITS = {
                "", "One", "Two", "Three", "Four", "Five", "Six", "Seven", "Eight", "Nine",
                "Ten", "Eleven", "Twelve", "Thirteen", "Fourteen", "Fifteen", "Sixteen",
                "Seventeen", "Eighteen", "Nineteen"
        };
        private static final String[] TENS = {
                "", "", "Twenty", "Thirty", "Forty", "Fifty", "Sixty", "Seventy", "Eighty", "Ninety"
        };

        static String rupees(long value) {
            if (value == 0) {
                return "Zero Rupees Only";
            }
            String unit = value == 1 ? " Rupee Only" : " Rupees Only";
            return capitalize(spell(value)) + unit;
        }

        private static String spell(long value) {
            Groups g = Groups.of(value);
            StringBuilder out = new StringBuilder();
            if (g.crore() > 0) {
                out.append(underHundred(g.crore())).append(" Crore ");
            }
            if (g.lakh() > 0) {
                out.append(underHundred(g.lakh())).append(" Lakh ");
            }
            if (g.thousand() > 0) {
                out.append(underHundred(g.thousand())).append(" Thousand ");
            }
            if (g.hundred() > 0) {
                out.append(UNITS[(int) g.hundred()]).append(" Hundred ");
            }
            if (g.remainder() > 0) {
                if (out.length() > 0) {
                    out.append("and ");
                }
                out.append(underHundred(g.remainder()));
            }
            return out.toString().trim();
        }

        private static String underHundred(long value) {
            if (value < 20) {
                return UNITS[(int) value];
            }
            String tens = TENS[(int) (value / 10)];
            long unit = value % 10;
            return unit == 0 ? tens : tens + "-" + UNITS[(int) unit].toLowerCase();
        }

        private static String capitalize(String value) {
            return value.isEmpty() ? value : Character.toUpperCase(value.charAt(0)) + value.substring(1);
        }
    }

    // ──────────────────────────────────────────── Hindi ────────────────────────────────

    private static final class Hindi {
        // 0-99, hard-coded rather than composed: Hindi's tens/units words are largely
        // irregular (21 is "इक्कीस", not "बीस" + "एक"), so there is no compact rule to
        // derive them from.
        private static final String[] WORDS = {
                "शून्य", "एक", "दो", "तीन", "चार", "पांच", "छह", "सात", "आठ", "नौ",
                "दस", "ग्यारह", "बारह", "तेरह", "चौदह", "पंद्रह", "सोलह", "सत्रह", "अठारह", "उन्नीस",
                "बीस", "इक्कीस", "बाईस", "तेईस", "चौबीस", "पच्चीस", "छब्बीस", "सत्ताईस", "अट्ठाईस", "उनतीस",
                "तीस", "इकतीस", "बत्तीस", "तैंतीस", "चौंतीस", "पैंतीस", "छत्तीस", "सैंतीस", "अड़तीस", "उनतालीस",
                "चालीस", "इकतालीस", "बयालीस", "तैंतालीस", "चौंतालीस", "पैंतालीस", "छियालीस", "सैंतालीस", "अड़तालीस", "उनचास",
                "पचास", "इक्यावन", "बावन", "तिरपन", "चौवन", "पचपन", "छप्पन", "सत्तावन", "अट्ठावन", "उनसठ",
                "साठ", "इकसठ", "बासठ", "तिरसठ", "चौंसठ", "पैंसठ", "छियासठ", "सड़सठ", "अड़सठ", "उनहत्तर",
                "सत्तर", "इकहत्तर", "बहत्तर", "तिहत्तर", "चौहत्तर", "पचहत्तर", "छिहत्तर", "सतहत्तर", "अठहत्तर", "उनासी",
                "अस्सी", "इक्यासी", "बयासी", "तिरासी", "चौरासी", "पचासी", "छियासी", "सत्तासी", "अट्ठासी", "नवासी",
                "नब्बे", "इक्यानवे", "बानवे", "तिरानवे", "चौरानवे", "पंचानवे", "छियानवे", "सत्तानवे", "अट्ठानवे", "निन्यानवे"
        };

        static String rupees(long value) {
            if (value == 0) {
                return "शून्य रुपये केवल";
            }
            // "रुपया" is the singular; "रुपये" the plural — unlike Tamil's "ரூபாய்", which
            // doesn't inflect for this at all.
            String unit = value == 1 ? " रुपया केवल" : " रुपये केवल";
            return spell(value) + unit;
        }

        private static String spell(long value) {
            Groups g = Groups.of(value);
            StringBuilder out = new StringBuilder();
            if (g.crore() > 0) {
                out.append(WORDS[(int) g.crore()]).append(" करोड़ ");
            }
            if (g.lakh() > 0) {
                out.append(WORDS[(int) g.lakh()]).append(" लाख ");
            }
            if (g.thousand() > 0) {
                out.append(WORDS[(int) g.thousand()]).append(" हज़ार ");
            }
            if (g.hundred() > 0) {
                // Regular in Hindi, unlike Tamil: no fused hundred-multiple words needed.
                out.append(WORDS[(int) g.hundred()]).append(" सौ ");
            }
            if (g.remainder() > 0) {
                out.append(WORDS[(int) g.remainder()]);
            }
            return out.toString().trim();
        }
    }

    // ──────────────────────────────────────────── Tamil ────────────────────────────────

    private static final class Tamil {
        // 0-99. Tamil compounds a decade word with a following digit word by sandhi (e.g.
        // "இருபது" + "ஒன்று" -> "இருபத்தொன்று"), not by concatenation, so this is a fixed
        // table rather than a composed one, same reasoning as Hindi above.
        private static final String[] WORDS = {
                "பூஜ்ஜியம்", "ஒன்று", "இரண்டு", "மூன்று", "நான்கு", "ஐந்து", "ஆறு", "ஏழு", "எட்டு", "ஒன்பது",
                "பத்து", "பதினொன்று", "பன்னிரண்டு", "பதின்மூன்று", "பதினான்கு", "பதினைந்து", "பதினாறு", "பதினேழு", "பதினெட்டு", "பத்தொன்பது",
                "இருபது", "இருபத்தொன்று", "இருபத்திரண்டு", "இருபத்துமூன்று", "இருபத்துநான்கு", "இருபத்தைந்து", "இருபத்தாறு", "இருபத்தேழு", "இருபத்தெட்டு", "இருபத்தொன்பது",
                "முப்பது", "முப்பத்தொன்று", "முப்பத்திரண்டு", "முப்பத்துமூன்று", "முப்பத்துநான்கு", "முப்பத்தைந்து", "முப்பத்தாறு", "முப்பத்தேழு", "முப்பத்தெட்டு", "முப்பத்தொன்பது",
                "நாற்பது", "நாற்பத்தொன்று", "நாற்பத்திரண்டு", "நாற்பத்துமூன்று", "நாற்பத்துநான்கு", "நாற்பத்தைந்து", "நாற்பத்தாறு", "நாற்பத்தேழு", "நாற்பத்தெட்டு", "நாற்பத்தொன்பது",
                "ஐம்பது", "ஐம்பத்தொன்று", "ஐம்பத்திரண்டு", "ஐம்பத்துமூன்று", "ஐம்பத்துநான்கு", "ஐம்பத்தைந்து", "ஐம்பத்தாறு", "ஐம்பத்தேழு", "ஐம்பத்தெட்டு", "ஐம்பத்தொன்பது",
                "அறுபது", "அறுபத்தொன்று", "அறுபத்திரண்டு", "அறுபத்துமூன்று", "அறுபத்துநான்கு", "அறுபத்தைந்து", "அறுபத்தாறு", "அறுபத்தேழு", "அறுபத்தெட்டு", "அறுபத்தொன்பது",
                "எழுபது", "எழுபத்தொன்று", "எழுபத்திரண்டு", "எழுபத்துமூன்று", "எழுபத்துநான்கு", "எழுபத்தைந்து", "எழுபத்தாறு", "எழுபத்தேழு", "எழுபத்தெட்டு", "எழுபத்தொன்பது",
                "எண்பது", "எண்பத்தொன்று", "எண்பத்திரண்டு", "எண்பத்துமூன்று", "எண்பத்துநான்கு", "எண்பத்தைந்து", "எண்பத்தாறு", "எண்பத்தேழு", "எண்பத்தெட்டு", "எண்பத்தொன்பது",
                "தொண்ணூறு", "தொண்ணூற்றொன்று", "தொண்ணூற்றிரண்டு", "தொண்ணூற்றுமூன்று", "தொண்ணூற்றுநான்கு", "தொண்ணூற்றைந்து", "தொண்ணூற்றாறு", "தொண்ணூற்றேழு", "தொண்ணூற்றெட்டு", "தொண்ணூற்றொன்பது"
        };

        // The fused hundred-multiple words (100, 200, ... 900) are irregular sandhi forms,
        // not "digit word" + "நூறு" concatenation — 900 in particular ("தொள்ளாயிரம்") bears
        // no resemblance to "ஒன்பது" + "நூறு" at all.
        private static final String[] HUNDREDS = {
                "", "நூறு", "இருநூறு", "முன்னூறு", "நானூறு", "ஐந்நூறு", "அறுநூறு", "எழுநூறு", "எண்ணூறு", "தொள்ளாயிரம்"
        };

        // Same words, fused with a following nonzero remainder ("நூறு" -> "நூற்று" before
        // the next digit word) — the one sandhi rule applied past the fixed tables above,
        // because it is the rule an ordinary two/three-digit wage will actually hit
        // (520 is "ஐந்நூற்று இருபது", not the disjointed "ஐந்நூறு இருபது").
        private static final String[] HUNDREDS_FUSED = {
                "", "நூற்று", "இருநூற்று", "முன்னூற்று", "நானூற்று", "ஐந்நூற்று", "அறுநூற்று", "எழுநூற்று", "எண்ணூற்று", "தொள்ளாயிரத்து"
        };

        static String rupees(long value) {
            if (value == 0) {
                return "பூஜ்ஜியம் ரூபாய் மட்டும்";
            }
            return spell(value) + " ரூபாய் மட்டும்";
        }

        private static String spell(long value) {
            Groups g = Groups.of(value);
            StringBuilder out = new StringBuilder();
            if (g.crore() > 0) {
                out.append(scaleMultiple(g.crore(), "கோடி")).append(' ');
            }
            if (g.lakh() > 0) {
                out.append(scaleMultiple(g.lakh(), "லட்சம்")).append(' ');
            }
            if (g.thousand() > 0) {
                out.append(scaleMultiple(g.thousand(), "ஆயிரம்")).append(' ');
            }
            if (g.hundred() > 0) {
                out.append(g.remainder() > 0
                        ? HUNDREDS_FUSED[(int) g.hundred()]
                        : HUNDREDS[(int) g.hundred()]).append(' ');
            }
            if (g.remainder() > 0) {
                out.append(WORDS[(int) g.remainder()]);
            }
            return out.toString().trim();
        }

        /** "ஆயிரம்"/"லட்சம்"/"கோடி" already mean "one thousand/lakh/crore" on their own —
         *  a multiplier of exactly 1 stays bare ("ஆயிரம்"), not "ஒன்று ஆயிரம்", the same
         *  way "நூறு" alone means 100 with no leading "ஒன்று". */
        private static String scaleMultiple(long multiplier, String scaleWord) {
            return multiplier == 1 ? scaleWord : WORDS[(int) multiplier] + " " + scaleWord;
        }
    }
}
