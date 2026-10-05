package com.jeevantech.payroll.exception;

/** Releasing the last active member closes the task, so the caller must confirm first. Maps to 409. */
public class TaskCloseConfirmationRequiredException extends RuntimeException {

    public static final String CODE = "LAST_MEMBER_CONFIRM_REQUIRED";

    public TaskCloseConfirmationRequiredException() {
        super("This is the last active member. Releasing them will close the task.");
    }
}
