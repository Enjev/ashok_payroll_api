package com.jeevantech.payroll.service.master;

import com.jeevantech.payroll.exception.ValidationException;

import java.math.BigDecimal;
import java.util.regex.Pattern;

/**
 * Parses the stored rate multiplier text (for example "1.5X", "2", "1.5x") into a number.
 * A valid multiplier is strictly greater than 0 and at most {@link #MAX}.
 */
public final class RateMultiplierParser {

    public static final BigDecimal MAX = new BigDecimal("5.0");
    private static final Pattern FORMAT = Pattern.compile("^(\\d+(?:\\.\\d+)?)\\s*[xX]?$");

    private RateMultiplierParser() {
    }

    /** Strict parse for the save path. Throws {@link ValidationException} with a clear message. */
    public static BigDecimal parseStrict(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new ValidationException("Multiplier value is required");
        }
        var m = FORMAT.matcher(raw.trim());
        if (!m.matches()) {
            throw new ValidationException("Multiplier must be a number such as 1.5 or 1.5X");
        }
        BigDecimal value = new BigDecimal(m.group(1));
        if (value.signum() <= 0) {
            throw new ValidationException("Multiplier must be greater than 0");
        }
        if (value.compareTo(MAX) > 0) {
            throw new ValidationException("Multiplier must not be more than " + MAX.toPlainString() + "X");
        }
        return value;
    }

    /** Lenient parse for the payroll engine reading old rows. Returns null when the text is not a usable multiplier. */
    public static BigDecimal parseOrNull(String raw) {
        try {
            return parseStrict(raw);
        } catch (ValidationException e) {
            return null;
        }
    }
}
