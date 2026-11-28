package com.leavedesk.common.security;

import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import jakarta.servlet.http.HttpServletRequest;

/**
 * Resolves the caller's address. Behind Render's Cloudflare edge the left-most X-Forwarded-For entry is
 * client-controlled, so only a header the edge overwrites (configured in app.security.client-ip-header) is trusted.
 */
@Component
public class ClientIp {

    private final String trustedHeader;

    public ClientIp(SecurityProperties properties) {
        this.trustedHeader = properties.clientIpHeader();
    }

    public String of(HttpServletRequest request) {
        if (StringUtils.hasText(trustedHeader)) {
            String value = request.getHeader(trustedHeader);
            if (StringUtils.hasText(value)) {
                return value.trim();
            }
        }
        return request.getRemoteAddr();
    }
}
