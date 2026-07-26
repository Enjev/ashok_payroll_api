package com.jeevantech.payroll.util;

import com.jeevantech.payroll.exception.ValidationException;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Indian FY April–March, encoded as {@code YYYY-YYYY} (e.g. 2025-2026).
 */
public final class IndianFinancialYear {

    private static final Pattern FY = Pattern.compile("^(\\d{4})-(\\d{4})$");

    private IndianFinancialYear() {
    }

    public static void validateFormat(String fy) {
        if (fy == null || !FY.matcher(fy).matches()) {
            throw new ValidationException("financialYear must be in format YYYY-YYYY (e.g. 2025-2026)");
        }
    }

    /** First pay month (YYYY-MM) included in FY, inclusive. */
    public static String firstPayMonth(String fy) {
        Matcher m = match(fy);
        int y1 = Integer.parseInt(m.group(1));
        return String.format("%04d-04", y1);
    }

    /** Last pay month (YYYY-MM) included in FY, inclusive. */
    public static String lastPayMonth(String fy) {
        Matcher m = match(fy);
        int y2 = Integer.parseInt(m.group(2));
        return String.format("%04d-03", y2);
    }

    private static Matcher match(String fy) {
        Matcher m = FY.matcher(fy);
        if (!m.matches()) {
            throw new ValidationException("financialYear must be in format YYYY-YYYY");
        }
        return m;
    }
}
