package com.leavedesk.common.error;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.hibernate.exception.ConstraintViolationException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

/** Turns every failure into an RFC 9457 problem response carrying a stable {@code code}. */
@RestControllerAdvice
public class GlobalExceptionHandler extends ResponseEntityExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    /** Database constraints whose violation has a more specific meaning than "duplicate value". */
    private static final Map<String, ApiException> CONSTRAINTS = Map.ofEntries(
            Map.entry("ex_leave_request_overlap", new ApiException(ErrorCode.LEAVE_OVERLAP)),
            Map.entry("ck_leave_balance_available", new ApiException(ErrorCode.INSUFFICIENT_BALANCE)),
            duplicate("app_user_email_key", "An account with this email already exists."),
            duplicate("employee_employee_code_key", "This employee ID is already in use."),
            Map.entry("attendance_record_employee_id_work_date_key", new ApiException(ErrorCode.ALREADY_CHECKED_IN)),
            duplicate("uq_correction_pending", "A correction for this date is already awaiting review."),
            duplicate("uq_comp_off_active", "Comp-off was already requested for this date."),
            duplicate("department_code_key", "This department code is already in use."),
            duplicate("department_name_key", "A department with this name already exists."),
            duplicate("work_schedule_name_key", "A work schedule with this name already exists."));

    private static Map.Entry<String, ApiException> duplicate(String constraint, String message) {
        return Map.entry(constraint, new ApiException(ErrorCode.DUPLICATE, message));
    }

    @ExceptionHandler(ApiException.class)
    ResponseEntity<ProblemDetail> handleApi(ApiException ex) {
        ProblemDetail body = problem(ex.code(), ex.getMessage());
        ex.details().forEach(body::setProperty);
        return ResponseEntity.status(ex.code().status()).body(body);
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    ResponseEntity<ProblemDetail> handleIntegrity(DataIntegrityViolationException ex) {
        ConstraintViolationException cause = findCause(ex, ConstraintViolationException.class);
        String constraint = cause == null || cause.getConstraintName() == null ? "" : cause.getConstraintName();
        ApiException mapped = CONSTRAINTS.get(constraint);
        if (mapped == null) {
            String state = cause == null ? "" : String.valueOf(cause.getSQLState());
            mapped = switch (state) {
                case "23505" -> new ApiException(ErrorCode.DUPLICATE);
                case "23P01" -> new ApiException(ErrorCode.LEAVE_OVERLAP);
                default -> new ApiException(ErrorCode.BUSINESS_RULE, "The change conflicts with existing data.");
            };
            log.warn("Unmapped data integrity violation on constraint '{}' (SQLSTATE {})", constraint, state);
        }
        return handleApi(mapped);
    }

    @ExceptionHandler(ObjectOptimisticLockingFailureException.class)
    ResponseEntity<ProblemDetail> handleStale(ObjectOptimisticLockingFailureException ex) {
        return handleApi(new ApiException(ErrorCode.STALE_VERSION));
    }

    @ExceptionHandler(PessimisticLockingFailureException.class)
    ResponseEntity<ProblemDetail> handleLock(PessimisticLockingFailureException ex) {
        return handleApi(new ApiException(ErrorCode.STALE_VERSION));
    }

    @ExceptionHandler(AccessDeniedException.class)
    ResponseEntity<ProblemDetail> handleDenied(AccessDeniedException ex) {
        return handleApi(ApiException.forbidden());
    }

    @ExceptionHandler(AuthenticationException.class)
    ResponseEntity<ProblemDetail> handleAuthentication(AuthenticationException ex) {
        return handleApi(new ApiException(ErrorCode.UNAUTHENTICATED));
    }

    @ExceptionHandler({MethodArgumentTypeMismatchException.class,
            jakarta.validation.ConstraintViolationException.class})
    ResponseEntity<ProblemDetail> handleBadParameter(Exception ex) {
        return handleApi(new ApiException(ErrorCode.VALIDATION_FAILED, "A request parameter has an invalid value."));
    }

    @ExceptionHandler(Exception.class)
    ResponseEntity<ProblemDetail> handleUnexpected(Exception ex) {
        log.error("Unhandled error", ex);
        return handleApi(new ApiException(ErrorCode.INTERNAL));
    }

    @Override
    protected ResponseEntity<Object> handleMethodArgumentNotValid(MethodArgumentNotValidException ex,
            HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        ProblemDetail body = problem(ErrorCode.VALIDATION_FAILED, ErrorCode.VALIDATION_FAILED.defaultMessage());
        Map<String, String> fields = new LinkedHashMap<>();
        for (FieldError error : ex.getBindingResult().getFieldErrors()) {
            fields.putIfAbsent(error.getField(), error.getDefaultMessage());
        }
        ex.getBindingResult().getGlobalErrors()
                .forEach(error -> fields.putIfAbsent(error.getObjectName(), error.getDefaultMessage()));
        body.setProperty("errors", fields);
        return ResponseEntity.badRequest().body(body);
    }

    @Override
    protected ResponseEntity<Object> handleHandlerMethodValidationException(HandlerMethodValidationException ex,
            HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        List<String> messages = ex.getAllErrors().stream().map(e -> String.valueOf(e.getDefaultMessage())).toList();
        ProblemDetail body = problem(ErrorCode.VALIDATION_FAILED, ErrorCode.VALIDATION_FAILED.defaultMessage());
        body.setProperty("messages", messages);
        return ResponseEntity.badRequest().body(body);
    }

    /** Framework errors (404 for unknown routes, 405, unreadable JSON, ...) keep their status and gain a code. */
    @Override
    protected ResponseEntity<Object> handleExceptionInternal(Exception ex, Object body, HttpHeaders headers,
            HttpStatusCode statusCode, WebRequest request) {
        ErrorCode code = switch (statusCode.value()) {
            case 400 -> ErrorCode.MALFORMED_REQUEST;
            case 404 -> ErrorCode.NOT_FOUND;
            case 401 -> ErrorCode.UNAUTHENTICATED;
            case 403 -> ErrorCode.FORBIDDEN;
            default -> null;
        };
        ProblemDetail problem = body instanceof ProblemDetail detail ? detail : ProblemDetail.forStatus(statusCode);
        if (code != null) {
            problem.setDetail(code.defaultMessage());
            problem.setProperty("code", code.name());
        } else {
            problem.setProperty("code", "HTTP_" + statusCode.value());
        }
        return ResponseEntity.status(statusCode).headers(headers).body(problem);
    }

    public static ProblemDetail problem(ErrorCode code, String message) {
        ProblemDetail body = ProblemDetail.forStatusAndDetail(code.status(), message);
        body.setTitle(code.status().getReasonPhrase());
        body.setProperty("code", code.name());
        return body;
    }

    private static <T extends Throwable> T findCause(Throwable error, Class<T> type) {
        for (Throwable current = error; current != null; current = current.getCause()) {
            if (type.isInstance(current)) {
                return type.cast(current);
            }
        }
        return null;
    }
}
