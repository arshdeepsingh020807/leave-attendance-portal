package com.leavedesk.common.security;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;

import org.springframework.http.MediaType;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.csrf.CsrfException;
import org.springframework.stereotype.Component;

import com.leavedesk.common.error.ErrorCode;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import tools.jackson.databind.json.JsonMapper;

/** Writes 401 and 403 responses from the security filter chain in the same problem format as controllers. */
@Component
class SecurityProblemWriter {

    private final JsonMapper json;

    SecurityProblemWriter(JsonMapper json) {
        this.json = json;
    }

    void unauthenticated(HttpServletRequest request, HttpServletResponse response, AuthenticationException ex)
            throws IOException {
        boolean expired = request.getAttribute(AbsoluteSessionTimeoutFilter.EXPIRED) != null
                || (request.getRequestedSessionId() != null && !request.isRequestedSessionIdValid());
        ErrorCode code = expired ? ErrorCode.SESSION_EXPIRED : ErrorCode.UNAUTHENTICATED;
        write(response, code);
    }

    void denied(HttpServletRequest request, HttpServletResponse response, AccessDeniedException ex)
            throws IOException {
        ErrorCode code = ex instanceof CsrfException ? ErrorCode.CSRF_REJECTED : ErrorCode.FORBIDDEN;
        write(response, code);
    }

    private void write(HttpServletResponse response, ErrorCode code) throws IOException {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("type", "about:blank");
        body.put("title", code.status().getReasonPhrase());
        body.put("status", code.status().value());
        body.put("detail", code.defaultMessage());
        body.put("code", code.name());
        response.setStatus(code.status().value());
        response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        json.writeValue(response.getOutputStream(), body);
    }
}
