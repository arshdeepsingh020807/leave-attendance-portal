package com.leavedesk.auth;

import java.time.Clock;
import java.time.Duration;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.DisabledException;
import org.springframework.security.authentication.InternalAuthenticationServiceException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.security.web.csrf.CsrfAuthenticationStrategy;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.leavedesk.audit.AuditCategory;
import com.leavedesk.audit.AuditService;
import com.leavedesk.common.error.ApiException;
import com.leavedesk.common.error.ErrorCode;
import com.leavedesk.common.security.AbsoluteSessionTimeoutFilter;
import com.leavedesk.common.security.AuthenticatedUser;
import com.leavedesk.common.security.ClientIp;
import com.leavedesk.common.security.Hashing;
import com.leavedesk.common.security.LoginRateLimiter;
import com.leavedesk.common.time.OrgTime;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/auth")
class AuthController {

    private final AuthenticationManager authenticationManager;
    private final LoginRateLimiter rateLimiter;
    private final ClientIp clientIp;
    private final AuditService audit;
    private final JdbcClient jdbc;
    private final Clock clock;
    private final OrgTime time;
    private final CsrfAuthenticationStrategy csrfRotation;
    private final SecurityContextRepository contextRepository = new HttpSessionSecurityContextRepository();
    private final boolean mailEnabled;

    AuthController(AuthenticationManager authenticationManager, LoginRateLimiter rateLimiter, ClientIp clientIp,
            AuditService audit, JdbcClient jdbc, Clock clock, OrgTime time, CookieCsrfTokenRepository csrfTokens,
            @Value("${spring.mail.host:}") String mailHost) {
        this.authenticationManager = authenticationManager;
        this.rateLimiter = rateLimiter;
        this.clientIp = clientIp;
        this.audit = audit;
        this.jdbc = jdbc;
        this.clock = clock;
        this.time = time;
        this.csrfRotation = new CsrfAuthenticationStrategy(csrfTokens);
        this.mailEnabled = !mailHost.isBlank();
    }

    /** Issues the CSRF cookie the single-page app echoes back in the X-XSRF-TOKEN header. */
    @GetMapping("/csrf")
    ResponseEntity<Void> csrf(CsrfToken token) {
        token.getToken();
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/config")
    Map<String, Object> config() {
        String organization = jdbc.sql("SELECT name FROM org_setting WHERE id = 1").query(String.class).single();
        return Map.of("organizationName", organization, "passwordResetByEmail", mailEnabled);
    }

    @PostMapping("/login")
    MeResponse login(@Valid @RequestBody LoginRequest body, HttpServletRequest request,
            HttpServletResponse response) {
        String email = body.email().trim().toLowerCase(Locale.ROOT);
        String address = clientIp.of(request);
        Optional<Duration> wait = rateLimiter.retryAfter(email, address);
        if (wait.isPresent()) {
            long seconds = Math.max(1, wait.get().toSeconds());
            response.setHeader(HttpHeaders.RETRY_AFTER, Long.toString(seconds));
            throw new ApiException(ErrorCode.RATE_LIMITED, ErrorCode.RATE_LIMITED.defaultMessage(),
                    Map.of("retryAfterSeconds", seconds));
        }

        Authentication authentication;
        try {
            authentication = authenticationManager.authenticate(
                    UsernamePasswordAuthenticationToken.unauthenticated(email, body.password()));
        } catch (InternalAuthenticationServiceException ex) {
            throw ex;
        } catch (AuthenticationException ex) {
            rateLimiter.recordFailure(email, address);
            String reason = ex instanceof DisabledException ? "ACCOUNT_DISABLED" : "BAD_CREDENTIALS";
            audit.recordAnonymous(AuditCategory.AUTH, "LOGIN_FAILED", "anonymous", "Failed sign-in attempt",
                    Map.of("emailHash", Hashing.sha256Hex(email), "reason", reason));
            throw new ApiException(ErrorCode.INVALID_CREDENTIALS);
        }
        rateLimiter.recordSuccess(email);

        // A fresh session id defeats session fixation; the CSRF token is rotated for the same reason.
        if (request.getSession(false) != null) {
            request.changeSessionId();
        }
        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(authentication);
        SecurityContextHolder.setContext(context);
        contextRepository.saveContext(context, request, response);
        request.getSession().setAttribute(AbsoluteSessionTimeoutFilter.SIGNED_IN_AT, clock.millis());
        csrfRotation.onAuthentication(authentication, request, response);

        AuthenticatedUser user = (AuthenticatedUser) authentication.getPrincipal();
        jdbc.sql("UPDATE app_user SET last_login_at = now() WHERE id = ?").param(user.userId()).update();
        audit.record(AuditCategory.AUTH, "LOGIN", "USER", user.userId(), "Signed in");
        return me(user);
    }

    @GetMapping("/me")
    MeResponse me(@AuthenticationPrincipal AuthenticatedUser user) {
        return jdbc.sql("""
                        SELECT e.designation, d.name AS department, u.must_change_password
                        FROM employee e JOIN department d ON d.id = e.department_id JOIN app_user u ON u.id = e.user_id
                        WHERE e.id = ?""")
                .param(user.employeeId())
                .query((rs, n) -> new MeResponse(user.userId(), user.employeeId(), user.email(), user.displayName(),
                        rs.getString("designation"), rs.getString("department"), user.roles(), user.permissions(),
                        rs.getBoolean("must_change_password"), time.zone().getId(),
                        time.zoned(time.now()).toOffsetDateTime()))
                .single();
    }
}
