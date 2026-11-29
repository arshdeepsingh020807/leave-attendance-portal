package com.leavedesk.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Duration;

import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.InternalAuthenticationServiceException;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;

import com.leavedesk.audit.AuditService;
import com.leavedesk.common.security.ClientIp;
import com.leavedesk.common.security.LoginRateLimiter;
import com.leavedesk.common.security.SecurityProperties;

class AuthControllerTest {

    private final AuthenticationManager authenticationManager = mock(AuthenticationManager.class);
    private final LoginRateLimiter rateLimiter = mock(LoginRateLimiter.class);
    private final AuditService audit = mock(AuditService.class);
    private final JdbcClient jdbc = mock(JdbcClient.class, RETURNS_DEEP_STUBS);
    private final ClientIp clientIp = new ClientIp(
            new SecurityProperties(false, Duration.ofHours(12), Duration.ofMinutes(30), 5, Duration.ofMinutes(15), null, 4));

    private AuthController controller(String mailHost) {
        return new AuthController(authenticationManager, rateLimiter, clientIp, audit, jdbc, Clock.systemUTC(), null,
                CookieCsrfTokenRepository.withHttpOnlyFalse(), mailHost);
    }

    @Test
    void infrastructureFailuresAreNotCountedAsBadPasswords() {
        when(authenticationManager.authenticate(any()))
                .thenThrow(new InternalAuthenticationServiceException("database unavailable"));
        assertThatThrownBy(() -> controller("").login(new LoginRequest("a@x.com", "secret-password"),
                new MockHttpServletRequest(), new MockHttpServletResponse()))
                .isInstanceOf(InternalAuthenticationServiceException.class);
        verifyNoInteractions(audit);
    }

    @Test
    void configAdvertisesEmailResetOnlyWhenMailIsConfigured() {
        when(jdbc.sql(any()).query(String.class).single()).thenReturn("Acme");
        assertThat(controller("smtp.example.test").config()).containsEntry("passwordResetByEmail", true)
                .containsEntry("organizationName", "Acme");
        assertThat(controller("").config()).containsEntry("passwordResetByEmail", false);
    }
}
