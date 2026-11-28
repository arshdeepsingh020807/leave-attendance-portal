package com.leavedesk.common.security;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("app.security")
public record SecurityProperties(boolean secureCookie, Duration absoluteSessionTimeout, Duration passwordResetValidity, int loginAttempts,
        Duration loginWindow, String clientIpHeader, Integer bcryptStrength) {

    public int bcryptStrengthOrDefault() {
        return bcryptStrength == null ? 12 : bcryptStrength;
    }
}
