package com.leavedesk.leave.request;

import java.time.LocalDate;
import java.util.Locale;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.leavedesk.common.error.ApiException;
import com.leavedesk.common.error.ErrorCode;
import com.leavedesk.common.security.AuthenticatedUser;
import com.leavedesk.common.web.PageQuery;
import com.leavedesk.common.web.PageResponse;
import com.leavedesk.leave.request.LeaveRequestDtos.Detail;
import com.leavedesk.leave.request.LeaveRequestDtos.Item;
import com.leavedesk.leave.request.LeaveRequestDtos.QuoteRequest;
import com.leavedesk.leave.request.LeaveRequestDtos.QuoteResponse;
import com.leavedesk.leave.request.LeaveRequestQueryService.Filter;
import com.leavedesk.leave.request.LeaveRequestQueryService.Scope;
import com.leavedesk.leave.request.domain.LeaveStatus;

import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/leave-requests")
class LeaveRequestController {

    private final LeaveRequestQueryService queries;
    private final LeaveQuoteService quotes;

    LeaveRequestController(LeaveRequestQueryService queries, LeaveQuoteService quotes) {
        this.queries = queries;
        this.quotes = quotes;
    }

    @GetMapping
    PageResponse<Item> list(@AuthenticationPrincipal AuthenticatedUser user,
            @RequestParam(defaultValue = "mine") String scope, @RequestParam(required = false) LeaveStatus status,
            @RequestParam(required = false) LocalDate from, @RequestParam(required = false) LocalDate to,
            @RequestParam(required = false) Long employeeId, @RequestParam(required = false) Long leaveTypeId,
            PageQuery page) {
        return queries.list(user, new Filter(scope(scope), status, from, to, employeeId, leaveTypeId), page);
    }

    @GetMapping("/{id}")
    Detail detail(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable long id) {
        return queries.detail(user, id);
    }

    /** Prices a prospective request; business-rule problems are returned in the body, not as errors. */
    @PostMapping("/quote")
    QuoteResponse quote(@AuthenticationPrincipal AuthenticatedUser user, @Valid @RequestBody QuoteRequest body) {
        return quotes.quote(user.employeeId(), body);
    }

    private static Scope scope(String value) {
        try {
            return Scope.valueOf(value.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            throw new ApiException(ErrorCode.VALIDATION_FAILED, "Scope must be mine, team or all.");
        }
    }
}
