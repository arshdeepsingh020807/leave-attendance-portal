package com.leavedesk.attendance.record.api;

import java.time.LocalDate;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.leavedesk.attendance.record.api.AttendanceRequests.CreateRecord;
import com.leavedesk.attendance.record.api.AttendanceRequests.UpdateRecord;
import com.leavedesk.attendance.record.domain.DayStatus;
import com.leavedesk.attendance.record.service.AttendanceAdminService;
import com.leavedesk.attendance.record.service.AttendanceAdminService.Filter;
import com.leavedesk.attendance.record.service.AttendanceViews.AttendanceRow;
import com.leavedesk.common.security.AuthenticatedUser;
import com.leavedesk.common.web.PageQuery;
import com.leavedesk.common.web.PageResponse;

import jakarta.validation.Valid;

/** The HR attendance register. HR cannot add or edit their own attendance. */
@RestController
@RequestMapping("/api/attendance")
@PreAuthorize("hasAuthority('ATTENDANCE_MANAGE')")
public class AttendanceAdminController {

    private final AttendanceAdminService admin;

    public AttendanceAdminController(AttendanceAdminService admin) {
        this.admin = admin;
    }

    @GetMapping
    public PageResponse<AttendanceRow> search(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) Long employeeId, @RequestParam(required = false) Long departmentId,
            @RequestParam(required = false) DayStatus status, @RequestParam(required = false) Boolean late,
            PageQuery page) {
        return admin.search(new Filter(from, to, employeeId, departmentId, status, late), page);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public AttendanceRow create(@AuthenticationPrincipal AuthenticatedUser user,
            @Valid @RequestBody CreateRecord request) {
        return admin.create(user, request.employeeId(), request.workDate(), request.checkIn(), request.checkOut(),
                request.reason().strip());
    }

    @PutMapping("/{id}")
    public AttendanceRow update(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable long id,
            @Valid @RequestBody UpdateRecord request) {
        return admin.update(user, id, request.checkIn(), request.checkOut(), request.reason().strip(),
                request.version());
    }
}
