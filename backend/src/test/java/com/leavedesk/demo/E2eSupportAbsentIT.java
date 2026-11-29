package com.leavedesk.demo;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

import com.leavedesk.support.IntegrationTest;

/** Outside the e2e profile the test hooks do not exist and anonymous callers are turned away. */
class E2eSupportAbsentIT extends IntegrationTest {

    @Test
    void resetEndpointIsUnavailableOutsideTheE2eProfile() throws Exception {
        mvc.perform(post("/api/test/reset").with(csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"seedDemo\":false}"))
                .andExpect(status().isUnauthorized());
    }
}
