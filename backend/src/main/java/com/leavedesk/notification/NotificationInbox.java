package com.leavedesk.notification;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.Map;

import org.springframework.data.domain.Sort;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.leavedesk.common.error.ApiException;
import com.leavedesk.common.time.OrgTime;
import com.leavedesk.common.web.PageQuery;
import com.leavedesk.common.web.PageResponse;
import com.leavedesk.search.PagedSql;

/** A user's own notifications with read state (REQ-NOT-01). Every query is scoped to the owner. */
@Service
public class NotificationInbox {

    private final JdbcClient jdbc;
    private final OrgTime time;

    public NotificationInbox(JdbcClient jdbc, OrgTime time) {
        this.jdbc = jdbc;
        this.time = time;
    }

    public record Item(long id, String type, String title, String body, String link, boolean read,
            Instant createdAt) {
    }

    @Transactional(readOnly = true)
    public PageResponse<Item> list(long userId, boolean unreadOnly, PageQuery page) {
        PagedSql query = new PagedSql("SELECT id, type, title, body, link, read_at, created_at", "FROM notification",
                "id").where("user_id = :userId", "userId", userId);
        if (unreadOnly) {
            query.where("read_at IS NULL");
        }
        return query.fetch(jdbc, page.toPageable(Map.of(), Sort.by(Sort.Order.desc("created_at"))),
                (rs, n) -> new Item(rs.getLong("id"), rs.getString("type"), rs.getString("title"),
                        rs.getString("body"), rs.getString("link"), rs.getTimestamp("read_at") != null,
                        rs.getTimestamp("created_at").toInstant()));
    }

    @Transactional(readOnly = true)
    public long unreadCount(long userId) {
        return jdbc.sql("SELECT count(*) FROM notification WHERE user_id = ? AND read_at IS NULL").param(userId)
                .query(Long.class).single();
    }

    /** Someone else's notification is reported as missing, so ids cannot be probed. */
    @Transactional
    public void markRead(long userId, long notificationId) {
        int updated = jdbc.sql("UPDATE notification SET read_at = COALESCE(read_at, ?) WHERE id = ? AND user_id = ?")
                .params(Timestamp.from(time.now()), notificationId, userId).update();
        if (updated == 0) {
            throw ApiException.notFound("Notification");
        }
    }

    @Transactional
    public void markAllRead(long userId) {
        jdbc.sql("UPDATE notification SET read_at = ? WHERE user_id = ? AND read_at IS NULL")
                .params(Timestamp.from(time.now()), userId).update();
    }
}
