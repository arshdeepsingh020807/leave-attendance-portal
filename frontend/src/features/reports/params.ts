import { hasPermission, type MeResponse } from '@/auth/types';
import type { ReportFilter, ReportInfo, ReportParams } from './api';

/** Whose data the caller's reports cover, mirroring com.leavedesk.report.ReportAccess. */
export type Scope = 'organisation' | 'team' | 'self';

export function scopeOf(user: MeResponse): Scope {
  if (hasPermission(user, 'REPORT_ORG')) return 'organisation';
  if (hasPermission(user, 'REPORT_TEAM')) return 'team';
  return 'self';
}

/** The filters worth showing: a self-service user only ever sees their own data, so people filters are hidden. */
export function visibleFilters(report: ReportInfo, scope: Scope): ReportFilter[] {
  return report.filters.filter((filter) => scope !== 'self' || (filter !== 'EMPLOYEE' && filter !== 'DEPARTMENT'));
}

const FILTER_KEYS: Record<ReportFilter, readonly string[]> = {
  PERIOD: ['month', 'from', 'to'],
  YEAR: ['year'],
  EMPLOYEE: ['employeeId'],
  DEPARTMENT: ['departmentId'],
  LEAVE_TYPE: ['leaveTypeId'],
  STATUS: ['status'],
};

export const PAGE_SIZES = [25, 50, 100, 200] as const;
const DEFAULT_SIZE = 50;
/** Longest custom range the server accepts, counting both end dates. */
const MAX_RANGE_DAYS = 366;

/** The report filters from the page URL, limited to those the report accepts. Used for preview and downloads alike. */
export function filterParams(search: URLSearchParams, filters: readonly ReportFilter[]): ReportParams {
  const params: ReportParams = {};
  for (const filter of filters) {
    for (const key of FILTER_KEYS[filter]) {
      const value = search.get(key);
      if (value) params[key] = value;
    }
  }
  // A month and a custom range are alternatives; a complete range wins.
  if (params.from && params.to) delete params.month;
  else {
    delete params.from;
    delete params.to;
  }
  return params;
}

export function pageParams(search: URLSearchParams): { page: number; size: number } {
  const page = Number(search.get('page'));
  const size = Number(search.get('size'));
  return {
    page: Number.isInteger(page) && page > 0 ? page : 0,
    size: (PAGE_SIZES as readonly number[]).includes(size) ? size : DEFAULT_SIZE,
  };
}

function toDay(iso: string): number {
  const [year, month, day] = iso.split('-').map(Number);
  return Date.UTC(year ?? 1970, (month ?? 1) - 1, day ?? 1) / 86_400_000;
}

/** Why a custom range would be refused, or null when it is valid. */
export function rangeError(from: string, to: string): string | null {
  if (!from || !to) return 'Choose both a start date and an end date.';
  if (to < from) return 'The end date must be on or after the start date.';
  if (toDay(to) - toDay(from) + 1 > MAX_RANGE_DAYS) return `Choose a range of at most ${MAX_RANGE_DAYS} days.`;
  return null;
}

/** "2026-11" for a date in the device's calendar. */
export function yearMonthOf(date: Date): string {
  return `${date.getFullYear()}-${String(date.getMonth() + 1).padStart(2, '0')}`;
}
