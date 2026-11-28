package com.leavedesk.audit;

import java.util.Map;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import com.leavedesk.common.security.AuthenticatedUser;
import com.leavedesk.common.security.ClientIp;
import com.leavedesk.common.security.CurrentUser;

import tools.jackson.databind.json.JsonMapper;

/**
 * Appends to the audit trail. Entries are written in the caller's transaction, so a rolled-back change leaves no
 * audit entry behind. Never pass passwords, tokens or other secrets in {@code before}/{@code after}.
 */
@Service
public class AuditService {

    private static final String SYSTEM = "system";

    private final JdbcClient jdbc;
    private final JsonMapper json;
    private final ClientIp clientIp;

    public AuditService(JdbcClient jdbc, JsonMapper json, ClientIp clientIp) {
        this.jdbc = jdbc;
        this.json = json;
        this.clientIp = clientIp;
    }

    public void record(AuditCategory category, String action, String entityType, Object entityId, String summary,
            Map<String, ?> before, Map<String, ?> after) {
        AuthenticatedUser actor = CurrentUser.get().orElse(null);
        write(actor == null ? null : actor.userId(), actor == null ? SYSTEM : actor.email(), category, action,
                entityType, entityId, summary, before, after);
    }

    public void record(AuditCategory category, String action, String entityType, Object entityId, String summary) {
        record(category, action, entityType, entityId, summary, null, null);
    }

    /** For events without a signed-in principal, such as failed sign-ins. */
    public void recordAnonymous(AuditCategory category, String action, String actorLabel, String summary,
            Map<String, ?> details) {
        write(null, actorLabel, category, action, null, null, summary, null, details);
    }

    private void write(Long actorId, String actorLabel, AuditCategory category, String action, String entityType,
            Object entityId, String summary, Map<String, ?> before, Map<String, ?> after) {
        jdbc.sql("""
                        INSERT INTO audit_log (actor_id, actor_label, action, category, entity_type, entity_id, summary,
                                               before_data, after_data, ip_address)
                        VALUES (?, ?, ?, ?, ?, ?, ?, CAST(? AS jsonb), CAST(? AS jsonb), ?)""")
                .params(actorId, actorLabel, action, category.name(), entityType,
                        entityId == null ? null : entityId.toString(), truncate(summary, 300), toJson(before),
                        toJson(after), currentAddress())
                .update();
    }

    private String toJson(Map<String, ?> data) {
        return data == null ? null : json.writeValueAsString(data);
    }

    private String currentAddress() {
        return RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attributes
                ? truncate(clientIp.of(attributes.getRequest()), 64) : null;
    }

    private static String truncate(String value, int max) {
        return value == null || value.length() <= max ? value : value.substring(0, max);
    }
}
