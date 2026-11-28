package com.leavedesk.auth;

import java.security.SecureRandom;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.leavedesk.common.error.ApiException;
import com.leavedesk.common.error.ErrorCode;
import com.leavedesk.common.security.Hashing;
import com.leavedesk.common.time.OrgTime;

/**
 * Single-use links for resetting or first setting a password. Only the SHA-256 hash of a token is stored, so a
 * database leak does not reveal usable links. Issuing a link invalidates every earlier unused link for that user.
 */
@Service
public class ResetTokens {

    private static final SecureRandom RANDOM = new SecureRandom();
    private static final int TOKEN_BYTES = 32;

    private final JdbcClient jdbc;
    private final OrgTime time;
    private final String baseUrl;

    public ResetTokens(JdbcClient jdbc, OrgTime time, @Value("${app.base-url}") String baseUrl) {
        this.jdbc = jdbc;
        this.time = time;
        this.baseUrl = baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl;
    }

    /** A freshly issued link. The token appears only here and in the link sent to its owner. */
    public record Link(String url, Instant expiresAt) {
    }

    /** A valid, row-locked token waiting to be marked as used. */
    record Claim(long tokenId, long userId) {
    }

    /** @param issuedBy the administrator who asked for the link, or null when the user asked for it */
    @Transactional
    public Link issue(long userId, Long issuedBy, Duration validity) {
        byte[] bytes = new byte[TOKEN_BYTES];
        RANDOM.nextBytes(bytes);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        Instant now = time.now();
        Instant expiresAt = now.plus(validity);
        jdbc.sql("UPDATE password_reset_token SET used_at = ? WHERE user_id = ? AND used_at IS NULL")
                .params(Timestamp.from(now), userId).update();
        jdbc.sql("""
                        INSERT INTO password_reset_token (user_id, token_hash, issued_by, expires_at, created_at)
                        VALUES (?, ?, ?, ?, ?)""")
                .params(userId, Hashing.sha256Hex(token), issuedBy, Timestamp.from(expiresAt), Timestamp.from(now))
                .update();
        return new Link(baseUrl + "/reset-password?token=" + token, expiresAt);
    }

    /** Locks the token's row so two concurrent uses cannot both succeed. Callers must be transactional. */
    Claim claim(String token) {
        return jdbc.sql("""
                        SELECT t.id, t.user_id FROM password_reset_token t JOIN app_user u ON u.id = t.user_id
                        WHERE t.token_hash = ? AND t.used_at IS NULL AND t.expires_at > ? AND u.active
                        FOR UPDATE OF t""")
                .params(Hashing.sha256Hex(token), Timestamp.from(time.now()))
                .query((rs, n) -> new Claim(rs.getLong("id"), rs.getLong("user_id")))
                .optional()
                .orElseThrow(() -> new ApiException(ErrorCode.TOKEN_INVALID));
    }

    void markUsed(Claim claim) {
        jdbc.sql("UPDATE password_reset_token SET used_at = ? WHERE id = ?")
                .params(Timestamp.from(time.now()), claim.tokenId()).update();
    }
}
