package com.jeevantech.payroll.exception;

/**
 * Thrown when a PayrollRun state transition is invalid (e.g. approving a DRAFT run).
 * Maps to HTTP 409 Conflict in the GlobalExceptionHandler.
 */
public class PayrollRunStateException extends RuntimeException {

    public PayrollRunStateException(String message) {
        super(message);
    }

    public PayrollRunStateException(Long runId, String currentStatus, String requiredStatus) {
        super(String.format(
                "PayrollRun #%d cannot be transitioned: current status is '%s' but '%s' is required.",
                runId, currentStatus, requiredStatus));
    }
}
