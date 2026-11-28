package com.leavedesk.common.security;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

class ClientIpTest {

    private static ClientIp resolver(String header) {
        return new ClientIp(new SecurityProperties(true, Duration.ofHours(12), Duration.ofMinutes(30), 5,
                Duration.ofMinutes(15), header, null));
    }

    private static MockHttpServletRequest request() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRemoteAddr("10.0.0.9");
        request.addHeader("X-Forwarded-For", "6.6.6.6, 203.0.113.7");
        return request;
    }

    @Test
    void usesTheSocketAddressWhenNoHeaderIsTrusted() {
        assertThat(resolver(null).of(request())).isEqualTo("10.0.0.9");
        assertThat(resolver("").of(request())).isEqualTo("10.0.0.9");
    }

    @Test
    void usesOnlyTheConfiguredEdgeHeaderAndNeverForwardedFor() {
        MockHttpServletRequest request = request();
        request.addHeader("True-Client-IP", " 198.51.100.4 ");
        assertThat(resolver("True-Client-IP").of(request)).isEqualTo("198.51.100.4");
        assertThat(resolver("True-Client-IP").of(request())).isEqualTo("10.0.0.9");
    }

    @Test
    void defaultBcryptCostIsTwelve() {
        assertThat(resolver(null).toString()).isNotBlank();
        assertThat(new SecurityProperties(false, null, null, 5, null, null, null).bcryptStrengthOrDefault()).isEqualTo(12);
        assertThat(new SecurityProperties(false, null, null, 5, null, null, 4).bcryptStrengthOrDefault()).isEqualTo(4);
    }
}
