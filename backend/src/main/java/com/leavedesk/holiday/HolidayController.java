package com.leavedesk.holiday;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.leavedesk.common.error.ApiException;
import com.leavedesk.common.error.ErrorCode;
import com.leavedesk.common.time.OrgTime;
import com.leavedesk.holiday.HolidayDtos.HolidayRequest;
import com.leavedesk.holiday.HolidayDtos.HolidayResponse;

import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/holidays")
class HolidayController {

    private final HolidayService service;
    private final OrgTime time;

    HolidayController(HolidayService service, OrgTime time) {
        this.service = service;
        this.time = time;
    }

    @GetMapping
    List<HolidayResponse> list(@RequestParam(required = false) Integer year) {
        int selected = year == null ? time.today().getYear() : year;
        if (selected < 2000 || selected > 2100) {
            throw new ApiException(ErrorCode.VALIDATION_FAILED, "Choose a year between 2000 and 2100.");
        }
        return service.list(selected);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('HOLIDAY_MANAGE')")
    HolidayResponse create(@Valid @RequestBody HolidayRequest body) {
        return service.create(body);
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAuthority('HOLIDAY_MANAGE')")
    HolidayResponse update(@PathVariable long id, @Valid @RequestBody HolidayRequest body) {
        return service.update(id, body);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasAuthority('HOLIDAY_MANAGE')")
    void delete(@PathVariable long id, @RequestParam Integer version) {
        service.delete(id, version);
    }
}
