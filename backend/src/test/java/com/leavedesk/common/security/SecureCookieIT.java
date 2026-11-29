package com.leavedesk.common.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;

import com.leavedesk.support.IntegrationTest;
import com.leavedesk.support.TestData;

/** The production cookie settings: Secure, HttpOnly and SameSite=Lax. */
@TestPropertySource(properties = "app.security.secure-cookie=true")
class SecureCookieIT extends IntegrationTest {

    @Test
    @Tag("REQ-AUTH-07")
    void sessionCookieIsSecureHttpOnlyAndLax() throws Exception {
        var person = data.employee(data.department("FIN", "Finance"), null);
        String setCookie = mvc.perform(post("/api/auth/login").secure(true).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + person.email() + "\",\"password\":\"" + TestData.PASSWORD + "\"}"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getHeaders("Set-Cookie").stream()
                .filter(header -> header.startsWith("LDSESSION=")).findFirst().orElseThrow();
        assertThat(setCookie).contains("Secure").contains("HttpOnly").contains("SameSite=Lax").contains("Path=/");
    }
}
