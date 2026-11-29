package com.leavedesk.dashboard;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;

import com.leavedesk.attendance.record.domain.AttendanceSummary;
import com.leavedesk.attendance.record.domain.TeamSummary;
import com.leavedesk.attendance.record.service.AttendanceViews.TodayStatus;

/**
 * Response shapes of the dashboard API. Statuses, actions and roles are the stored codes (for example
 * {@code PENDING_MANAGER}); times are offset date-times in the organisation's zone.
 */
public final class DashboardViews {

    private DashboardViews() {
    }

    public record Holiday(LocalDate date, String name, String type) {
    }

    // Employee dashboard (REQ-DASH-01)

    public record EmployeeDashboard(TodayStatus today, MonthSummary month, List<MonthTrend> trend,
            List<Balance> balances, List<LeaveItem> recentRequests, List<Holiday> upcomingHolidays,
            List<Notification> notifications, int unreadNotifications, Pending pending) {
    }

    public record MonthSummary(String month, AttendanceSummary summary) {
    }

    /** @param daysAttended days the employee came in, including work on days off */
    public record MonthTrend(String month, int daysAttended, int late, long averageWorkedMinutes) {
    }

    /** @param available null for leave types that keep no balance (unpaid leave) */
    public record Balance(long leaveTypeId, String code, String name, String color, BigDecimal allocated,
            BigDecimal carried, BigDecimal adjusted, BigDecimal used, BigDecimal pending, BigDecimal available) {
    }

    public record LeaveItem(long id, String leaveType, String color, LocalDate startDate, LocalDate endDate,
            String session, BigDecimal days, String status, OffsetDateTime submittedAt) {
    }

    public record Notification(long id, String type, String title, String body, String link, boolean read,
            OffsetDateTime createdAt) {
    }

    public record Pending(int leaveRequests, int corrections) {
    }

    // Manager dashboard (REQ-DASH-02)

    public record ManagerDashboard(int teamSize, TeamSummary today, List<Away> onLeaveToday,
            List<Away> onLeaveThisWeek, PendingApprovals pendingApprovals, List<Overlap> overlaps,
            List<DailyAttendance> trend, List<Activity> recentActivity) {
    }

    /** A team member's approved or pending leave. */
    public record Away(long requestId, long employeeId, String name, String leaveType, String status,
            LocalDate startDate, LocalDate endDate, String session) {
    }

    public record PendingApprovals(int count, List<PendingApproval> items) {
    }

    public record PendingApproval(long id, long employeeId, String employeeName, String leaveType,
            LocalDate startDate, LocalDate endDate, String session, BigDecimal days, OffsetDateTime submittedAt) {
    }

    /**
     * Consecutive dates on which two or more team members are away.
     *
     * @param peak the largest number of members away on one of those dates
     */
    public record Overlap(LocalDate from, LocalDate to, int peak, List<Away> members) {
    }

    /** @param rate attended ÷ (attended + absent) as a percentage; null when nobody was expected */
    public record DailyAttendance(LocalDate date, int attended, int absent, int onLeave, BigDecimal rate) {
    }

    public record Activity(long requestId, String employeeName, String leaveType, String action, String toStatus,
            String remarks, OffsetDateTime createdAt) {
    }

    // HR dashboard (REQ-DASH-03)

    public record HrDashboard(int activeEmployees, TeamSummary today, int pendingHrApprovals,
            int pendingCorrections, Exceptions exceptions, List<DepartmentToday> departments,
            List<TypeUsage> leaveByType, List<StatusCount> leaveByStatus, List<Workforce> workforce,
            List<Holiday> upcomingHolidays) {
    }

    /**
     * @param missingCheckoutsThisWeek days this week (Monday to yesterday) left without a check-out
     * @param openMissingCheckouts every past day of an active employee still without a check-out
     */
    public record Exceptions(int lateToday, int lateThisWeek, int missingCheckoutsThisWeek,
            int openMissingCheckouts) {
    }

    public record DepartmentToday(long departmentId, String name, int headcount, TeamSummary today) {
    }

    public record TypeUsage(long leaveTypeId, String code, String name, String color, BigDecimal approvedDays) {
    }

    public record StatusCount(String status, int requests) {
    }

    /** @param headcount employees on the last day of the month (today for the current month) */
    public record Workforce(String month, int headcount, int joiners, int leavers) {
    }

    // Administrator dashboard (REQ-DASH-04)

    public record AdminDashboard(Accounts accounts, List<RoleCount> usersByRole, Departments departments,
            List<AuditItem> recentActivity, SignIns signIns, int employeesWithoutManager) {
    }

    public record Accounts(int active, int inactive) {
    }

    public record RoleCount(String role, String name, int users) {
    }

    public record Departments(int total, int withoutHead, List<DepartmentItem> items) {
    }

    /** @param head the department head, or null */
    public record DepartmentItem(long id, String code, String name, int headcount, Ref head) {
    }

    public record Ref(long id, String name) {
    }

    public record AuditItem(long id, String category, String action, String actor, String summary,
            OffsetDateTime createdAt) {
    }

    /** Sign-ins and failed attempts in the last seven days. */
    public record SignIns(int successful, int failed) {
    }
}
