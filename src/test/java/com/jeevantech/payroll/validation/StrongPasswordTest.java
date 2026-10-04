package com.jeevantech.payroll.validation;

import com.jeevantech.payroll.dto.request.auth.ChangePasswordRequest;
import com.jeevantech.payroll.dto.request.auth.ResetPasswordRequest;
import com.jeevantech.payroll.dto.request.auth.SignupRequest;
import com.jeevantech.payroll.util.PasswordValidator;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class StrongPasswordTest {

    private static ValidatorFactory factory;
    private static Validator validator;

    @BeforeAll
    static void init() {
        factory = Validation.buildDefaultValidatorFactory();
        validator = factory.getValidator();
    }

    @AfterAll
    static void close() {
        factory.close();
    }

    private static int violations(String password) {
        int signup = validator.validate(SignupRequest.builder().empNo("EMP0001").username("user1")
                .email("a@b.com").password(password).build()).size();
        int change = validator.validate(ChangePasswordRequest.builder().currentPassword("x").newPassword(password).build()).size();
        int reset = validator.validate(ResetPasswordRequest.builder().resetToken("t").newPassword(password).build()).size();
        assertEquals(signup, change, "signup and change must agree for: " + password);
        assertEquals(signup, reset, "signup and reset must agree for: " + password);
        return signup;
    }

    @ParameterizedTest
    @ValueSource(strings = {"Abcdef1!", "Str0ng#Pass", "Zz9_aaaa"})
    void validPasswordsAcceptedEverywhere(String password) {
        assertEquals(0, violations(password));
        assertTrue(PasswordValidator.isStrong(password));
    }

    @ParameterizedTest
    @ValueSource(strings = {"Ab1!", "abcdefg1!", "ABCDEFG1!", "Abcdefgh!", "Abcdefg12", "password"})
    void weakPasswordsRejectedEverywhere(String password) {
        assertEquals(1, violations(password));
        assertTrue(!PasswordValidator.isStrong(password));
    }

    @ParameterizedTest
    @ValueSource(strings = {"Abcdef1!", "weak"})
    void serviceValidatorAgreesWithConstraint(String password) {
        boolean serviceAccepts;
        try {
            new PasswordValidator().validatePassword(password);
            serviceAccepts = true;
        } catch (RuntimeException e) {
            serviceAccepts = false;
        }
        assertEquals(serviceAccepts, violations(password) == 0);
    }
}
