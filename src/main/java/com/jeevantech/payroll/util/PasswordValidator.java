package com.jeevantech.payroll.util;

import com.jeevantech.payroll.exception.InvalidPasswordException;
import org.springframework.stereotype.Component;

import java.util.regex.Pattern;

@Component
public class PasswordValidator {

    /** Single message for the password rule, shown by @StrongPassword and the client. */
    public static final String POLICY_MESSAGE =
            "Password must be at least 8 characters and contain an uppercase letter, a lowercase letter, a digit and a special character";

    private static final int MIN_LENGTH = 8;
    private static final Pattern UPPERCASE_PATTERN = Pattern.compile("[A-Z]");
    private static final Pattern LOWERCASE_PATTERN = Pattern.compile("[a-z]");
    private static final Pattern DIGIT_PATTERN = Pattern.compile("[0-9]");
    private static final Pattern SPECIAL_CHAR_PATTERN = Pattern.compile("[^A-Za-z0-9]");

    /** The one password rule: min 8, upper + lower + digit + special (non-alphanumeric). */
    public static boolean isStrong(String password) {
        return password != null
                && password.length() >= MIN_LENGTH
                && UPPERCASE_PATTERN.matcher(password).find()
                && LOWERCASE_PATTERN.matcher(password).find()
                && DIGIT_PATTERN.matcher(password).find()
                && SPECIAL_CHAR_PATTERN.matcher(password).find();
    }

    public void validatePassword(String password) {
        if (password == null || password.length() < MIN_LENGTH) {
            throw new InvalidPasswordException("Password must be at least " + MIN_LENGTH + " characters long");
        }

        if (!UPPERCASE_PATTERN.matcher(password).find()) {
            throw new InvalidPasswordException("Password must contain at least one uppercase letter");
        }

        if (!LOWERCASE_PATTERN.matcher(password).find()) {
            throw new InvalidPasswordException("Password must contain at least one lowercase letter");
        }

        if (!DIGIT_PATTERN.matcher(password).find()) {
            throw new InvalidPasswordException("Password must contain at least one digit");
        }

        if (!SPECIAL_CHAR_PATTERN.matcher(password).find()) {
            throw new InvalidPasswordException("Password must contain at least one special character");
        }
    }
}

