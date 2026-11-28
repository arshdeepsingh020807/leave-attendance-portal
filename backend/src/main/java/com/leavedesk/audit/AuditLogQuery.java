package com.leavedesk.audit;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

import org.springframework.data.domain.Sort;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.leavedesk.common.error.ApiException;
import com.leavedesk.common.error.ErrorCode;
import com.leavedesk.common.security.AuthenticatedUser;
import com.leavedesk.common.security.Permission;
import com.leavedesk.common.time.OrgTime;
import com.leavedesk.common.web.PageQuery;
import com.leavedesk.common.web.PageResponse;
import com.leavedesk.search.LikePattern;
import com.leavedesk.search.PagedSql;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Reads the audit trail, scoped by role (REQ-AUD-02). */
@Service
public class AuditLogQuery {

    /** The categories HR may review with AUDIT_VIEW; the rest need AUDIT_VIEW_ALL. */
    static final Set<AuditCategory> HR_CATEGORIES = EnumSet.of(AuditCategory.LEAVE, AuditCategory.BALANCE,
            AuditCategory.ATTENDANCE, AuditCategory.POLICY, AuditCategory.EMPLOYEE);

    private final JdbcClient jdbc;
    private final JsonMapper json;
    private final OrgTime time;

    public AuditLogQuery(JdbcClient jdbc, JsonMapper json, OrgTime time) {
        this.jdbc = jdbc;
        this.json = json;
        this.time = time;
    }

    public record Filter(AuditCategory category, Long actorId, String entityType, String entityId, LocalDate from,
            LocalDate to, String q) {
    }

    public record Actor(Long id, String label) {
    }

    public record Entry(long id, Actor actor, String action, AuditCategory category, String entityType,
            String entityId, String summary, JsonNode before, JsonNode after, String ipAddress, Instant createdAt) {
    }

    @Transactional(readOnly = true)
    public PageResponse<Entry> search(Filter filter, PageQuery page, AuthenticatedUser viewer) {
        PagedSql query = new PagedSql("""
                SELECT id, actor_id, actor_label, action, category, entity_type, entity_id, summary,
                       before_data::text AS before_data, after_data::text AS after_data, ip_address, created_at""",
                "FROM audit_log", "id");
        if (!viewer.has(Permission.AUDIT_VIEW_ALL)) {
            if (filter.category() != null && !HR_CATEGORIES.contains(filter.category())) {
                throw ApiException.forbidden();
            }
            query.where("category IN (:hrCategories)", "hrCategories",
                    HR_CATEGORIES.stream().map(Enum::name).toList());
        }
        if (filter.category() != null) {
            query.where("category = :category", "category", filter.category().name());
        }
        if (filter.actorId() != null) {
            query.where("actor_id = :actorId", "actorId", filter.actorId());
        }
        if (filter.entityType() != null && !filter.entityType().isBlank()) {
            query.where("entity_type = :entityType", "entityType", filter.entityType().trim());
        }
        if (filter.entityId() != null && !filter.entityId().isBlank()) {
            query.where("entity_id = :entityId", "entityId", filter.entityId().trim());
        }
        if (filter.from() != null && filter.to() != null && filter.from().isAfter(filter.to())) {
            throw new ApiException(ErrorCode.VALIDATION_FAILED, "The start date must not be after the end date.");
        }
        if (filter.from() != null) {
            query.where("created_at >= :from", "from", startOf(filter.from()));
        }
        if (filter.to() != null) {
            query.where("created_at < :to", "to", startOf(filter.to().plusDays(1)));
        }
        if (filter.q() != null && !filter.q().isBlank()) {
            query.where("(lower(summary) LIKE :q ESCAPE '\\' OR lower(actor_label) LIKE :q ESCAPE '\\')", "q",
                    LikePattern.contains(filter.q()));
        }
        return query.fetch(jdbc, page.toPageable(Map.of(), Sort.by(Sort.Order.desc("created_at"))),
                (rs, n) -> {
                    long actorId = rs.getLong("actor_id");
                    Actor actor = new Actor(rs.wasNull() ? null : actorId, rs.getString("actor_label"));
                    return new Entry(rs.getLong("id"), actor, rs.getString("action"),
                            AuditCategory.valueOf(rs.getString("category")), rs.getString("entity_type"),
                            rs.getString("entity_id"), rs.getString("summary"), parse(rs.getString("before_data")),
                            parse(rs.getString("after_data")), rs.getString("ip_address"),
                            rs.getTimestamp("created_at").toInstant());
                });
    }

    private Timestamp startOf(LocalDate date) {
        return Timestamp.from(date.atStartOfDay(time.zone()).toInstant());
    }

    private JsonNode parse(String data) {
        return data == null ? null : json.readTree(data);
    }
}
