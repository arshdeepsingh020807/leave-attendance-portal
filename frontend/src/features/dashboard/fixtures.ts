import type { AdminDashboard, EmployeeDashboard, HrDashboard, ManagerDashboard, TeamSummary } from './api';

/** Test payloads shaped like com.leavedesk.dashboard.DashboardViews. */

const summary = (present: number, onLeave: number, absent: number, notCheckedIn: number, late: number): TeamSummary => ({
  present,
  onLeave,
  absent,
  notCheckedIn,
  late,
});

export const employeeDashboard: EmployeeDashboard = {
  today: {
    workDate: '2026-11-27',
    dayKind: 'WORKING',
    holiday: null,
    leave: null,
    record: { checkIn: '2026-11-27T09:41:12+05:30', checkOut: null, workedMinutes: null, status: 'IN_PROGRESS', late: true, earlyDeparture: false },
    schedule: { startTime: '09:30', endTime: '18:30', graceMinutes: 15 },
    canCheckIn: false,
    canCheckOut: true,
    serverTime: '2026-11-27T13:22:05+05:30',
  },
  month: {
    month: '2026-11',
    summary: {
      workingDays: 20,
      present: 15,
      halfDays: 1,
      shortDays: 0,
      workedHolidays: 0,
      absent: 1,
      leaveDays: 2.5,
      late: 3,
      earlyDepartures: 1,
      missingCheckouts: 0,
      workedMinutes: 7410,
      averageMinutesPerDay: 494,
    },
  },
  trend: [
    { month: '2026-10', daysAttended: 19, late: 4, averageWorkedMinutes: 481 },
    { month: '2026-11', daysAttended: 16, late: 3, averageWorkedMinutes: 494 },
  ],
  balances: [
    { leaveTypeId: 1, code: 'CL', name: 'Casual leave', color: '#2563eb', allocated: 11, carried: 0, adjusted: 0, used: 4.5, pending: 1, available: 5.5 },
    { leaveTypeId: 5, code: 'UL', name: 'Unpaid leave', color: '#475569', allocated: 0, carried: 0, adjusted: 0, used: 2, pending: 0, available: null },
  ],
  recentRequests: [
    { id: 214, leaveType: 'Casual leave', color: '#2563eb', startDate: '2026-12-07', endDate: '2026-12-07', session: 'FULL_DAY', days: 1, status: 'PENDING_HR', submittedAt: '2026-11-24T10:05:00+05:30' },
    { id: 171, leaveType: 'Sick leave', color: '#e11d48', startDate: '2026-08-28', endDate: '2026-08-28', session: 'SECOND_HALF', days: 0.5, status: 'REJECTED_BY_MANAGER', submittedAt: '2026-08-20T16:45:00+05:30' },
  ],
  upcomingHolidays: [{ date: '2026-12-25', name: 'Christmas Day', type: 'PUBLIC' }],
  notifications: [
    { id: 91, type: 'LEAVE_MANAGER_APPROVED', title: 'Casual leave approved by your manager', body: 'It now awaits HR review.', link: '/leave/requests/214', read: false, createdAt: '2026-11-27T11:00:00+05:30' },
  ],
  unreadNotifications: 4,
  pending: { leaveRequests: 1, corrections: 2 },
};

const away = (requestId: number, name: string, startDate: string, endDate: string, status = 'APPROVED') => ({
  requestId,
  employeeId: requestId + 100,
  name,
  leaveType: 'Earned leave',
  status,
  startDate,
  endDate,
  session: 'FULL_DAY',
});

export const managerDashboard: ManagerDashboard = {
  teamSize: 9,
  today: summary(6, 2, 0, 1, 1),
  onLeaveToday: [away(205, 'Karthik Raghavan', '2026-11-25', '2026-11-28')],
  onLeaveThisWeek: [away(205, 'Karthik Raghavan', '2026-11-25', '2026-11-28'), away(203, 'Arjun Nair', '2026-11-24', '2026-11-24')],
  pendingApprovals: {
    count: 7,
    items: [
      { id: 211, employeeId: 23, employeeName: 'Meera Pillai', leaveType: 'Earned leave', startDate: '2026-12-21', endDate: '2026-12-31', session: 'FULL_DAY', days: 8, submittedAt: '2026-11-20T10:12:00+05:30' },
    ],
  },
  overlaps: [
    {
      from: '2026-12-23',
      to: '2026-12-24',
      peak: 3,
      members: [away(211, 'Meera Pillai', '2026-12-21', '2026-12-31', 'PENDING_MANAGER'), away(212, 'Vikram Singh', '2026-12-23', '2026-12-30')],
    },
  ],
  trend: [
    { date: '2026-11-21', attended: 0, absent: 0, onLeave: 0, rate: null },
    { date: '2026-11-26', attended: 8, absent: 0, onLeave: 1, rate: 100 },
    { date: '2026-11-27', attended: 6, absent: 1, onLeave: 2, rate: 85.7 },
  ],
  recentActivity: [
    { requestId: 207, employeeName: 'Rahul Deshpande', leaveType: 'Casual leave', action: 'REJECT', toStatus: 'REJECTED_BY_MANAGER', remarks: 'Release week.', createdAt: '2026-11-24T12:00:00+05:30' },
  ],
};

export const hrDashboard: HrDashboard = {
  activeEmployees: 148,
  today: summary(121, 11, 3, 13, 9),
  pendingHrApprovals: 6,
  pendingCorrections: 4,
  exceptions: { lateToday: 9, lateThisWeek: 31, missingCheckoutsThisWeek: 5, openMissingCheckouts: 8 },
  departments: [
    { departmentId: 3, name: 'Sales', headcount: 24, today: summary(17, 2, 1, 4, 2) },
    { departmentId: 5, name: 'Finance', headcount: 12, today: summary(11, 1, 0, 0, 0) },
  ],
  leaveByType: [
    { leaveTypeId: 1, code: 'CL', name: 'Casual leave', color: '#2563eb', approvedDays: 612.5 },
    { leaveTypeId: 3, code: 'EL', name: 'Earned leave', color: '#7c3aed', approvedDays: 934.5 },
    { leaveTypeId: 5, code: 'UL', name: 'Unpaid leave', color: '#475569', approvedDays: 1 },
  ],
  leaveByStatus: [
    { status: 'PENDING_HR', requests: 6 },
    { status: 'APPROVED', requests: 83 },
  ],
  workforce: [
    { month: '2026-10', headcount: 147, joiners: 2, leavers: 1 },
    { month: '2026-11', headcount: 148, joiners: 3, leavers: 2 },
  ],
  upcomingHolidays: [],
};

export const adminDashboard: AdminDashboard = {
  accounts: { active: 151, inactive: 9 },
  usersByRole: [
    { role: 'ADMIN', name: 'Administrator', users: 2 },
    { role: 'EMPLOYEE', name: 'Employee', users: 151 },
  ],
  departments: {
    total: 2,
    withoutHead: 1,
    items: [
      { id: 6, code: 'IT', name: 'IT Services', headcount: 16, head: null },
      { id: 1, code: 'PLAT', name: 'Platform Engineering', headcount: 42, head: { id: 12, name: 'Rohan Mehta' } },
    ],
  },
  recentActivity: [
    { id: 9001, category: 'USER', action: 'ROLES_CHANGED', actor: 'ananya.iyer@meridian.example', summary: 'Changed roles of divya.menon@meridian.example', createdAt: '2026-11-27T12:00:00+05:30' },
  ],
  signIns: { successful: 642, failed: 17 },
  employeesWithoutManager: 3,
};
