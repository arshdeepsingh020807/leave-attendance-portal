package com.leavedesk.calendar;

import java.time.YearMonth;
import java.time.format.DateTimeParseException;
import java.util.Locale;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.leavedesk.common.error.ApiException;
import com.leavedesk.common.error.ErrorCode;
import com.leavedesk.common.security.AuthenticatedUser;
import com.leavedesk.calendar.CalendarService.Month;
import com.leavedesk.calendar.CalendarService.Scope;

@RestController
class CalendarController {

    private final CalendarService service;

    CalendarController(CalendarService service) {
        this.service = service;
    }

    @GetMapping("/api/calendar")
    Month month(@AuthenticationPrincipal AuthenticatedUser user, @RequestParam String month,
            @RequestParam(defaultValue = "me") String scope, @RequestParam(required = false) Long departmentId) {
        YearMonth parsed;
        Scope selected;
        try {
            parsed = YearMonth.parse(month);
            selected = Scope.valueOf(scope.toUpperCase(Locale.ROOT));
        } catch (DateTimeParseException | IllegalArgumentException ex) {
            throw new ApiException(ErrorCode.VALIDATION_FAILED,
                    "Use month=YYYY-MM and scope=me, team or org.");
        }
        return service.month(user, parsed, selected, departmentId);
    }
}
