package com.leavedesk.leave.compoff;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Expires comp-off credits whose validity has passed; runs every few hours and is idempotent. */
@Component
class CompOffExpiryJob {

    private final CompOffService service;

    CompOffExpiryJob(CompOffService service) {
        this.service = service;
    }

    @Scheduled(cron = "0 25 */6 * * *")
    void expire() {
        service.expireCredits();
    }
}
