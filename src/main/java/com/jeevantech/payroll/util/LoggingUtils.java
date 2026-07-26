package com.jeevantech.payroll.util;

import org.slf4j.MDC;

import java.util.UUID;

/**
 * Utility class for structured logging with correlation IDs and context.
 */
public final class LoggingUtils {

    private LoggingUtils() {
        // Utility class
    }

    public static final String CORRELATION_ID = "correlationId";
    public static final String USER_ID = "userId";
    public static final String EMPLOYEE_NO = "employeeNo";
    public static final String REQUEST_PATH = "requestPath";
    public static final String CLIENT_IP = "clientIP";

    /**
     * Generate a new correlation ID.
     */
    public static String generateCorrelationId() {
        return UUID.randomUUID().toString().substring(0, 8);
    }

    /**
     * Set correlation ID in MDC.
     */
    public static void setCorrelationId(String correlationId) {
        MDC.put(CORRELATION_ID, correlationId);
    }

    /**
     * Get correlation ID from MDC.
     */
    public static String getCorrelationId() {
        return MDC.get(CORRELATION_ID);
    }

    /**
     * Set user context in MDC.
     */
    public static void setUserContext(String userId) {
        MDC.put(USER_ID, userId);
    }

    /**
     * Set employee context in MDC (for employee-specific operations).
     */
    public static void setEmployeeContext(String employeeNo) {
        MDC.put(EMPLOYEE_NO, maskMiddle(employeeNo));
    }

    /**
     * Set request context in MDC.
     */
    public static void setRequestContext(String path, String clientIP) {
        MDC.put(REQUEST_PATH, path);
        MDC.put(CLIENT_IP, clientIP);
    }

    /**
     * Clear all MDC context.
     */
    public static void clearContext() {
        MDC.clear();
    }

    /**
     * Helper to mask middle portion of a string.
     */
    private static String maskMiddle(String input) {
        if (input == null || input.length() <= 4) {
            return input;
        }
        int keepStart = 2;
        int keepEnd = 2;
        String start = input.substring(0, keepStart);
        String end = input.substring(input.length() - keepEnd);
        int maskLength = input.length() - keepStart - keepEnd;
        return start + "*".repeat(Math.max(0, maskLength)) + end;
    }
}

