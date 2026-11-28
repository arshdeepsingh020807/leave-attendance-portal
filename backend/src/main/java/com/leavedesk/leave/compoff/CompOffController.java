package com.leavedesk.leave.compoff;

import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.leavedesk.common.security.AuthenticatedUser;
import com.leavedesk.common.web.PageQuery;
import com.leavedesk.common.web.PageResponse;
import com.leavedesk.leave.compoff.CompOffDtos.CompOffResponse;
import com.leavedesk.leave.compoff.CompOffDtos.ReviewRequest;
import com.leavedesk.leave.compoff.CompOffDtos.SubmitRequest;

import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/comp-off")
class CompOffController {

    private final CompOffService service;

    CompOffController(CompOffService service) {
        this.service = service;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    CompOffResponse submit(@AuthenticationPrincipal AuthenticatedUser user, @Valid @RequestBody SubmitRequest body) {
        return service.submit(user, body);
    }

    @GetMapping("/mine")
    PageResponse<CompOffResponse> mine(@AuthenticationPrincipal AuthenticatedUser user, PageQuery page) {
        return service.mine(user, page);
    }

    @GetMapping("/queue")
    @PreAuthorize("hasAuthority('ATTENDANCE_MANAGE')")
    PageResponse<CompOffResponse> queue(@AuthenticationPrincipal AuthenticatedUser user, PageQuery page) {
        return service.queue(user, page);
    }

    @PostMapping("/{id}/approve")
    @PreAuthorize("hasAuthority('ATTENDANCE_MANAGE')")
    CompOffResponse approve(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable long id,
            @Valid @RequestBody ReviewRequest body) {
        return service.approve(user, id, body.version(), body.remarks());
    }

    @PostMapping("/{id}/reject")
    @PreAuthorize("hasAuthority('ATTENDANCE_MANAGE')")
    CompOffResponse reject(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable long id,
            @Valid @RequestBody ReviewRequest body) {
        return service.reject(user, id, body.version(), body.remarks());
    }

    @PostMapping("/{id}/cancel")
    CompOffResponse cancel(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable long id,
            @Valid @RequestBody ReviewRequest body) {
        return service.cancel(user, id, body.version());
    }
}
