package com.leavedesk.notification;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import com.leavedesk.support.IntegrationTest;

class NotificationServiceIT extends IntegrationTest {

    @Autowired
    private NotificationService notifications;

    @Test
    void sameDedupeKeyIsDeliveredOnce() {
        var person = data.employee(data.department("HRD", "People"), null);
        assertThat(notifications.notify(person.userId(), NotificationType.HOLIDAY_UPCOMING, "Holiday on Friday",
                "Office closed", "/holidays", "holiday:7:" + person.userId())).isTrue();
        assertThat(notifications.notify(person.userId(), NotificationType.HOLIDAY_UPCOMING, "Holiday on Friday",
                "Office closed", "/holidays", "holiday:7:" + person.userId())).isFalse();
        assertThat(jdbc.sql("SELECT count(*) FROM notification").query(Integer.class).single()).isEqualTo(1);
    }
}
