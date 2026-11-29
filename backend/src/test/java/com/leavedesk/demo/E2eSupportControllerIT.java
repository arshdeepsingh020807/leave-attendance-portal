package com.leavedesk.demo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;

import com.leavedesk.common.security.LoginRateLimiter;
import com.leavedesk.common.time.OrgTime;
import com.leavedesk.support.IntegrationTest;

@ActiveProfiles({"test", "e2e"})
class E2eSupportControllerIT extends IntegrationTest {

    @Autowired
    private OrgTime time;

    @Autowired
    private LoginRateLimiter rateLimiter;

    @Test
    void resetEmptiesDataPinsTheClockAndForgetsSignInFailures() throws Exception {
        data.employee(data.department("ENG", "Engineering"), null);
        for (int i = 0; i < 5; i++) {
            rateLimiter.recordFailure("someone@example.com", "10.0.0.1");
        }

        mvc.perform(post("/api/test/reset").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"seedDemo\":false,\"now\":\"2026-03-02T04:00:00Z\"}"))
                .andExpect(status().isNoContent());

        assertThat(jdbc.sql("SELECT count(*) FROM employee").query(Integer.class).single()).isZero();
        assertThat(jdbc.sql("SELECT count(*) FROM leave_type").query(Integer.class).single()).isEqualTo(5);
        assertThat(time.now()).isEqualTo(Instant.parse("2026-03-02T04:00:00Z"));
        assertThat(rateLimiter.retryAfter("someone@example.com", "10.0.0.1")).isEmpty();
    }

    @Test
    void clockCanBePinnedAndReleased() throws Exception {
        mvc.perform(post("/api/test/clock").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"now\":\"2026-12-31T18:29:00Z\"}"))
                .andExpect(status().isNoContent());
        assertThat(time.today()).hasToString("2026-12-31");

        mvc.perform(post("/api/test/clock").with(csrf()).contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isNoContent());
        assertThat(time.now()).isAfter(Instant.parse("2026-11-01T00:00:00Z"));
    }
}
