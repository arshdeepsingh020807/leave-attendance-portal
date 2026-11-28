package com.leavedesk.common.security;

import java.io.IOException;
import java.time.Clock;
import java.time.Duration;

import org.springframework.web.filter.OncePerRequestFilter;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

/**
 * Spring Session only enforces the idle timeout. This ends any session older than the absolute limit, however
 * active it has been, so a stolen session cookie cannot be kept alive indefinitely.
 */
public final class AbsoluteSessionTimeoutFilter extends OncePerRequestFilter {

    public static final String SIGNED_IN_AT = "leavedesk.signedInAt";
    static final String EXPIRED = AbsoluteSessionTimeoutFilter.class.getName() + ".expired";

    private final Clock clock;
    private final Duration limit;

    AbsoluteSessionTimeoutFilter(Clock clock, Duration limit) {
        this.clock = clock;
        this.limit = limit;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        HttpSession session = request.getSession(false);
        if (session != null && session.getAttribute(SIGNED_IN_AT) instanceof Long signedInAt
                && clock.millis() - signedInAt > limit.toMillis()) {
            session.invalidate();
            request.setAttribute(EXPIRED, Boolean.TRUE);
        }
        chain.doFilter(request, response);
    }
}
