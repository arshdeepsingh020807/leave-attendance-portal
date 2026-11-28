package com.leavedesk.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import com.leavedesk.auth.SignedInIntegrationTest;
import com.leavedesk.support.TestData.Person;

@Tag("REQ-NOT-01")
class NotificationApiIT extends SignedInIntegrationTest {

    @Autowired
    private NotificationService notifications;

    private Person asha;
    private Person ravi;

    @BeforeEach
    void setUp() {
        var department = data.department("ENG", "Engineering");
        asha = data.employee(department, null);
        ravi = data.employee(department, null);
        for (int i = 1; i <= 3; i++) {
            notifications.notify(asha.userId(), NotificationType.LEAVE_APPROVED, "Leave " + i + " approved",
                    "Enjoy your time off.", "/leave/" + i, "test:" + i);
        }
        notifications.notify(ravi.userId(), NotificationType.HOLIDAY_UPCOMING, "Holiday on Friday", "Office closed",
                null, "test:ravi");
        jdbc.sql("UPDATE notification SET created_at = created_at - (id || ' minutes')::interval").update();
    }

    private long idOf(String title) {
        return jdbc.sql("SELECT id FROM notification WHERE title = ?").param(title).query(Long.class).single();
    }

    @Test
    void usersSeeOnlyTheirOwnNotificationsNewestFirst() throws Exception {
        mvc.perform(get("/api/notifications").with(signedIn(asha)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[*].title", contains("Leave 1 approved", "Leave 2 approved",
                        "Leave 3 approved")))
                .andExpect(jsonPath("$.items[0].type").value("LEAVE_APPROVED"))
                .andExpect(jsonPath("$.items[0].body").value("Enjoy your time off."))
                .andExpect(jsonPath("$.items[0].link").value("/leave/1"))
                .andExpect(jsonPath("$.items[0].read").value(false))
                .andExpect(jsonPath("$.items[0].createdAt").exists())
                .andExpect(jsonPath("$.totalItems").value(3));
        mvc.perform(get("/api/notifications").param("size", "2").param("page", "1").with(signedIn(asha)))
                .andExpect(jsonPath("$.items[*].title", contains("Leave 3 approved")));
    }

    @Test
    void readStateAndUnreadCount() throws Exception {
        mvc.perform(get("/api/notifications/unread-count").with(signedIn(asha)))
                .andExpect(jsonPath("$.count").value(3));
        mvc.perform(post("/api/notifications/{id}/read", idOf("Leave 2 approved")).with(signedIn(asha)).with(csrf()))
                .andExpect(status().isNoContent());
        mvc.perform(post("/api/notifications/{id}/read", idOf("Leave 2 approved")).with(signedIn(asha)).with(csrf()))
                .andExpect(status().isNoContent());
        mvc.perform(get("/api/notifications/unread-count").with(signedIn(asha)))
                .andExpect(jsonPath("$.count").value(2));
        mvc.perform(get("/api/notifications").param("unreadOnly", "true").with(signedIn(asha)))
                .andExpect(jsonPath("$.items[*].title", contains("Leave 1 approved", "Leave 3 approved")));
        mvc.perform(get("/api/notifications").with(signedIn(asha)))
                .andExpect(jsonPath("$.items[1].read").value(true));
    }

    @Test
    void markingAllReadLeavesOtherUsersAlone() throws Exception {
        mvc.perform(post("/api/notifications/read-all").with(signedIn(asha)).with(csrf()))
                .andExpect(status().isNoContent());
        mvc.perform(get("/api/notifications/unread-count").with(signedIn(asha)))
                .andExpect(jsonPath("$.count").value(0));
        mvc.perform(get("/api/notifications/unread-count").with(signedIn(ravi)))
                .andExpect(jsonPath("$.count").value(1));
    }

    @Test
    @Tag("REQ-RBAC-02")
    void someoneElsesNotificationCannotBeTouched() throws Exception {
        long ravis = idOf("Holiday on Friday");
        mvc.perform(post("/api/notifications/{id}/read", ravis).with(signedIn(asha)).with(csrf()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.detail").value("Notification was not found."));
        mvc.perform(post("/api/notifications/{id}/read", 99999).with(signedIn(asha)).with(csrf()))
                .andExpect(status().isNotFound());
        assertThat(jdbc.sql("SELECT read_at IS NULL FROM notification WHERE id = ?").param(ravis)
                .query(Boolean.class).single()).isTrue();
    }

    @Test
    void signInAndCsrfAreRequired() throws Exception {
        mvc.perform(get("/api/notifications")).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/notifications/read-all").with(signedIn(asha))).andExpect(status().isForbidden());
    }
}
