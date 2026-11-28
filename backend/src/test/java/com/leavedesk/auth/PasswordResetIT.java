package com.leavedesk.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.time.Instant;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

import com.leavedesk.common.security.Hashing;
import com.leavedesk.support.TestData;
import com.leavedesk.support.TestData.Person;

import jakarta.servlet.http.Cookie;

@Tag("REQ-AUTH-05")
class PasswordResetIT extends MailingIntegrationTest {

    private static final String NEW_PASSWORD = "Brand-New-Pass-77";

    private Person person;

    @BeforeEach
    void setUp() {
        person = data.employee(data.department("ENG", "Engineering"), null);
        when(mailer.enabled()).thenReturn(true);
    }

    private ResultActions forgot(String email) throws Exception {
        return mvc.perform(post("/api/auth/forgot-password").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"" + email + "\"}"));
    }

    private ResultActions reset(String token, String password) throws Exception {
        return mvc.perform(post("/api/auth/reset-password").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"token\":\"" + token + "\",\"newPassword\":\"" + password + "\"}"));
    }

    /** Requests a reset email and returns the token from the link that was mailed. */
    private String emailedToken() throws Exception {
        forgot(person.email()).andExpect(status().isAccepted());
        ArgumentCaptor<String> link = ArgumentCaptor.forClass(String.class);
        verify(mailer, atLeastOnce())
                .sendPasswordReset(eq(person.email()), eq("Person"), link.capture(), any());
        String url = link.getValue();
        assertThat(url).startsWith("http://localhost:5173/reset-password?token=");
        return url.substring(url.indexOf("token=") + "token=".length());
    }

    private int tokenCount() {
        return jdbc.sql("SELECT count(*) FROM password_reset_token").query(Integer.class).single();
    }

    @Test
    void anEmailedLinkSetsANewPasswordAndEndsEverySession() throws Exception {
        Cookie session = Sessions.signIn(mvc, person.email(), TestData.PASSWORD);
        String token = emailedToken();
        assertThat(token).hasSize(43).matches("[A-Za-z0-9_-]+");

        reset(token, NEW_PASSWORD).andExpect(status().isNoContent());

        assertThat(Sessions.meStatus(mvc, session)).isEqualTo(401);
        assertThat(Sessions.canSignIn(mvc, person.email(), TestData.PASSWORD)).isFalse();
        assertThat(Sessions.canSignIn(mvc, person.email(), NEW_PASSWORD)).isTrue();
    }

    @Test
    void onlyTheHashOfTheTokenIsStored() throws Exception {
        String token = emailedToken();
        String stored = jdbc.sql("SELECT token_hash FROM password_reset_token").query(String.class).single();
        assertThat(stored).isEqualTo(Hashing.sha256Hex(token)).doesNotContain(token);
        assertThat(jdbc.sql("SELECT issued_by IS NULL FROM password_reset_token").query(Boolean.class).single())
                .isTrue();
    }

    @Test
    void aLinkWorksOnlyOnce() throws Exception {
        String token = emailedToken();
        reset(token, NEW_PASSWORD).andExpect(status().isNoContent());
        reset(token, "Another-Pass-88").andExpect(status().isGone())
                .andExpect(jsonPath("$.code").value("TOKEN_INVALID"))
                .andExpect(jsonPath("$.detail").value("This link is invalid or has expired."));
        assertThat(Sessions.canSignIn(mvc, person.email(), NEW_PASSWORD)).isTrue();
    }

    @Test
    void aLinkExpiresAfterThirtyMinutes() throws Exception {
        clock.set(Instant.parse("2026-05-04T08:00:00Z"));
        String token = emailedToken();
        clock.advance(Duration.ofMinutes(30));
        reset(token, NEW_PASSWORD).andExpect(status().isGone());

        clock.set(Instant.parse("2026-05-04T09:00:00Z"));
        String fresh = emailedToken();
        clock.advance(Duration.ofMinutes(29));
        reset(fresh, NEW_PASSWORD).andExpect(status().isNoContent());
    }

    @Test
    void aNewerLinkReplacesTheOlderOne() throws Exception {
        String first = emailedToken();
        String second = emailedToken();
        assertThat(second).isNotEqualTo(first);
        reset(first, NEW_PASSWORD).andExpect(status().isGone());
        reset(second, NEW_PASSWORD).andExpect(status().isNoContent());
    }

    @Test
    void anUnknownTokenIsGone() throws Exception {
        reset("not-a-real-token", NEW_PASSWORD).andExpect(status().isGone());
    }

    @Test
    void aWeakPasswordIsRejectedWithoutUsingUpTheLink() throws Exception {
        String token = emailedToken();
        reset(token, "weak").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.newPassword").value("Use at least 12 characters."));
        reset(token, NEW_PASSWORD).andExpect(status().isNoContent());
    }

    @Test
    @Tag("REQ-AUTH-10")
    void aDeactivatedAccountCannotUseAnOutstandingLink() throws Exception {
        String token = emailedToken();
        data.deactivate(person);
        reset(token, NEW_PASSWORD).andExpect(status().isGone());
    }

    @Test
    void unknownInactiveAndKnownEmailsGetTheSameAnswer() throws Exception {
        Person inactive = data.employee(person.employee().getDepartment(), null);
        data.deactivate(inactive);

        String known = forgot(person.email()).andExpect(status().isAccepted()).andReturn().getResponse()
                .getContentAsString();
        String unknown = forgot("nobody@example.com").andExpect(status().isAccepted()).andReturn().getResponse()
                .getContentAsString();
        String disabled = forgot(inactive.email()).andExpect(status().isAccepted()).andReturn().getResponse()
                .getContentAsString();

        assertThat(unknown).isEqualTo(known).isEqualTo(disabled);
        assertThat(tokenCount()).isEqualTo(1);
        verify(mailer, never()).sendPasswordReset(eq("nobody@example.com"), anyString(), anyString(), any());
        verify(mailer, never()).sendPasswordReset(eq(inactive.email()), anyString(), anyString(), any());
    }

    @Test
    void withoutMailNoLinkIsCreatedButTheAnswerIsTheSame() throws Exception {
        when(mailer.enabled()).thenReturn(false);
        forgot(person.email()).andExpect(status().isAccepted());
        assertThat(tokenCount()).isZero();
        verify(mailer, never()).sendPasswordReset(anyString(), anyString(), anyString(), any());
    }

    @Test
    void emailMatchingIgnoresCase() throws Exception {
        forgot(person.email().toUpperCase()).andExpect(status().isAccepted());
        assertThat(tokenCount()).isEqualTo(1);
    }

    @Test
    @Tag("REQ-AUD-01")
    void resetsAreAuditedWithoutTheTokenOrPassword() throws Exception {
        String token = emailedToken();
        reset(token, NEW_PASSWORD).andExpect(status().isNoContent());
        String audit = jdbc.sql("""
                        SELECT string_agg(action || ' ' || actor_label || ' ' || coalesce(after_data::text, ''),
                                          ' | ' ORDER BY id)
                        FROM audit_log WHERE category = 'AUTH'""")
                .query(String.class).single();
        assertThat(audit).contains("PASSWORD_RESET_REQUESTED", "PASSWORD_RESET " + person.email())
                .doesNotContain(token).doesNotContain(Hashing.sha256Hex(token)).doesNotContain(NEW_PASSWORD);
    }

    @Test
    void invalidRequestsAreRejectedPerField() throws Exception {
        forgot("not-an-email").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.email").value("Enter a valid email."));
        reset("", "").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.token").value("The reset link is incomplete."))
                .andExpect(jsonPath("$.errors.newPassword").value("Enter a new password."));
    }

    @Test
    void theEndpointsNeedNoSignInButDoNeedCsrf() throws Exception {
        mvc.perform(post("/api/auth/forgot-password").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + person.email() + "\"}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("CSRF_REJECTED"));
    }
}
