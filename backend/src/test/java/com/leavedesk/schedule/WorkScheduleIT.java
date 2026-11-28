package com.leavedesk.schedule;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

import com.leavedesk.auth.SignedInIntegrationTest;
import com.leavedesk.support.TestData.Person;
import com.leavedesk.user.Role;

@Tag("REQ-EMP-07")
class WorkScheduleIT extends SignedInIntegrationTest {

    private static final String NIGHT = """
            {"name":"Night shift","startTime":"13:00","endTime":"22:00","graceMinutes":10,"halfDayMinutes":240,
             "fullDayMinutes":480,"workingDays":["MONDAY","TUESDAY","WEDNESDAY","THURSDAY","SATURDAY"],
             "isDefault":false}""";

    private Person admin;
    private Person hr;
    private long general;

    @BeforeEach
    void setUp() {
        var department = data.department("ENG", "Engineering");
        admin = data.employee(department, null, Role.ADMIN);
        hr = data.employee(department, null, Role.HR);
        general = jdbc.sql("SELECT id FROM work_schedule").query(Long.class).single();
    }

    private ResultActions create(Person caller, String body) throws Exception {
        return mvc.perform(post("/api/work-schedules").with(signedIn(caller)).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private ResultActions update(long id, String body) throws Exception {
        return mvc.perform(put("/api/work-schedules/{id}", id).with(signedIn(admin)).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private long defaultSchedule() {
        return jdbc.sql("SELECT id FROM work_schedule WHERE is_default").query(Long.class).single();
    }

    @Test
    void everyoneCanListSchedules() throws Exception {
        mvc.perform(get("/api/work-schedules").with(signedIn(hr)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].name").value("General shift"))
                .andExpect(jsonPath("$[0].startTime").value("09:30:00"))
                .andExpect(jsonPath("$[0].graceMinutes").value(15))
                .andExpect(jsonPath("$[0].workingDays", contains("MONDAY", "TUESDAY", "WEDNESDAY", "THURSDAY",
                        "FRIDAY")))
                .andExpect(jsonPath("$[0].isDefault").value(true));
    }

    @Test
    @Tag("REQ-AUD-01")
    void administratorsCreateSchedules() throws Exception {
        create(admin, NIGHT).andExpect(status().isCreated())
                .andExpect(jsonPath("$.name").value("Night shift"))
                .andExpect(jsonPath("$.endTime").value("22:00:00"))
                .andExpect(jsonPath("$.workingDays", contains("MONDAY", "TUESDAY", "WEDNESDAY", "THURSDAY",
                        "SATURDAY")))
                .andExpect(jsonPath("$.isDefault").value(false));
        assertThat(jdbc.sql("SELECT working_days FROM work_schedule WHERE name = 'Night shift'")
                .query(Integer.class).single()).isEqualTo(1 + 2 + 4 + 8 + 32);
        // Times are wall-clock values and must not be shifted by any time zone on the way in or out.
        assertThat(jdbc.sql("SELECT start_time || '-' || end_time FROM work_schedule WHERE name = 'Night shift'")
                .query(String.class).single()).isEqualTo("13:00:00-22:00:00");
        assertThat(jdbc.sql("SELECT after_data->>'name' FROM audit_log WHERE action = 'SCHEDULE_CREATED'")
                .query(String.class).single()).isEqualTo("Night shift");
    }

    @Test
    void makingAScheduleTheDefaultClearsTheOldDefaultAtomically() throws Exception {
        create(admin, NIGHT.replace("\"isDefault\":false", "\"isDefault\":true")).andExpect(status().isCreated())
                .andExpect(jsonPath("$.isDefault").value(true));
        long night = defaultSchedule();
        assertThat(night).isNotEqualTo(general);

        update(general, NIGHT.replace("Night shift", "General shift").replace("\"isDefault\":false",
                "\"isDefault\":true,\"version\":1")).andExpect(status().isOk())
                .andExpect(jsonPath("$.isDefault").value(true));
        assertThat(defaultSchedule()).isEqualTo(general);
        assertThat(jdbc.sql("SELECT count(*) FROM work_schedule WHERE is_default").query(Integer.class).single())
                .isEqualTo(1);
    }

    @Test
    void theDefaultCannotSimplyBeSwitchedOff() throws Exception {
        update(general, NIGHT.replace("Night shift", "General shift").replace("}", ",\"version\":0}"))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.detail").value("One schedule must always be the default. Make another "
                        + "schedule the default instead."));
    }

    @Test
    void updatesNeedTheCurrentVersion() throws Exception {
        String body = NIGHT.replace("Night shift", "General shift").replace("\"isDefault\":false",
                "\"isDefault\":true,\"version\":0");
        update(general, body).andExpect(status().isOk()).andExpect(jsonPath("$.version").value(1))
                .andExpect(jsonPath("$.startTime").value("13:00:00"));
        update(general, body).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("STALE_VERSION"));
        update(9999, body).andExpect(status().isNotFound());
        assertThat(jdbc.sql("""
                        SELECT (before_data->>'startTime') || ' -> ' || (after_data->>'startTime') FROM audit_log
                        WHERE action = 'SCHEDULE_UPDATED'""").query(String.class).single()).isEqualTo("09:30 -> 13:00");
    }

    @Test
    void hoursAndDaysAreValidated() throws Exception {
        create(admin, NIGHT.replace("\"endTime\":\"22:00\"", "\"endTime\":\"12:00\"")
                .replace("\"fullDayMinutes\":480", "\"fullDayMinutes\":240"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.endTime").value("The end time must be after the start time."))
                .andExpect(jsonPath("$.errors.fullDayMinutes")
                        .value("The full-day minimum must be longer than the half-day minimum."));
        create(admin, """
                {"name":"","graceMinutes":121,"halfDayMinutes":0,"fullDayMinutes":2000,"workingDays":[]}""")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.name").value("Enter a schedule name."))
                .andExpect(jsonPath("$.errors.startTime").value("Enter a start time."))
                .andExpect(jsonPath("$.errors.graceMinutes").value("Enter 0 to 120 minutes."))
                .andExpect(jsonPath("$.errors.halfDayMinutes").value("Enter at least 1 minute."))
                .andExpect(jsonPath("$.errors.fullDayMinutes").value("Enter no more than 1440 minutes."))
                .andExpect(jsonPath("$.errors.workingDays").value("Choose at least one working day."));
        create(admin, NIGHT.replace("Night shift", "General shift"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("A work schedule with this name already exists."));
    }

    @Test
    @Tag("REQ-RBAC-05")
    void hrCannotChangeSchedules() throws Exception {
        create(hr, NIGHT).andExpect(status().isForbidden());
        mvc.perform(put("/api/work-schedules/{id}", general).with(signedIn(hr)).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(NIGHT)).andExpect(status().isForbidden());
    }
}
