package com.jeevantech.payroll.exception;

public class EmployeeNotFoundException extends RuntimeException {
    public EmployeeNotFoundException(String message) {
        super(message);
    }

    public EmployeeNotFoundException(String empNo, String field) {
        super(String.format("Employee not found with %s: %s", field, empNo));
    }
}

