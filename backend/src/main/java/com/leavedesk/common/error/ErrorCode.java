package com.leavedesk.common.error;

import org.springframework.http.HttpStatus;

/** Stable machine-readable error codes returned in every error response as {@code code}. */
public enum ErrorCode {
    VALIDATION_FAILED(HttpStatus.BAD_REQUEST, "The request contains invalid fields."),
    MALFORMED_REQUEST(HttpStatus.BAD_REQUEST, "The request could not be read."),
    UNAUTHENTICATED(HttpStatus.UNAUTHORIZED, "Sign in to continue."),
    INVALID_CREDENTIALS(HttpStatus.UNAUTHORIZED, "The email or password is incorrect."),
    SESSION_EXPIRED(HttpStatus.UNAUTHORIZED, "Your session has expired. Sign in again."),
    FORBIDDEN(HttpStatus.FORBIDDEN, "You do not have permission to perform this action."),
    CSRF_REJECTED(HttpStatus.FORBIDDEN, "The security token is missing or invalid. Reload the page and try again."),
    SELF_APPROVAL(HttpStatus.FORBIDDEN, "You cannot review your own request."),
    NOT_FOUND(HttpStatus.NOT_FOUND, "The requested resource was not found."),
    DUPLICATE(HttpStatus.CONFLICT, "A record with the same unique value already exists."),
    STALE_VERSION(HttpStatus.CONFLICT, "This record was changed by someone else. Reload and try again."),
    INVALID_TRANSITION(HttpStatus.CONFLICT, "This action is not allowed in the request's current state."),
    LEAVE_OVERLAP(HttpStatus.CONFLICT, "The dates overlap an existing leave request."),
    ALREADY_CHECKED_IN(HttpStatus.CONFLICT, "You have already checked in today."),
    NOT_CHECKED_IN(HttpStatus.CONFLICT, "You have not checked in today."),
    ALREADY_CHECKED_OUT(HttpStatus.CONFLICT, "You have already checked out today."),
    HAS_DIRECT_REPORTS(HttpStatus.CONFLICT, "Reassign this employee's direct reports first."),
    LAST_ADMIN(HttpStatus.CONFLICT, "At least one active administrator must remain."),
    DEPARTMENT_IN_USE(HttpStatus.CONFLICT, "Move this department's active employees to another department first."),
    TOKEN_INVALID(HttpStatus.GONE, "This link is invalid or has expired."),
    BUSINESS_RULE(HttpStatus.UNPROCESSABLE_CONTENT, "The request breaks a business rule."),
    INSUFFICIENT_BALANCE(HttpStatus.UNPROCESSABLE_CONTENT, "The leave balance is not sufficient."),
    NO_MANAGER(HttpStatus.UNPROCESSABLE_CONTENT, "You have no reporting manager. Ask HR to assign one."),
    WRONG_PASSWORD(HttpStatus.UNPROCESSABLE_CONTENT, "The current password is incorrect."),
    RATE_LIMITED(HttpStatus.TOO_MANY_REQUESTS, "Too many attempts. Try again later."),
    INTERNAL(HttpStatus.INTERNAL_SERVER_ERROR, "Something went wrong on our side."),
    INVALID_DATE_RANGE(HttpStatus.UNPROCESSABLE_CONTENT,
            "Choose a start date on or before the end date, at most 366 days apart."),
    REPORT_TOO_LARGE(HttpStatus.UNPROCESSABLE_CONTENT, "This report is too large. Narrow the dates or filters.");

    private final HttpStatus status;
    private final String defaultMessage;

    ErrorCode(HttpStatus status, String defaultMessage) {
        this.status = status;
        this.defaultMessage = defaultMessage;
    }

    public HttpStatus status() {
        return status;
    }

    public String defaultMessage() {
        return defaultMessage;
    }
}
