package com.leavedesk.auth;

import java.util.Locale;
import java.util.Map;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.leavedesk.audit.AuditCategory;
import com.leavedesk.audit.AuditService;
import com.leavedesk.common.error.ApiException;
import com.leavedesk.common.error.ErrorCode;
import com.leavedesk.common.security.SecurityProperties;
import com.leavedesk.common.security.SessionRevoker;
import com.leavedesk.user.UserAccount;
import com.leavedesk.user.UserAccountRepository;

/** Password changes by the signed-in user and password resets through single-use links (REQ-AUTH-04, REQ-AUTH-05). */
@Service
class PasswordService {

    static final String NEW_PASSWORD = "newPassword";

    private final UserAccountRepository users;
    private final PasswordEncoder encoder;
    private final ResetTokens tokens;
    private final AccountMailer mailer;
    private final SessionRevoker sessions;
    private final AuditService audit;
    private final JdbcClient jdbc;
    private final SecurityProperties properties;

    PasswordService(UserAccountRepository users, PasswordEncoder encoder, ResetTokens tokens, AccountMailer mailer,
            SessionRevoker sessions, AuditService audit, JdbcClient jdbc, SecurityProperties properties) {
        this.users = users;
        this.encoder = encoder;
        this.tokens = tokens;
        this.mailer = mailer;
        this.sessions = sessions;
        this.audit = audit;
        this.jdbc = jdbc;
        this.properties = properties;
    }

    /** @param keepSessionId the session making the change, which stays signed in; every other session ends */
    @Transactional
    public void change(long userId, String currentPassword, String newPassword, String keepSessionId) {
        UserAccount user = users.findById(userId).orElseThrow(() -> ApiException.notFound("User"));
        if (!encoder.matches(currentPassword, user.getPasswordHash())) {
            throw new ApiException(ErrorCode.WRONG_PASSWORD);
        }
        PasswordPolicy.require(newPassword, user.getEmail(), NEW_PASSWORD);
        if (encoder.matches(newPassword, user.getPasswordHash())) {
            throw new ApiException(ErrorCode.VALIDATION_FAILED, ErrorCode.VALIDATION_FAILED.defaultMessage(),
                    Map.of("errors", Map.of(NEW_PASSWORD, "Choose a password that differs from your current one.")));
        }
        setPassword(user, newPassword);
        audit.record(AuditCategory.AUTH, "PASSWORD_CHANGED", "USER", userId, "Changed their password");
        sessions.revokeAllExcept(userId, keepSessionId);
    }

    /**
     * Emails a reset link when mail is configured and the account is active. Every other case does the same lookup
     * and returns normally, so callers cannot tell whether an account exists.
     */
    @Transactional
    public void requestReset(String email) {
        users.findByEmail(email.trim().toLowerCase(Locale.ROOT))
                .filter(user -> mailer.enabled() && user.isActive())
                .ifPresent(user -> {
                    ResetTokens.Link link = tokens.issue(user.getId(), null, properties.passwordResetValidity());
                    mailer.sendPasswordReset(user.getEmail(), firstName(user.getId()), link.url(), link.expiresAt());
                    audit.recordAnonymous(AuditCategory.AUTH, "PASSWORD_RESET_REQUESTED", user.getEmail(),
                            "Requested a password reset email", Map.of("userId", user.getId()));
                });
    }

    @Transactional
    public void reset(String token, String newPassword) {
        ResetTokens.Claim claim = tokens.claim(token);
        UserAccount user = users.findById(claim.userId()).orElseThrow(() -> new ApiException(ErrorCode.TOKEN_INVALID));
        PasswordPolicy.require(newPassword, user.getEmail(), NEW_PASSWORD);
        setPassword(user, newPassword);
        tokens.markUsed(claim);
        audit.recordAnonymous(AuditCategory.AUTH, "PASSWORD_RESET", user.getEmail(), "Set a new password from a link",
                Map.of("userId", user.getId()));
        sessions.revokeAll(user.getId());
    }

    private void setPassword(UserAccount user, String password) {
        user.setPasswordHash(encoder.encode(password));
        user.setMustChangePassword(false);
    }

    private String firstName(long userId) {
        return jdbc.sql("SELECT first_name FROM employee WHERE user_id = ?").param(userId).query(String.class).single();
    }
}
