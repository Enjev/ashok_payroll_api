package com.jeevantech.payroll.util;

import java.util.regex.Pattern;

/**
 * Utility class for masking Personally Identifiable Information (PII) in logs.
 * 
 * Masks:
 * - Email addresses
 * - Phone/Mobile numbers
 * - Account numbers
 * - PAN numbers
 * - Aadhaar numbers
 */
public final class PiiMasker {

    private PiiMasker() {
        // Utility class
    }

    // Patterns for PII detection
    private static final Pattern EMAIL_PATTERN = Pattern.compile(
            "([a-zA-Z0-9._%+-]+)@([a-zA-Z0-9.-]+\\.[a-zA-Z]{2,})"
    );
    
    private static final Pattern PHONE_PATTERN = Pattern.compile(
            "\\b([6-9]\\d{2})(\\d{4})(\\d{3})\\b"
    );
    
    private static final Pattern ACCOUNT_PATTERN = Pattern.compile(
            "\\b(\\d{4})(\\d+)(\\d{4})\\b"
    );
    
    private static final Pattern PAN_PATTERN = Pattern.compile(
            "\\b([A-Z]{3})([A-Z]{2})(\\d{4})([A-Z])\\b"
    );
    
    private static final Pattern AADHAAR_PATTERN = Pattern.compile(
            "\\b(\\d{4})(\\d{4})(\\d{4})\\b"
    );

    /**
     * Mask all PII in the given string.
     */
    public static String maskAll(String input) {
        if (input == null || input.isEmpty()) {
            return input;
        }
        
        String result = input;
        result = maskEmail(result);
        result = maskPhone(result);
        result = maskAccountNumber(result);
        result = maskPan(result);
        result = maskAadhaar(result);
        
        return result;
    }

    /**
     * Mask email addresses: john.doe@example.com → j***e@e***e.com
     */
    public static String maskEmail(String input) {
        if (input == null) return null;
        return EMAIL_PATTERN.matcher(input).replaceAll(match -> {
            String local = match.group(1);
            String domain = match.group(2);
            return maskMiddle(local, 1, 1) + "@" + maskMiddle(domain, 1, 4);
        });
    }

    /**
     * Mask phone numbers: 9876543210 → 987****210
     */
    public static String maskPhone(String input) {
        if (input == null) return null;
        return PHONE_PATTERN.matcher(input).replaceAll("$1****$3");
    }

    /**
     * Mask account numbers: 12345678901234 → 1234******1234
     */
    public static String maskAccountNumber(String input) {
        if (input == null) return null;
        return ACCOUNT_PATTERN.matcher(input).replaceAll(match -> {
            String first = match.group(1);
            String middle = match.group(2);
            String last = match.group(3);
            return first + "*".repeat(middle.length()) + last;
        });
    }

    /**
     * Mask PAN numbers: ABCDE1234F → ABC**1234*
     */
    public static String maskPan(String input) {
        if (input == null) return null;
        return PAN_PATTERN.matcher(input).replaceAll("$1**$3*");
    }

    /**
     * Mask Aadhaar numbers: 123456789012 → ****-****-9012
     */
    public static String maskAadhaar(String input) {
        if (input == null) return null;
        return AADHAAR_PATTERN.matcher(input).replaceAll("****-****-$3");
    }

    /**
     * Mask name: John Doe → J*** D**
     */
    public static String maskName(String name) {
        if (name == null || name.isEmpty()) return name;
        
        String[] parts = name.split("\\s+");
        StringBuilder result = new StringBuilder();
        
        for (int i = 0; i < parts.length; i++) {
            if (i > 0) result.append(" ");
            if (parts[i].length() > 0) {
                result.append(parts[i].charAt(0));
                result.append("*".repeat(Math.max(0, parts[i].length() - 1)));
            }
        }
        
        return result.toString();
    }

    /**
     * Helper to mask middle portion of a string, keeping first and last characters.
     */
    private static String maskMiddle(String input, int keepStart, int keepEnd) {
        if (input == null || input.length() <= keepStart + keepEnd) {
            return input;
        }
        
        String start = input.substring(0, keepStart);
        String end = input.substring(input.length() - keepEnd);
        int maskLength = input.length() - keepStart - keepEnd;
        
        return start + "*".repeat(Math.max(0, maskLength)) + end;
    }
}

