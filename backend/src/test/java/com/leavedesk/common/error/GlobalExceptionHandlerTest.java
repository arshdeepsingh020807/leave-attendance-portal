package com.leavedesk.common.error;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.SQLException;

import org.hibernate.exception.ConstraintViolationException;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

/** The fallback mappings that integration tests rarely reach: every failure still gets a stable code. */
class GlobalExceptionHandlerTest {

    private final GlobalExceptionHandler handler = new GlobalExceptionHandler();

    private static DataIntegrityViolationException violation(String constraint, String sqlState) {
        SQLException sql = new SQLException("violation", sqlState);
        return new DataIntegrityViolationException("could not execute statement",
                new ConstraintViolationException("constraint", sql, constraint));
    }

    private static String code(ResponseEntity<ProblemDetail> response) {
        return String.valueOf(response.getBody().getProperties().get("code"));
    }

    @Test
    @Tag("REQ-EMP-01")
    void knownConstraintsGetTheirOwnMessages() {
        ResponseEntity<ProblemDetail> response = handler.handleIntegrity(violation("app_user_email_key", "23505"));
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(response.getBody().getDetail()).isEqualTo("An account with this email already exists.");
        assertThat(code(handler.handleIntegrity(violation("ck_leave_balance_available", "23514"))))
                .isEqualTo("INSUFFICIENT_BALANCE");
    }

    @Test
    @Tag("REQ-LV-05")
    void unmappedConstraintsFallBackBySqlState() {
        assertThat(code(handler.handleIntegrity(violation("some_new_key", "23505")))).isEqualTo("DUPLICATE");
        assertThat(code(handler.handleIntegrity(violation("some_new_exclusion", "23P01")))).isEqualTo("LEAVE_OVERLAP");
        ResponseEntity<ProblemDetail> other = handler.handleIntegrity(violation("some_fk", "23503"));
        assertThat(code(other)).isEqualTo("BUSINESS_RULE");
        assertThat(other.getStatusCode()).isEqualTo(HttpStatus.UNPROCESSABLE_CONTENT);
        assertThat(code(handler.handleIntegrity(new DataIntegrityViolationException("no cause"))))
                .isEqualTo("BUSINESS_RULE");
    }

    @Test
    @Tag("REQ-WF-06")
    void lockFailuresAskTheClientToReload() {
        ResponseEntity<ProblemDetail> response = handler.handleLock(new PessimisticLockingFailureException("timeout"));
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(code(response)).isEqualTo("STALE_VERSION");
    }

    @Test
    @Tag("REQ-RBAC-05")
    void securityFailuresMapToForbiddenAndUnauthenticated() {
        assertThat(handler.handleDenied(new AccessDeniedException("no")).getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(code(handler.handleAuthentication(new BadCredentialsException("no")))).isEqualTo("UNAUTHENTICATED");
    }

    @Test
    void badParametersAreValidationFailures() {
        MethodArgumentTypeMismatchException mismatch =
                new MethodArgumentTypeMismatchException("abc", Long.class, "id", null, new NumberFormatException());
        ResponseEntity<ProblemDetail> response = handler.handleBadParameter(mismatch);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(code(response)).isEqualTo("VALIDATION_FAILED");
    }

    @Test
    void unexpectedErrorsRevealNothingInternal() {
        ResponseEntity<ProblemDetail> response =
                handler.handleUnexpected(new IllegalStateException("password=secret at db-host:5432"));
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.INTERNAL_SERVER_ERROR);
        assertThat(code(response)).isEqualTo("INTERNAL");
        assertThat(response.getBody().getDetail()).doesNotContain("secret").doesNotContain("db-host");
    }
}
