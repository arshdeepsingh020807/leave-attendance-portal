import { keepPreviousData, useQuery } from '@tanstack/react-query';
import { useSyncExternalStore } from 'react';
import { api } from '@/lib/api';
import { queryKeys } from '@/lib/query';
import type { LeaveSession, LeaveStatus } from '@/features/leave/api';

export type CalendarScope = 'me' | 'team' | 'org';
type DayKind = 'WORKING' | 'WEEKEND' | 'HOLIDAY';

export interface CalendarLeave {
  requestId: number;
  employee: { id: number; name: string };
  leaveType: { code: string; name: string; color: string };
  status: LeaveStatus;
  session: LeaveSession;
}

export interface CalendarDay {
  date: string;
  kind: DayKind;
  holiday: { name: string; type: 'PUBLIC' | 'ORGANIZATIONAL' } | null;
  /** The viewer's own attendance; only filled for scope=me. Status is null while the day is still open. */
  attendance: { status: 'PRESENT' | 'HALF_DAY' | 'SHORT_DAY' | 'WORKED_HOLIDAY' | null; checkIn: string; checkOut: string | null } | null;
  leaves: CalendarLeave[];
}

interface CalendarMonth {
  month: string;
  days: CalendarDay[];
}

interface Lookups {
  departments: { id: number; name: string; code: string }[];
}

export function useCalendarMonth(month: string, scope: CalendarScope, departmentId: number | undefined) {
  return useQuery({
    queryKey: queryKeys.calendar.month({ month, scope, departmentId }),
    queryFn: ({ signal }) => api.get<CalendarMonth>('/api/calendar', { month, scope, departmentId }, signal),
    placeholderData: keepPreviousData,
  });
}

export function useDepartments(enabled: boolean) {
  return useQuery({
    queryKey: queryKeys.lookups,
    queryFn: () => api.get<Lookups>('/api/lookups'),
    select: (data) => data.departments,
    enabled,
    staleTime: 5 * 60_000,
  });
}

/** Phones get the agenda list; the month grid needs at least 640 px. */
export const MOBILE_QUERY = '(max-width: 639px)';

export function useMediaQuery(query: string): boolean {
  return useSyncExternalStore(
    (onChange) => {
      const list = window.matchMedia(query);
      list.addEventListener('change', onChange);
      return () => list.removeEventListener('change', onChange);
    },
    () => window.matchMedia(query).matches,
  );
}
