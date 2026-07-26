package com.jeevantech.payroll.exception;

public class InsufficientPermissionsException extends RuntimeException {
    public InsufficientPermissionsException(String message) {
        super(message);
    }

    public InsufficientPermissionsException() {
        super("You do not have sufficient permissions to perform this action");
    }
}

