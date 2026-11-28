package com.leavedesk.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.leavedesk.support.IntegrationTest;
import com.leavedesk.support.TestData;
import com.leavedesk.support.TestData.Person;

import jakarta.servlet.http.Cookie;

@Tag("REQ-AUTH-04")
class ChangePasswordIT extends IntegrationTest {

    private static final String NEW_PASSWORD = "Fresh-Start-2026";

    private Person person;

    @BeforeEach
    void setUp() {
        person = data.employee(data.department("ENG", "Engineering"), null);
    }

    private static MockHttpServletRequestBuilder change(String current, String next) {
        return post("/api/auth/change-password").contentType(MediaType.APPLICATION_JSON)
                .content("{\"currentPassword\":\"" + current + "\",\"newPassword\":\"" + next + "\"}");
    }

    @Test
    void changingThePasswordKeepsThisSessionAndEndsEveryOther() throws Exception {
        Cookie current = Sessions.signIn(mvc, person.email(), TestData.PASSWORD);
        Cookie other = Sessions.signIn(mvc, person.email(), TestData.PASSWORD);
        jdbc.sql("UPDATE app_user SET must_change_password = TRUE WHERE id = ?").param(person.userId()).update();

        mvc.perform(change(TestData.PASSWORD, NEW_PASSWORD).cookie(current).with(csrf()))
                .andExpect(status().isNoContent());

        assertThat(Sessions.meStatus(mvc, current)).isEqualTo(200);
        assertThat(Sessions.meStatus(mvc, other)).isEqualTo(401);
        assertThat(Sessions.canSignIn(mvc, person.email(), TestData.PASSWORD)).isFalse();
        assertThat(Sessions.canSignIn(mvc, person.email(), NEW_PASSWORD)).isTrue();
        assertThat(jdbc.sql("SELECT must_change_password FROM app_user WHERE id = ?").param(person.userId())
                .query(Boolean.class).single()).isFalse();
    }

    @Test
    @Tag("REQ-AUD-01")
    void theChangeIsAuditedWithoutEitherPassword() throws Exception {
        mvc.perform(change(TestData.PASSWORD, NEW_PASSWORD).with(as(person)).with(csrf()))
                .andExpect(status().isNoContent());

        String audit = jdbc.sql("""
                        SELECT actor_id || ' ' || entity_id || ' ' || summary || ' '
                               || coalesce(before_data::text, '') || coalesce(after_data::text, '')
                        FROM audit_log WHERE action = 'PASSWORD_CHANGED'""")
                .query(String.class).single();
        assertThat(audit).startsWith(person.userId() + " " + person.userId())
                .doesNotContain(TestData.PASSWORD).doesNotContain(NEW_PASSWORD);
    }

    @Test
    void aWrongCurrentPasswordIsRejectedAndNothingChanges() throws Exception {
        mvc.perform(change("Not-The-Password-1", NEW_PASSWORD).with(as(person)).with(csrf()))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("WRONG_PASSWORD"))
                .andExpect(jsonPath("$.detail").value("The current password is incorrect."));
        assertThat(Sessions.canSignIn(mvc, person.email(), TestData.PASSWORD)).isTrue();
    }

    @Test
    @Tag("REQ-AUTH-02")
    void theNewPasswordMustMeetThePolicy() throws Exception {
        mvc.perform(change(TestData.PASSWORD, "short").with(as(person)).with(csrf()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.errors.newPassword").value("Use at least 12 characters."));
        String withEmailName = "Secret-" + person.email().substring(0, person.email().indexOf('@')) + "-X";
        mvc.perform(change(TestData.PASSWORD, withEmailName).with(as(person)).with(csrf()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.newPassword")
                        .value("Do not include the part of your email address before the @."));
    }

    @Test
    void theNewPasswordMustDifferFromTheCurrentOne() throws Exception {
        mvc.perform(change(TestData.PASSWORD, TestData.PASSWORD).with(as(person)).with(csrf()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.newPassword")
                        .value("Choose a password that differs from your current one."));
    }

    @Test
    void missingFieldsAreReportedPerField() throws Exception {
        mvc.perform(change("", "").with(as(person)).with(csrf()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.currentPassword").value("Enter your current password."))
                .andExpect(jsonPath("$.errors.newPassword").value("Enter a new password."));
    }

    @Test
    void signInAndCsrfAreRequired() throws Exception {
        mvc.perform(change(TestData.PASSWORD, NEW_PASSWORD).with(csrf()))
                .andExpect(status().isUnauthorized());
        mvc.perform(change(TestData.PASSWORD, NEW_PASSWORD).with(as(person)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("CSRF_REJECTED"));
    }
}
