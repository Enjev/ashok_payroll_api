package com.jeevantech.payroll.service.auth;

import com.jeevantech.payroll.dto.request.auth.VerifyOtpRequest;
import com.jeevantech.payroll.exception.InvalidCredentialsException;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.interceptor.TransactionAttribute;

import static org.junit.jupiter.api.Assertions.assertFalse;

class OtpLockoutTransactionTest {

    /** Rolling back on a wrong code discards the attempt count, and the account never locks. */
    @Test
    void aWrongOtpDoesNotRollBackTheAttemptCount() throws NoSuchMethodException {
        TransactionAttribute attribute = new AnnotationTransactionAttributeSource().getTransactionAttribute(
                AuthService.class.getMethod("verifyOtp", VerifyOtpRequest.class), AuthService.class);

        assertFalse(attribute.rollbackOn(new InvalidCredentialsException("Invalid or expired OTP")));
    }
}
