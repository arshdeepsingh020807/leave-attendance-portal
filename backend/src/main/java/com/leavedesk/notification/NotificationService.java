package com.leavedesk.notification;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

/**
 * Creates in-app notifications. The dedupe key makes every notification idempotent: retries, concurrent requests
 * and repeated scheduled runs never deliver the same notification twice.
 */
@Service
public class NotificationService {

    private final JdbcClient jdbc;

    public NotificationService(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** @return true if a new notification was stored, false if one with the same key already existed */
    public boolean notify(long userId, NotificationType type, String title, String body, String link,
            String dedupeKey) {
        return jdbc.sql("""
                        INSERT INTO notification (user_id, type, title, body, link, dedupe_key)
                        VALUES (?, ?, ?, ?, ?, ?) ON CONFLICT (dedupe_key) DO NOTHING""")
                .params(userId, type.name(), title, body, link, dedupeKey)
                .update() == 1;
    }
}
