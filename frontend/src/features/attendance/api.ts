import { keepPreviousData, useQuery } from '@tanstack/react-query';
import { api, type PageResponse } from '@/lib/api';
import { queryKeys } from '@/lib/query';

/** Mirrors com.leavedesk.attendance.record.domain.DayStatus. */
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

type DayKind = 'WORKING' | 'WEEKEND' | 'HOLIDAY';
type LeaveSession = 'FULL_DAY' | 'FIRST_HALF' | 'SECOND_HALF';
export type AttendanceSource = 'SELF' | 'CORRECTION' | 'HR';

interface ApprovedLeave {
  type: string;
  session: LeaveSession;
}

export interface AttendanceDay {
  date: string;
  kind: DayKind;
  status: DayStatus;
  /** Offset date-times in the organisation's time zone, for example 2026-11-23T09:40:00+05:30. */
  checkIn: string | null;
  checkOut: string | null;
  workedMinutes: number | null;
  late: boolean;
  earlyDeparture: boolean;
  leave: ApprovedLeave | null;
  holiday: string | null;
}

export interface AttendanceSummary {
  workingDays: number;
  present: number;
  halfDays: number;
  shortDays: number;
  workedHolidays: number;
  absent: number;
  /** Decimal: half-day leave counts 0.5. */
  leaveDays: number;
  late: number;
  earlyDepartures: number;
  missingCheckouts: number;
  workedMinutes: number;
  averageMinutesPerDay: number;
}

export interface AttendanceMonth {
  month: string;
  employee: { id: number; name: string };
  days: AttendanceDay[];
  summary: AttendanceSummary;
}

export interface TodayStatus {
  workDate: string;
  dayKind: DayKind;
  holiday: { name: string } | null;
  leave: ApprovedLeave | null;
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

interface EmployeeBrief {
  id: number;
  name: string;
  employeeCode: string;
  department: string;
}

export interface AttendanceRow {
  id: number;
  employee: EmployeeBrief;
  workDate: string;
  checkIn: string;
  checkOut: string | null;
  workedMinutes: number | null;
  status: DayStatus;
  late: boolean;
  earlyDeparture: boolean;
  source: AttendanceSource;
  version: number;
}

export interface TeamMember {
  employee: { id: number; name: string; employeeCode: string; designation: string };
  status: DayStatus;
  checkIn: string | null;
  checkOut: string | null;
  workedMinutes: number | null;
  late: boolean;
  leave: ApprovedLeave | null;
}

export interface TeamAttendance {
  date: string;
  members: TeamMember[];
  summary: { present: number; onLeave: number; absent: number; notCheckedIn: number; late: number };
}

export type CorrectionStatus = 'PENDING' | 'APPROVED' | 'REJECTED' | 'CANCELLED';

export interface Correction {
  id: number;
  employee: EmployeeBrief;
  workDate: string;
  /** Wall-clock "HH:mm" in the organisation's time zone. */
  checkIn: string;
  checkOut: string;
  reason: string;
  status: CorrectionStatus;
  reviewRemarks: string | null;
  reviewedAt: string | null;
  createdAt: string;
  version: number;
}

export function useToday() {
  return useQuery({
    queryKey: queryKeys.attendance.today,
    queryFn: ({ signal }) => api.get<TodayStatus>('/api/attendance/me/today', undefined, signal),
    refetchOnWindowFocus: 'always',
    staleTime: 0,
  });
}

/** One employee's month; `employeeId` omitted means the signed-in user. Without `month` the server picks the current one. */
export function useAttendanceMonth(month: string | undefined, employeeId?: number, enabled = true) {
  return useQuery({
    queryKey:
      employeeId === undefined
        ? queryKeys.attendance.myMonth(month)
        : queryKeys.attendance.employeeMonth(employeeId, month),
    queryFn: ({ signal }) =>
      api.get<AttendanceMonth>(
        employeeId === undefined ? '/api/attendance/me' : `/api/attendance/employees/${employeeId}`,
        { month },
        signal,
      ),
    placeholderData: keepPreviousData,
    enabled,
  });
}

export interface ListParams {
  page: number;
  size: number;
  sort?: string;
  [key: string]: string | number | boolean | undefined;
}

export function usePagedList<T>(key: readonly unknown[], path: string, params: ListParams, enabled = true) {
  return useQuery({
    queryKey: key,
    queryFn: ({ signal }) => api.get<PageResponse<T>>(path, params, signal),
    placeholderData: keepPreviousData,
    enabled,
  });
}
