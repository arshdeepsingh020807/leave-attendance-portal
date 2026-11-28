package com.leavedesk.attendance.record.api;

import java.time.LocalDate;
import java.time.YearMonth;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.leavedesk.attendance.record.service.AttendanceHistoryService;
import com.leavedesk.attendance.record.service.AttendanceService;
import com.leavedesk.attendance.record.service.AttendanceViews.AttendanceMonth;
import com.leavedesk.attendance.record.service.AttendanceViews.RecordView;
import com.leavedesk.attendance.record.service.AttendanceViews.TeamAttendance;
import com.leavedesk.attendance.record.service.AttendanceViews.TodayStatus;
import com.leavedesk.attendance.record.service.TeamAttendanceService;
import com.leavedesk.common.security.AccessPolicy;
import com.leavedesk.common.security.AuthenticatedUser;
import com.leavedesk.common.time.OrgTime;

/** Self-service attendance, monthly history and the team view. */
@RestController
@RequestMapping("/api/attendance")
public class AttendanceController {

    private final AttendanceService attendance;
    private final AttendanceHistoryService history;
    private final TeamAttendanceService team;
    private final AccessPolicy access;
    private final OrgTime time;

    public AttendanceController(AttendanceService attendance, AttendanceHistoryService history,
            TeamAttendanceService team, AccessPolicy access, OrgTime time) {
        this.attendance = attendance;
        this.history = history;
        this.team = team;
        this.access = access;
        this.time = time;
    }

    @PostMapping("/check-in")
    @PreAuthorize("hasAuthority('SELF_SERVICE')")
    public RecordView checkIn(@AuthenticationPrincipal AuthenticatedUser user) {
        return attendance.checkIn(user.employeeId());
    }

    @PostMapping("/check-out")
    @PreAuthorize("hasAuthority('SELF_SERVICE')")
    public RecordView checkOut(@AuthenticationPrincipal AuthenticatedUser user) {
        return attendance.checkOut(user.employeeId());
    }

    @GetMapping("/me/today")
    @PreAuthorize("hasAuthority('SELF_SERVICE')")
    public TodayStatus today(@AuthenticationPrincipal AuthenticatedUser user) {
        return attendance.today(user.employeeId());
    }

    @GetMapping("/me")
    @PreAuthorize("hasAuthority('SELF_SERVICE')")
    public AttendanceMonth myMonth(@AuthenticationPrincipal AuthenticatedUser user,
            @RequestParam(required = false) YearMonth month) {
        return history.month(user.employeeId(), monthOrCurrent(month));
    }

    @GetMapping("/employees/{employeeId}")
    public AttendanceMonth employeeMonth(@AuthenticationPrincipal AuthenticatedUser user,
            @PathVariable long employeeId, @RequestParam(required = false) YearMonth month) {
        access.requireViewAttendanceOf(user, employeeId);
        return history.month(employeeId, monthOrCurrent(month));
    }

    @GetMapping("/team")
    @PreAuthorize("hasAnyAuthority('TEAM_VIEW', 'ATTENDANCE_MANAGE')")
    public TeamAttendance team(@AuthenticationPrincipal AuthenticatedUser user,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @RequestParam(required = false) Long departmentId) {
        return team.team(user, date, departmentId);
    }

    private YearMonth monthOrCurrent(YearMonth month) {
        return month == null ? YearMonth.from(time.today()) : month;
    }
}
