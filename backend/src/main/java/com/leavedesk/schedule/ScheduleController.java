package com.leavedesk.schedule;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.leavedesk.schedule.ScheduleService.ScheduleView;

import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/work-schedules")
class ScheduleController {

    private final ScheduleService schedules;

    ScheduleController(ScheduleService schedules) {
        this.schedules = schedules;
    }

    @GetMapping
    List<ScheduleView> list() {
        return schedules.list();
    }

    @PostMapping
    @PreAuthorize("hasAuthority('SETTINGS_MANAGE')")
    @ResponseStatus(HttpStatus.CREATED)
    ScheduleView create(@Valid @RequestBody ScheduleRequest body) {
        return schedules.create(body);
    }

    @PutMapping("/{scheduleId}")
    @PreAuthorize("hasAuthority('SETTINGS_MANAGE')")
    ScheduleView update(@PathVariable long scheduleId, @Valid @RequestBody ScheduleRequest body) {
        return schedules.update(scheduleId, body);
    }
}
