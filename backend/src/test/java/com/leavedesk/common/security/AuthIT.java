package com.leavedesk.common.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.cookie;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;

import com.leavedesk.support.IntegrationTest;
import com.leavedesk.support.TestData;
import com.leavedesk.support.TestData.Person;
import com.leavedesk.user.Role;

import jakarta.servlet.http.Cookie;

class AuthIT extends IntegrationTest {

    @Autowired
    private SessionRevoker revoker;

    private Person manager;

    @BeforeEach
    void setUp() {
        manager = data.employee(data.department("ENG", "Engineering"), null, Role.MANAGER);
    }

    private static String credentials(String email, String password) {
        return "{\"email\":\"" + email + "\",\"password\":\"" + password + "\"}";
    }

    private Cookie signIn(Person person) throws Exception {
        MvcResult result = mvc.perform(post("/api/auth/login").with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content(credentials(person.email(), TestData.PASSWORD)))
                .andExpect(status().isOk())
                .andReturn();
        return result.getResponse().getCookie("LDSESSION");
    }

    @Test
    @Tag("REQ-AUTH-01")
    @Tag("REQ-AUTH-07")
    void signInReturnsProfileAndAnHttpOnlyLaxSessionCookie() throws Exception {
        MvcResult result = mvc.perform(post("/api/auth/login").with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(credentials(manager.email().toUpperCase(), TestData.PASSWORD)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value(manager.email()))
                .andExpect(jsonPath("$.department").value("Engineering"))
                .andExpect(jsonPath("$.roles").isArray())
                .andExpect(jsonPath("$.permissions").value(org.hamcrest.Matchers.hasItem("LEAVE_APPROVE_MANAGER")))
                .andExpect(cookie().httpOnly("LDSESSION", true))
                .andReturn();
        assertThat(result.getResponse().getHeaders("Set-Cookie"))
                .anySatisfy(header -> assertThat(header).startsWith("LDSESSION=").contains("SameSite=Lax"))
                // The CSRF token is rotated at sign-in; the app fetches a fresh one afterwards.
                .anySatisfy(header -> assertThat(header).startsWith("XSRF-TOKEN=;").contains("Max-Age=0"));
        assertThat(jdbc.sql("SELECT count(*) FROM spring_session WHERE principal_name = ?")
                .param(String.valueOf(manager.userId())).query(Integer.class).single()).isEqualTo(1);

        mvc.perform(get("/api/auth/me").cookie(result.getResponse().getCookie("LDSESSION")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.employeeId").value(manager.employeeId()))
                .andExpect(jsonPath("$.timezone").value("Asia/Kolkata"))
                .andExpect(jsonPath("$.serverTime").value(org.hamcrest.Matchers.endsWith("+05:30")));
        assertThat(jdbc.sql("SELECT last_login_at IS NOT NULL FROM app_user WHERE id = ?").param(manager.userId())
                .query(Boolean.class).single()).isTrue();
    }

    @Test
    @Tag("REQ-AUTH-02")
    void sessionDoesNotStoreThePasswordHash() throws Exception {
        signIn(manager);
        byte[] stored = jdbc.sql("SELECT attribute_bytes FROM spring_session_attributes "
                        + "WHERE attribute_name = 'SPRING_SECURITY_CONTEXT'")
                .query(byte[].class).single();
        assertThat(new String(stored, java.nio.charset.StandardCharsets.ISO_8859_1)).doesNotContain("$2a$");
    }

    @Test
    @Tag("REQ-AUTH-11")
    void wrongPasswordIsRejectedGenericallyAndAuditedWithoutThePassword() throws Exception {
        mvc.perform(post("/api/auth/login").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content(credentials(manager.email(), "wrong-password-123")))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"));
        mvc.perform(post("/api/auth/login").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content(credentials("nobody@example.com", "wrong-password-123")))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"));

        String audit = jdbc.sql("SELECT string_agg(after_data::text, ' ') FROM audit_log WHERE action = 'LOGIN_FAILED'")
                .query(String.class).single();
        assertThat(audit).contains("BAD_CREDENTIALS", Hashing.sha256Hex(manager.email()))
                .doesNotContain("wrong-password-123").doesNotContain(manager.email());
    }

    @Test
    @Tag("REQ-AUTH-10")
    @Tag("REQ-AUTH-11")
    void deactivatedAccountCannotSignIn() throws Exception {
        data.deactivate(manager);
        mvc.perform(post("/api/auth/login").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content(credentials(manager.email(), TestData.PASSWORD)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"));
        assertThat(jdbc.sql("SELECT after_data->>'reason' FROM audit_log WHERE action = 'LOGIN_FAILED'")
                .query(String.class).single()).isEqualTo("ACCOUNT_DISABLED");
    }

    @Test
    @Tag("REQ-AUTH-06")
    void repeatedFailuresAreRateLimitedEvenWithTheRightPassword() throws Exception {
        for (int i = 0; i < 5; i++) {
            mvc.perform(post("/api/auth/login").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                            .content(credentials(manager.email(), "wrong-password-" + i)))
                    .andExpect(status().isUnauthorized());
        }
        mvc.perform(post("/api/auth/login").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content(credentials(manager.email(), TestData.PASSWORD)))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().exists("Retry-After"))
                .andExpect(jsonPath("$.code").value("RATE_LIMITED"));

        clock.advance(Duration.ofMinutes(16));
        signIn(manager);
    }

    @Test
    @Tag("REQ-AUTH-08")
    void signInWithoutCsrfTokenIsRejected() throws Exception {
        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(credentials(manager.email(), TestData.PASSWORD)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("CSRF_REJECTED"));
    }

    @Test
    void invalidPayloadReturnsFieldErrors() throws Exception {
        mvc.perform(post("/api/auth/login").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"not-an-email\",\"password\":\"\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.errors.email").value("Enter a valid email."))
                .andExpect(jsonPath("$.errors.password").value("Enter your password."));
    }

    @Test
    @Tag("REQ-AUTH-08")
    void csrfEndpointIssuesAReadableTokenCookie() throws Exception {
        mvc.perform(get("/api/auth/csrf"))
                .andExpect(status().isNoContent())
                .andExpect(cookie().exists("XSRF-TOKEN"))
                .andExpect(cookie().httpOnly("XSRF-TOKEN", false));
    }

    @Test
    @Tag("REQ-RBAC-05")
    void apiRequiresAuthentication() throws Exception {
        mvc.perform(get("/api/auth/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
    }

    @Test
    @Tag("REQ-AUTH-01")
    void logoutEndsTheSessionAndTheOldCookieStopsWorking() throws Exception {
        Cookie session = signIn(manager);
        mvc.perform(post("/api/auth/logout").with(csrf()).cookie(session)).andExpect(status().isNoContent());
        assertThat(jdbc.sql("SELECT count(*) FROM spring_session").query(Integer.class).single()).isZero();
        mvc.perform(get("/api/auth/me").cookie(session))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("SESSION_EXPIRED"));
    }

    @Test
    @Tag("REQ-AUTH-03")
    void sessionEndsAfterTheAbsoluteLimitEvenWhenActive() throws Exception {
        Cookie session = signIn(manager);
        clock.advance(Duration.ofHours(11));
        mvc.perform(get("/api/auth/me").cookie(session)).andExpect(status().isOk());
        clock.advance(Duration.ofHours(1).plusMinutes(1));
        mvc.perform(get("/api/auth/me").cookie(session))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("SESSION_EXPIRED"));
    }

    @Test
    @Tag("REQ-AUTH-03")
    void sessionEndsAfterThirtyMinutesIdle() throws Exception {
        Cookie session = signIn(manager);
        assertThat(jdbc.sql("SELECT max_inactive_interval FROM spring_session").query(Integer.class).single())
                .isEqualTo(1800);
        jdbc.sql("UPDATE spring_session SET last_access_time = last_access_time - 1801000, "
                + "expiry_time = expiry_time - 1801000").update();
        mvc.perform(get("/api/auth/me").cookie(session))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("SESSION_EXPIRED"));
    }

    @Test
    @Tag("REQ-AUTH-10")
    void revokingSessionsSignsTheUserOutEverywhere() throws Exception {
        Cookie first = signIn(manager);
        Cookie second = signIn(manager);
        Person other = data.employee(manager.employee().getDepartment(), null);
        Cookie unrelated = signIn(other);

        revoker.revokeAll(manager.userId());

        mvc.perform(get("/api/auth/me").cookie(first)).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/auth/me").cookie(second)).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/auth/me").cookie(unrelated)).andExpect(status().isOk());
    }

    @Test
    @Tag("REQ-AUTH-12")
    void responsesCarrySecurityHeaders() throws Exception {
        mvc.perform(get("/api/auth/config"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.organizationName").value("LeaveDesk"))
                .andExpect(jsonPath("$.passwordResetByEmail").value(false))
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andExpect(header().string("X-Frame-Options", "DENY"))
                .andExpect(header().string("Content-Security-Policy",
                        org.hamcrest.Matchers.containsString("frame-ancestors 'none'")))
                .andExpect(header().string("Referrer-Policy", "strict-origin-when-cross-origin"));
    }

    @Test
    @Tag("REQ-AUTH-09")
    void crossOriginPreflightIsNotAllowed() throws Exception {
        MvcResult result = mvc.perform(options("/api/auth/login")
                        .header("Origin", "https://evil.example")
                        .header("Access-Control-Request-Method", "POST"))
                .andReturn();
        assertThat(result.getResponse().getHeader("Access-Control-Allow-Origin")).isNull();
    }
}
