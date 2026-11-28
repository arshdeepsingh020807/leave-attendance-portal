package com.leavedesk.settings;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.leavedesk.common.time.OrgTime;
import com.leavedesk.settings.SettingsService.SettingsView;

import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/settings")
@PreAuthorize("hasAuthority('SETTINGS_MANAGE')")
class SettingsController {

    private final SettingsService settings;
    private final OrgTime time;

    SettingsController(SettingsService settings, OrgTime time) {
        this.settings = settings;
        this.time = time;
    }

    @GetMapping
    SettingsView get() {
        return settings.get();
    }

    @PutMapping
    SettingsView update(@Valid @RequestBody SettingsRequest body) {
        SettingsView updated = settings.update(body);
        // After the commit, so no request can cache the old zone between the refresh and the commit.
        time.refresh();
        return updated;
    }
}
