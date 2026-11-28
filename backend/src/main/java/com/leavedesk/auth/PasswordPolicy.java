package com.leavedesk.auth;

import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

import com.leavedesk.common.error.ApiException;
import com.leavedesk.common.error.ErrorCode;

/** The rules every new password must meet (REQ-AUTH-02). */
public final class PasswordPolicy {

    static final int MIN_LENGTH = 12;
    /** BCrypt only reads the first 72 bytes and Spring Security refuses to hash longer input. */
    static final int MAX_BYTES = 72;
    static final int REQUIRED_CHARACTER_KINDS = 3;
    /** Very short email names (such as "al") would forbid ordinary letter pairs, so they are not checked. */
    static final int MIN_CHECKED_EMAIL_NAME = 3;

    private PasswordPolicy() {
    }

    /** @return the first rule the password breaks, or empty when it is acceptable */
    public static Optional<String> violation(String password, String email) {
        int length = password.codePointCount(0, password.length());
        if (length < MIN_LENGTH) {
            return Optional.of("Use at least " + MIN_LENGTH + " characters.");
        }
        if (password.getBytes(StandardCharsets.UTF_8).length > MAX_BYTES) {
            return Optional.of("Use no more than " + MAX_BYTES + " characters (fewer with accented letters or emoji).");
        }
        int at = email.indexOf('@');
        String emailName = (at < 0 ? email : email.substring(0, at)).toLowerCase(Locale.ROOT);
        if (emailName.length() >= MIN_CHECKED_EMAIL_NAME && password.toLowerCase(Locale.ROOT).contains(emailName)) {
            return Optional.of("Do not include the part of your email address before the @.");
        }
        if (characterKinds(password) < REQUIRED_CHARACTER_KINDS) {
            return Optional.of("Use at least three of these: lowercase letters, uppercase letters, digits and symbols.");
        }
        return Optional.empty();
    }

    /** Rejects the password with a field error on {@code field}, in the same shape as request validation errors. */
    public static void require(String password, String email, String field) {
        violation(password, email).ifPresent(message -> {
            throw new ApiException(ErrorCode.VALIDATION_FAILED, ErrorCode.VALIDATION_FAILED.defaultMessage(),
                    Map.of("errors", Map.of(field, message)));
        });
    }

    private static int characterKinds(String password) {
        boolean lower = false;
        boolean upper = false;
        boolean digit = false;
        boolean symbol = false;
        for (int codePoint : password.codePoints().toArray()) {
            if (Character.isLowerCase(codePoint)) {
                lower = true;
            } else if (Character.isUpperCase(codePoint)) {
                upper = true;
            } else if (Character.isDigit(codePoint)) {
                digit = true;
            } else if (!Character.isLetter(codePoint)) {
                symbol = true;
            }
        }
        return (lower ? 1 : 0) + (upper ? 1 : 0) + (digit ? 1 : 0) + (symbol ? 1 : 0);
    }
}
