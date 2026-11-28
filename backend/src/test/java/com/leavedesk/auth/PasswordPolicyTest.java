package com.leavedesk.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Map;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import com.leavedesk.common.error.ApiException;
import com.leavedesk.common.error.ErrorCode;

@Tag("REQ-AUTH-02")
class PasswordPolicyTest {

    private static final String EMAIL = "jsmith@example.com";
    private static final String TOO_SHORT = "Use at least 12 characters.";
    private static final String TOO_LONG = "Use no more than 72 characters (fewer with accented letters or emoji).";
    private static final String EMAIL_NAME = "Do not include the part of your email address before the @.";
    private static final String KINDS = "Use at least three of these: lowercase letters, uppercase letters, digits "
            + "and symbols.";

    @Test
    void twelveCharactersIsTheMinimum() {
        assertThat(PasswordPolicy.violation("Abcdefgh-12", EMAIL)).contains(TOO_SHORT);
        assertThat(PasswordPolicy.violation("Abcdefgh-123", EMAIL)).isEmpty();
        assertThat(PasswordPolicy.violation("", EMAIL)).contains(TOO_SHORT);
    }

    @Test
    void lengthCountsCharactersNotUtf16Units() {
        // Nine emoji and two letters are 20 UTF-16 units but only 11 characters.
        assertThat(PasswordPolicy.violation("😀".repeat(9) + "A1", EMAIL)).contains(TOO_SHORT);
    }

    @Test
    void seventyTwoBytesIsTheMaximumBecauseBcryptIgnoresTheRest() {
        assertThat(PasswordPolicy.violation("Aa1-" + "x".repeat(68), EMAIL)).isEmpty();
        assertThat(PasswordPolicy.violation("Aa1-" + "x".repeat(69), EMAIL)).contains(TOO_LONG);
    }

    @Test
    void multiByteCharactersCountTowardsTheByteLimit() {
        // 2 + 35 × 2 = 72 bytes is accepted; one more two-byte letter (38 characters) is not.
        assertThat(PasswordPolicy.violation("A1" + "é".repeat(35), EMAIL)).isEmpty();
        assertThat(PasswordPolicy.violation("A1" + "é".repeat(36), EMAIL)).contains(TOO_LONG);
    }

    @ParameterizedTest
    @ValueSource(strings = {"jsmith-Rocks-2024", "My-JSMITH-pass-1", "xxJsMiThxx!1"})
    void mustNotContainTheEmailNameInAnyCase(String password) {
        assertThat(PasswordPolicy.violation(password, EMAIL)).contains(EMAIL_NAME);
    }

    @Test
    void emailNamesShorterThanThreeCharactersAreNotChecked() {
        assertThat(PasswordPolicy.violation("Always-Al-2024", "al@example.com")).isEmpty();
        assertThat(PasswordPolicy.violation("Banner-2024-xyz", "ann@example.com")).contains(EMAIL_NAME);
    }

    @Test
    void anAddressWithoutAtSignIsComparedWhole() {
        assertThat(PasswordPolicy.violation("Big-Robert-2024", "robert")).contains(EMAIL_NAME);
        // An address starting with @ has an empty name, which is too short to check.
        assertThat(PasswordPolicy.violation("Pass-@abc-1234", "@abc")).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"abcdefghijk1", "abcdefghijk!", "ABCDEFGHIJK1", "ABCDEFGHIJK!", "12345678901!",
            "abcdefABCDEF", "密密密密密密密密密密a1"})
    void twoKindsOfCharacterAreNotEnough(String password) {
        assertThat(PasswordPolicy.violation(password, EMAIL)).contains(KINDS);
    }

    @ParameterizedTest
    @ValueSource(strings = {"abcdefABCDE1", "abcdefABCDE!", "abcdefghij1!", "ABCDEFGHIJ1!", "abcDEF123!@#",
            "abc def GHI1"})
    void anyThreeKindsOfCharacterAreEnough(String password) {
        assertThat(PasswordPolicy.violation(password, EMAIL)).isEmpty();
    }

    @Test
    void rulesAreReportedInOrder() {
        assertThat(PasswordPolicy.violation("jsmith", EMAIL)).contains(TOO_SHORT);
        assertThat(PasswordPolicy.violation("jsmithjsmith", EMAIL)).contains(EMAIL_NAME);
    }

    @Test
    void requireRaisesAFieldError() {
        assertThatThrownBy(() -> PasswordPolicy.require("short", EMAIL, "newPassword"))
                .isInstanceOfSatisfying(ApiException.class, ex -> {
                    assertThat(ex.code()).isEqualTo(ErrorCode.VALIDATION_FAILED);
                    assertThat(ex.details()).isEqualTo(Map.of("errors", Map.of("newPassword", TOO_SHORT)));
                });
        PasswordPolicy.require("Abcdefgh-123", EMAIL, "newPassword");
    }
}
