package com.jeevantech.payroll.service.process.readiness;

/**
 * One problem found for one employee.
 *
 * @param severity BLOCKER stops the batch moving to Step 2 until it is fixed or the employee is held
 *                 back; WARNING is shown but does not stop anything.
 * @param fixPath  the client route where it can be fixed, so the report can link straight to it.
 */
public record ReadinessIssue(String empNo, String area, String code, Severity severity,
                             String message, String fixPath) {

    public enum Severity { BLOCKER, WARNING }

    public static ReadinessIssue blocker(String empNo, String area, String code, String message, String fixPath) {
        return new ReadinessIssue(empNo, area, code, Severity.BLOCKER, message, fixPath);
    }

    public static ReadinessIssue warning(String empNo, String area, String code, String message, String fixPath) {
        return new ReadinessIssue(empNo, area, code, Severity.WARNING, message, fixPath);
    }
}
