package com.leavedesk.settings;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.ZoneId;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

import com.leavedesk.common.time.OrgTime;
import com.leavedesk.support.IntegrationTest;
import com.leavedesk.support.TestData.Person;
import com.leavedesk.user.Role;

@Tag("REQ-EMP-08")
class SettingsIT extends IntegrationTest {

    private static final String VALID = """
            {"name":"Acme India","address":"Pune","timezone":"Europe/London","holidayReminderDays":30,
             "correctionWindowDays":90,"compOffValidityDays":365,"recalcOnHolidayChange":false,"version":0}""";

    @Autowired
    private OrgTime time;

    private Person admin;
    private Person hr;

    @BeforeEach
    void setUp() {
        var department = data.department("ENG", "Engineering");
        admin = data.employee(department, null, Role.ADMIN);
        hr = data.employee(department, null, Role.HR);
        time.refresh();
    }

    @AfterEach
    void restoreZoneCache() {
        // The database is reset before the next test; the cached zone must follow it.
        time.refresh();
    }

    private ResultActions save(Person caller, String body) throws Exception {
        return mvc.perform(put("/api/settings").with(as(caller)).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    @Test
    void administratorsReadTheSettings() throws Exception {
        mvc.perform(get("/api/settings").with(as(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("LeaveDesk"))
                .andExpect(jsonPath("$.timezone").value("Asia/Kolkata"))
                .andExpect(jsonPath("$.holidayReminderDays").value(3))
                .andExpect(jsonPath("$.correctionWindowDays").value(30))
                .andExpect(jsonPath("$.compOffValidityDays").value(90))
                .andExpect(jsonPath("$.recalcOnHolidayChange").value(true))
                .andExpect(jsonPath("$.version").value(0));
    }

    @Test
    @Tag("REQ-AUD-01")
    void savingAppliesTheNewTimeZoneImmediatelyAndIsAudited() throws Exception {
        assertThat(time.zone()).isEqualTo(ZoneId.of("Asia/Kolkata"));
        save(admin, VALID).andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Acme India"))
                .andExpect(jsonPath("$.timezone").value("Europe/London"))
                .andExpect(jsonPath("$.version").value(1));
        assertThat(time.zone()).isEqualTo(ZoneId.of("Europe/London"));
        assertThat(jdbc.sql("""
                        SELECT (before_data->>'timezone') || ' -> ' || (after_data->>'timezone') FROM audit_log
                        WHERE action = 'SETTINGS_UPDATED'""").query(String.class).single())
                .isEqualTo("Asia/Kolkata -> Europe/London");
    }

    @Test
    void namesAreTrimmedAndABlankOrMissingAddressIsStoredAsNone() throws Exception {
        save(admin, VALID.replace("\"Acme India\"", "\"  Acme India  \"").replace("\"Pune\"", "\"   \""))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Acme India"))
                .andExpect(jsonPath("$.address").doesNotExist());
        save(admin, VALID.replace("\"address\":\"Pune\",", "").replace("\"version\":0", "\"version\":1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.address").doesNotExist());
        assertThat(jdbc.sql("SELECT address FROM org_setting").query(String.class).optional()).isEmpty();
    }

    @Test
    void aStaleVersionIsRejected() throws Exception {
        save(admin, VALID).andExpect(status().isOk());
        save(admin, VALID).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("STALE_VERSION"));
    }

    @Test
    void valuesAreValidatedAgainstTheAllowedRanges() throws Exception {
        save(admin, VALID.replace("Europe/London", "Mars/Olympus")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.timezone").value("Choose a valid time zone, such as Asia/Kolkata."));
        save(admin, """
                {"name":"","holidayReminderDays":31,"correctionWindowDays":0,"compOffValidityDays":366,
                 "timezone":"UTC","version":0}""")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.name").value("Enter the organisation name."))
                .andExpect(jsonPath("$.errors.holidayReminderDays").value("Enter 0 to 30 days."))
                .andExpect(jsonPath("$.errors.correctionWindowDays").value("Enter 1 to 90 days."))
                .andExpect(jsonPath("$.errors.compOffValidityDays").value("Enter 1 to 365 days."))
                .andExpect(jsonPath("$.errors.recalcOnHolidayChange")
                        .value("Choose whether holiday changes recalculate leave."));
        assertThat(jdbc.sql("SELECT version FROM org_setting").query(Integer.class).single()).isZero();
    }

    @Test
    @Tag("REQ-RBAC-05")
    void hrAndEmployeesCannotReadOrChangeSettings() throws Exception {
        mvc.perform(get("/api/settings").with(as(hr))).andExpect(status().isForbidden());
        save(hr, VALID).andExpect(status().isForbidden());
        mvc.perform(get("/api/settings")).andExpect(status().isUnauthorized());
    }
}
