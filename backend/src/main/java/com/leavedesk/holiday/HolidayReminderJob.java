package com.leavedesk.holiday;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import com.leavedesk.common.time.OrgTime;
import com.leavedesk.notification.NotificationService;
import com.leavedesk.notification.NotificationType;

/**
 * Reminds every active user of holidays coming up within the organisation's reminder window (tomorrow up to
 * {@code holiday_reminder_days} ahead). Runs several times a day so the reminder arrives early in any time zone;
 * the dedupe key {@code holiday:{holidayId}:{userId}} keeps it to one reminder per holiday and person.
 */
@Component
public class HolidayReminderJob {

    private static final DateTimeFormatter WHEN = DateTimeFormatter.ofPattern("EEEE, d MMMM yyyy", Locale.ENGLISH);

    private final HolidayRepository holidays;
    private final NotificationService notifications;
    private final JdbcClient jdbc;
    private final OrgTime time;

    public HolidayReminderJob(HolidayRepository holidays, NotificationService notifications, JdbcClient jdbc,
            OrgTime time) {
        this.holidays = holidays;
        this.notifications = notifications;
        this.jdbc = jdbc;
        this.time = time;
    }

    @Scheduled(cron = "0 5 */6 * * *")
    @Transactional
    public void remind() {
        int days = jdbc.sql("SELECT holiday_reminder_days FROM org_setting WHERE id = 1").query(Integer.class)
                .single();
        LocalDate today = time.today();
        List<Holiday> upcoming = holidays.findByDateBetweenOrderByDate(today.plusDays(1), today.plusDays(days));
        if (upcoming.isEmpty()) {
            return;
        }
        List<Long> users = jdbc.sql("""
                        SELECT u.id FROM app_user u JOIN employee e ON e.user_id = u.id
                        WHERE u.active AND e.status = 'ACTIVE' ORDER BY u.id""")
                .query(Long.class).list();
        for (Holiday holiday : upcoming) {
            String when = holiday.getDate().equals(today.plusDays(1)) ? "tomorrow"
                    : "on " + WHEN.format(holiday.getDate());
            for (long user : users) {
                notifications.notify(user, NotificationType.HOLIDAY_UPCOMING,
                        "Upcoming holiday: " + holiday.getName(), holiday.getName() + " is " + when + ".",
                        "/calendar", "holiday:" + holiday.getId() + ":" + user);
            }
        }
    }
}
