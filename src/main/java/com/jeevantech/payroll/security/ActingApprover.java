package com.jeevantech.payroll.security;

import com.jeevantech.payroll.exception.ValidationException;

/**
 * Who a decision is recorded against. The approval requests carry an employee number, and trusting it
 * let anyone holding the approve permission record a decision under another person's name.
 */
public final class ActingApprover {

    private ActingApprover() {
    }

    /**
     * @param named the approver in the request body; may be blank
     * @return the signed-in employee's number
     * @throws ValidationException when the caller is not an employee, or names someone else
     */
    public static String empNo(String named) {
        String own = SecurityUtils.currentEmpNo()
                .orElseThrow(() -> new ValidationException("Only a signed-in employee can approve or reject this."));
        if (named != null && !named.isBlank() && !named.trim().equals(own)) {
            throw new ValidationException("You can only approve or reject as yourself.");
        }
        return own;
    }
}
