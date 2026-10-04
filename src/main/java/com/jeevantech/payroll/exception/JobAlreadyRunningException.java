package com.jeevantech.payroll.exception;

/**
 * Raised when a job of the same type and period is already running.
 *
 * <p>It stays an {@link IllegalStateException} (the job lock and its tests rely on that), but being a
 * distinct type lets the global handler show its message to the user, which is written for them and
 * contains no internals, instead of the generic "invalid state" text.</p>
 */
public class JobAlreadyRunningException extends IllegalStateException {
    public JobAlreadyRunningException(String message) {
        super(message);
    }
}
