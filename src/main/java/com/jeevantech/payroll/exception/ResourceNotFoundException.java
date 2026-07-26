package com.jeevantech.payroll.exception;

public class ResourceNotFoundException extends RuntimeException {
    public ResourceNotFoundException(String message) {
        super(message);
    }

    public ResourceNotFoundException(String resourceName, String fieldName, Object fieldValue) {
        super(String.format("%s not found with %s: '%s'. Please verify the value exists in the system or contact your administrator.", 
            resourceName, fieldName, fieldValue));
    }
}

