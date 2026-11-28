package com.leavedesk.settings;

import java.time.DateTimeException;
import java.time.ZoneId;
import java.util.Map;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.leavedesk.audit.AuditCategory;
import com.leavedesk.audit.AuditService;
import com.leavedesk.audit.AuditSnapshot;
import com.leavedesk.common.error.ApiException;
import com.leavedesk.common.error.ErrorCode;

/** The single row of organisation settings (REQ-EMP-08). */
@Service
public class SettingsService {

    private final JdbcClient jdbc;
    private final AuditService audit;

    public SettingsService(JdbcClient jdbc, AuditService audit) {
        this.jdbc = jdbc;
        this.audit = audit;
    }

    public record SettingsView(String name, String address, String timezone, int holidayReminderDays,
            int correctionWindowDays, int compOffValidityDays, boolean recalcOnHolidayChange, int version) {
    }

    @Transactional(readOnly = true)
    public SettingsView get() {
        return jdbc.sql("""
                        SELECT name, address, timezone, holiday_reminder_days, correction_window_days,
                               comp_off_validity_days, recalc_on_holiday_change, version
                        FROM org_setting WHERE id = 1""")
                .query((rs, n) -> new SettingsView(rs.getString("name"), rs.getString("address"),
                        rs.getString("timezone"), rs.getInt("holiday_reminder_days"),
                        rs.getInt("correction_window_days"), rs.getInt("comp_off_validity_days"),
                        rs.getBoolean("recalc_on_holiday_change"), rs.getInt("version")))
                .single();
    }

    /** Callers must refresh {@code OrgTime} after this commits, because the time zone may have changed. */
    @Transactional
    public SettingsView update(SettingsRequest request) {
        String zone = request.timezone().trim();
        try {
            ZoneId.of(zone);
        } catch (DateTimeException ex) {
            throw new ApiException(ErrorCode.VALIDATION_FAILED, ErrorCode.VALIDATION_FAILED.defaultMessage(),
                    Map.of("errors", Map.of("timezone", "Choose a valid time zone, such as Asia/Kolkata.")));
        }
        SettingsView before = get();
        int updated = jdbc.sql("""
                        UPDATE org_setting SET name = ?, address = ?, timezone = ?, holiday_reminder_days = ?,
                               correction_window_days = ?, comp_off_validity_days = ?, recalc_on_holiday_change = ?,
                               updated_at = now(), version = version + 1
                        WHERE id = 1 AND version = ?""")
                .params(request.name().trim(), request.address() == null || request.address().isBlank()
                                ? null : request.address().trim(), zone, request.holidayReminderDays(),
                        request.correctionWindowDays(), request.compOffValidityDays(),
                        request.recalcOnHolidayChange(), request.version())
                .update();
        if (updated == 0) {
            throw new ApiException(ErrorCode.STALE_VERSION);
        }
        SettingsView after = get();
        audit.record(AuditCategory.SETTINGS, "SETTINGS_UPDATED", "ORG_SETTING", 1, "Updated organisation settings",
                snapshot(before), snapshot(after));
        return after;
    }

    private static Map<String, Object> snapshot(SettingsView settings) {
        return AuditSnapshot.of("name", settings.name(), "address", settings.address(),
                "timezone", settings.timezone(), "holidayReminderDays", settings.holidayReminderDays(),
                "correctionWindowDays", settings.correctionWindowDays(),
                "compOffValidityDays", settings.compOffValidityDays(),
                "recalcOnHolidayChange", settings.recalcOnHolidayChange());
    }
}
