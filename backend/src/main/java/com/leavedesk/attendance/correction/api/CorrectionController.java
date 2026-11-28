package com.leavedesk.attendance.correction.api;

import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.leavedesk.attendance.correction.api.CorrectionRequests.Approve;
import com.leavedesk.attendance.correction.api.CorrectionRequests.Reject;
import com.leavedesk.attendance.correction.api.CorrectionRequests.Submit;
import com.leavedesk.attendance.correction.domain.CorrectionStatus;
import com.leavedesk.attendance.correction.service.CorrectionService;
import com.leavedesk.attendance.correction.service.CorrectionView;
import com.leavedesk.common.security.AuthenticatedUser;
import com.leavedesk.common.web.PageQuery;
import com.leavedesk.common.web.PageResponse;

import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/attendance-corrections")
public class CorrectionController {

    private final CorrectionService corrections;

    public CorrectionController(CorrectionService corrections) {
        this.corrections = corrections;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('SELF_SERVICE')")
    public CorrectionView submit(@AuthenticationPrincipal AuthenticatedUser user,
            @Valid @RequestBody Submit request) {
        return corrections.submit(user, request.workDate(), request.checkIn(), request.checkOut(),
                request.reason().strip());
    }

    @GetMapping("/mine")
    @PreAuthorize("hasAuthority('SELF_SERVICE')")
    public PageResponse<CorrectionView> mine(@AuthenticationPrincipal AuthenticatedUser user, PageQuery page) {
        return corrections.mine(user, page);
    }

    @GetMapping("/queue")
    @PreAuthorize("hasAuthority('ATTENDANCE_MANAGE')")
    public PageResponse<CorrectionView> queue(@AuthenticationPrincipal AuthenticatedUser user,
            @RequestParam(defaultValue = "PENDING") CorrectionStatus status, PageQuery page) {
        return corrections.queue(user, status, page);
    }

    @PostMapping("/{id}/approve")
    @PreAuthorize("hasAuthority('ATTENDANCE_MANAGE')")
    public CorrectionView approve(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable long id,
            @Valid @RequestBody Approve request) {
        String remarks = request.remarks() == null || request.remarks().isBlank() ? null : request.remarks().strip();
        return corrections.approve(user, id, remarks, request.version());
    }

    @PostMapping("/{id}/reject")
    @PreAuthorize("hasAuthority('ATTENDANCE_MANAGE')")
    public CorrectionView reject(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable long id,
            @Valid @RequestBody Reject request) {
        return corrections.reject(user, id, request.remarks().strip(), request.version());
    }

    @PostMapping("/{id}/cancel")
    @PreAuthorize("hasAuthority('SELF_SERVICE')")
    public CorrectionView cancel(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable long id) {
        return corrections.cancel(user, id);
    }
}
