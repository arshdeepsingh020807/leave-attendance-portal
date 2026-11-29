package com.leavedesk.common.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import org.junit.jupiter.api.Test;

import com.leavedesk.support.IntegrationTest;
import com.leavedesk.support.TestData.Person;
import com.leavedesk.user.Role;

import tools.jackson.databind.SerializationFeature;
import tools.jackson.databind.json.JsonMapper;

/**
 * Keeps docs/openapi.json in step with the API. Regenerate it after changing an endpoint with
 * {@code ./mvnw test -Dtest=OpenApiExportIT -Dopenapi.write=true}; otherwise this test fails on any difference.
 */
class OpenApiExportIT extends IntegrationTest {

    private static final Path SPEC = Path.of("..", "docs", "openapi.json");
    private static final JsonMapper JSON = JsonMapper.builder()
            .enable(SerializationFeature.INDENT_OUTPUT, SerializationFeature.ORDER_MAP_ENTRIES_BY_KEYS).build();

    @Test
    void theCommittedSpecificationMatchesTheApi() throws Exception {
        Person admin = data.employee(data.department("ENG", "Engineering"), null, Role.ADMIN);
        String body = mvc.perform(get("/api/openapi").with(as(admin)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.info.title").value("LeaveDesk API"))
                .andExpect(jsonPath("$.components.securitySchemes.session.name").value("LDSESSION"))
                .andExpect(jsonPath("$.components.securitySchemes.csrf.name").value("X-XSRF-TOKEN"))
                .andExpect(jsonPath("$.paths['/api/auth/csrf'].get.security").isEmpty())
                .andExpect(jsonPath("$.paths['/api/auth/login'].post.security[0].session").doesNotExist())
                .andExpect(jsonPath("$.paths['/api/auth/login'].post.security[0].csrf").isArray())
                .andExpect(jsonPath("$.paths['/api/leave-requests'].get.security[0].csrf").doesNotExist())
                .andExpect(jsonPath("$.paths['/api/leave-requests'].post.security[0].session").isArray())
                .andExpect(jsonPath("$.paths['/api/leave-requests'].post.security[0].csrf").isArray())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        String canonical = JSON.writeValueAsString(JSON.readValue(body, Map.class)) + "\n";

        if (Boolean.getBoolean("openapi.write")) {
            Files.createDirectories(SPEC.getParent());
            Files.writeString(SPEC, canonical);
            return;
        }
        assertThat(SPEC).as("docs/openapi.json is missing; run OpenApiExportIT with -Dopenapi.write=true").exists();
        assertThat(Files.readString(SPEC))
                .as("docs/openapi.json is out of date; run OpenApiExportIT with -Dopenapi.write=true and commit it")
                .isEqualTo(canonical);
    }

    @Test
    void theSpecificationIsOnlyForAdministrators() throws Exception {
        Person employee = data.employee(data.department("ENG", "Engineering"), null, Role.HR);
        mvc.perform(get("/api/openapi").with(as(employee))).andExpect(status().isForbidden());
        mvc.perform(get("/api/openapi")).andExpect(status().isUnauthorized());
    }
}
