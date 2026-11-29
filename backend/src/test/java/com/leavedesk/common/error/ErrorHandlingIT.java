package com.leavedesk.common.error;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

import com.leavedesk.support.IntegrationTest;

class ErrorHandlingIT extends IntegrationTest {

    @Test
    void unknownApiPathIsAJsonNotFound() throws Exception {
        var person = data.employee(data.department("OPS", "Operations"), null);
        mvc.perform(get("/api/does-not-exist").with(as(person)))
                .andExpect(status().isNotFound())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("NOT_FOUND"));
    }

    @Test
    void malformedJsonIsABadRequest() throws Exception {
        mvc.perform(post("/api/auth/login").with(csrf()).contentType(MediaType.APPLICATION_JSON).content("{not json"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("MALFORMED_REQUEST"));
    }

    @Test
    @Tag("REQ-DEP-04")
    void clientRoutesFallBackToTheSinglePageApp() throws Exception {
        mvc.perform(get("/leave/requests/42"))
                .andExpect(status().isOk())
                .andExpect(content().string(org.hamcrest.Matchers.containsString("<div id=\"root\">")));
    }

    @Test
    void missingAssetsAreNotReplacedByTheApp() throws Exception {
        mvc.perform(get("/assets/missing-file.js")).andExpect(status().isNotFound());
    }

    @Test
    @Tag("REQ-DEP-04")
    void fingerprintedAssetsAreCachedForAYearButTheAppShellIsNot() throws Exception {
        mvc.perform(get("/assets/app-3f9a2c.js"))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "max-age=31536000, public, immutable"));
        mvc.perform(get("/leave/requests/42"))
                .andExpect(header().string("Cache-Control", org.hamcrest.Matchers.containsString("no-cache")));
    }

    @Test
    @Tag("REQ-DEP-03")
    void healthProbesArePublic() throws Exception {
        mvc.perform(get("/actuator/health/readiness"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"));
        mvc.perform(get("/actuator/health/liveness")).andExpect(status().isOk());
    }
}
