package com.leavedesk.support;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;

import java.util.Arrays;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import com.leavedesk.common.security.AuthenticatedUser;
import com.leavedesk.common.testsupport.DatabaseResetter;
import com.leavedesk.common.time.SettableClock;

import jakarta.servlet.http.Cookie;

/**
 * Base class for tests that run the full application against a real PostgreSQL container. Every test starts from
 * a freshly migrated database and real time.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import({TestcontainersConfig.class, TestData.class})
public abstract class IntegrationTest {

    @Autowired
    protected MockMvc mvc;

    @Autowired
    protected TestData data;

    @Autowired
    protected JdbcClient jdbc;

    @Autowired
    protected SettableClock clock;

    @Autowired
    private DatabaseResetter resetter;

    @BeforeEach
    void resetState() {
        resetter.reset();
        clock.reset();
    }

    /** Authenticates a MockMvc request as the given principal, bypassing the sign-in endpoint. */
    protected static RequestPostProcessor as(AuthenticatedUser user) {
        return authentication(UsernamePasswordAuthenticationToken.authenticated(user, null, user.getAuthorities()));
    }

    /**
     * Sends a matching XSRF-TOKEN cookie and X-XSRF-TOKEN header, exactly as the browser app does, so requests go
     * through the real cookie token repository. Spring Security's csrf() test helper is avoided because it swaps the
     * repository on the shared filter and leaks into later tests.
     */
    protected static RequestPostProcessor csrf() {
        return request -> {
            String token = UUID.randomUUID().toString();
            Cookie[] existing = request.getCookies() == null ? new Cookie[0] : request.getCookies();
            Cookie[] cookies = Arrays.copyOf(existing, existing.length + 1);
            cookies[existing.length] = new Cookie("XSRF-TOKEN", token);
            request.setCookies(cookies);
            request.addHeader("X-XSRF-TOKEN", token);
            return request;
        };
    }

    protected static RequestPostProcessor as(TestData.Person person) {
        return as(person.principal());
    }
}
