package com.leavedesk.auth;

import java.time.Instant;

/** Sends account emails that carry a single-use password link. */
public interface AccountMailer {

    /** False when no mail server is configured; links are then only handed out by administrators. */
    boolean enabled();

    void sendPasswordReset(String to, String name, String link, Instant expiresAt);

    void sendAccountSetup(String to, String name, String link, Instant expiresAt);
}
