package com.jeevantech.payroll.entity.auth;

public enum UserType {
    /** A company employee; the account is linked to an employee record. */
    EMPLOYEE,
    /** Our support team; not on the company's payroll, no employee record. */
    SUPPORT
}
