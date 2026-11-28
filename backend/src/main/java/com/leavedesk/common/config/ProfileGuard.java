package com.leavedesk.common.config;

import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.stereotype.Component;

/** The e2e profile exposes a database reset and a movable clock; it must never run with production settings. */
@Component
class ProfileGuard {

    ProfileGuard(Environment environment) {
        if (environment.acceptsProfiles(Profiles.of("prod")) && environment.acceptsProfiles(Profiles.of("e2e | test"))) {
            throw new IllegalStateException("The e2e and test profiles cannot be combined with the prod profile");
        }
    }
}
