import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { api } from '@/lib/api';
import { queryKeys } from '@/lib/query';

/** Mirrors com.leavedesk.dashboard.DashboardViews and the attendance views it embeds. */

export type DayStatus =
  | 'PRESENT'
  | 'HALF_DAY'
  | 'SHORT_DAY'
  | 'WORKED_HOLIDAY'
  | 'MISSING_CHECKOUT'
  | 'IN_PROGRESS'
  | 'ABSENT'
  | 'ON_LEAVE'
  | 'HALF_DAY_LEAVE'
  | 'HOLIDAY'
  | 'WEEKEND'
  | 'NOT_CHECKED_IN'
  | 'UPCOMING'
  | 'NOT_JOINED';

export interface TodayStatus {
  workDate: string;
  dayKind: 'WORKING' | 'WEEKEND' | 'HOLIDAY';
  holiday: { name: string } | null;
  leave: { type: string; session: 'FULL_DAY' | 'FIRST_HALF' | 'SECOND_HALF' } | null;
  record: {
    checkIn: string;
    checkOut: string | null;
    workedMinutes: number | null;
    status: DayStatus;
    late: boolean;
    earlyDeparture: boolean;
  } | null;
  schedule: { startTime: string; endTime: string; graceMinutes: number };
  canCheckIn: boolean;
  canCheckOut: boolean;
  serverTime: string;
}

interface AttendanceSummary {
  workingDays: number;
  present: number;
  halfDays: number;
  shortDays: number;
  workedHolidays: number;
  absent: number;
  leaveDays: number;
  late: number;
  earlyDepartures: number;
  missingCheckouts: number;
  workedMinutes: number;
  averageMinutesPerDay: number;
}

export interface TeamSummary {
  present: number;
  onLeave: number;
  absent: number;
  notCheckedIn: number;
  late: number;
}

export interface Holiday {
  date: string;
  name: string;
  type: string;
}

export interface Balance {
  leaveTypeId: number;
  code: string;
  name: string;
  color: string;
  allocated: number;
  carried: number;
  adjusted: number;
  used: number;
  pending: number;
  /** Null for leave types without a balance (unpaid leave). */
  available: number | null;
}

export interface LeaveItem {
  id: number;
  leaveType: string;
  color: string;
  startDate: string;
  endDate: string;
  session: string | null;
  days: number;
  status: string;
  submittedAt: string;
}

interface DashboardNotification {
  id: number;
  type: string;
  title: string;
  body: string;
  link: string | null;
  read: boolean;
  createdAt: string;
}

export interface EmployeeDashboard {
  today: TodayStatus;
  month: { month: string; summary: AttendanceSummary };
  trend: { month: string; daysAttended: number; late: number; averageWorkedMinutes: number }[];
  balances: Balance[];
  recentRequests: LeaveItem[];
  upcomingHolidays: Holiday[];
  notifications: DashboardNotification[];
  unreadNotifications: number;
  pending: { leaveRequests: number; corrections: number };
}

export interface Away {
  requestId: number;
  employeeId: number;
  name: string;
  leaveType: string;
  status: string;
  startDate: string;
  endDate: string;
  session: string | null;
}

interface PendingApproval {
  id: number;
  employeeId: number;
  employeeName: string;
  leaveType: string;
  startDate: string;
  endDate: string;
  session: string | null;
  days: number;
  submittedAt: string;
}

interface DailyAttendance {
  date: string;
  attended: number;
  absent: number;
  onLeave: number;
  /** Percentage; null when nobody was expected at work. */
  rate: number | null;
}

export interface ManagerDashboard {
  teamSize: number;
  today: TeamSummary;
  onLeaveToday: Away[];
  onLeaveThisWeek: Away[];
  pendingApprovals: { count: number; items: PendingApproval[] };
  overlaps: { from: string; to: string; peak: number; members: Away[] }[];
  trend: DailyAttendance[];
  recentActivity: {
    requestId: number;
    employeeName: string;
    leaveType: string;
    action: string;
    toStatus: string;
    remarks: string | null;
    createdAt: string;
  }[];
}

export interface HrDashboard {
  activeEmployees: number;
  today: TeamSummary;
  pendingHrApprovals: number;
  pendingCorrections: number;
  exceptions: { lateToday: number; lateThisWeek: number; missingCheckoutsThisWeek: number; openMissingCheckouts: number };
  departments: { departmentId: number; name: string; headcount: number; today: TeamSummary }[];
  leaveByType: { leaveTypeId: number; code: string; name: string; color: string; approvedDays: number }[];
  leaveByStatus: { status: string; requests: number }[];
  workforce: { month: string; headcount: number; joiners: number; leavers: number }[];
  upcomingHolidays: Holiday[];
}

export interface AdminDashboard {
  accounts: { active: number; inactive: number };
  usersByRole: { role: string; name: string; users: number }[];
  departments: {
    total: number;
    withoutHead: number;
    items: { id: number; code: string; name: string; headcount: number; head: { id: number; name: string } | null }[];
  };
  recentActivity: { id: number; category: string; action: string; actor: string; summary: string; createdAt: string }[];
  signIns: { successful: number; failed: number };
  employeesWithoutManager: number;
}

interface Dashboards {
  employee: EmployeeDashboard;
  manager: ManagerDashboard;
  hr: HrDashboard;
  admin: AdminDashboard;
}

export function useDashboard<K extends keyof Dashboards>(view: K, enabled = true) {
  return useQuery({
    enabled,
    queryKey: queryKeys.dashboard.view(view),
    queryFn: ({ signal }) => api.get<Dashboards[K]>(`/api/dashboard/${view}`, undefined, signal),
  });
}

/** Check-in or check-out; the dashboard reloads afterwards so the server's record is shown. */
export function useAttendanceAction() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: (action: 'check-in' | 'check-out') => api.post(`/api/attendance/${action}`),
    onSettled: () => queryClient.invalidateQueries({ queryKey: queryKeys.dashboard.all }),
  });
}
