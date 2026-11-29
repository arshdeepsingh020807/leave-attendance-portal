package com.leavedesk.common.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.web.server.Shutdown;
import org.springframework.core.env.Environment;

import com.leavedesk.support.IntegrationTest;

/**
 * On SIGTERM the server stops accepting connections and lets in-flight requests finish for up to 25 seconds, inside
 * Render's 30-second limit before it kills the container.
 */
class GracefulShutdownIT extends IntegrationTest {

    @Autowired
    private Environment environment;

    @Test
    @Tag("REQ-DEP-07")
    void serverDrainsInFlightRequestsWithinRendersShutdownWindow() {
        assertThat(environment.getProperty("server.shutdown", Shutdown.class)).isEqualTo(Shutdown.GRACEFUL);
        Duration drain = environment.getProperty("spring.lifecycle.timeout-per-shutdown-phase", Duration.class);
        assertThat(drain).isEqualTo(Duration.ofSeconds(25)).isLessThan(Duration.ofSeconds(30));
    }
}
