package com.jeevantech.payroll.validation;

import com.jeevantech.payroll.util.PasswordValidator;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;

/** Null is left to @NotBlank; anything else must satisfy {@link PasswordValidator#isStrong}. */
public class StrongPasswordValidator implements ConstraintValidator<StrongPassword, String> {
    @Override
    public boolean isValid(String value, ConstraintValidatorContext context) {
        return value == null || PasswordValidator.isStrong(value);
    }
}
