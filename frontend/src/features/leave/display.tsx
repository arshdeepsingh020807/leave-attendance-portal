import { StatusBadge, type Status } from '@/components/ui/Badge';
import { orgToday } from '@/lib/time';
import { cn } from '@/lib/utils';
import type { LeaveItem, LeaveSession, LeaveStatus } from './api';

const LOCALE = 'en-IN';

const STATUSES: Record<LeaveStatus, { badge: Status; label: string }> = {
  PENDING_MANAGER: { badge: 'PENDING', label: 'Awaiting manager' },
  PENDING_HR: { badge: 'PENDING', label: 'Awaiting HR' },
  APPROVED: { badge: 'APPROVED', label: 'Approved' },
  REJECTED_BY_MANAGER: { badge: 'REJECTED', label: 'Rejected by manager' },
  REJECTED_BY_HR: { badge: 'REJECTED', label: 'Rejected by HR' },
  CANCELLED: { badge: 'CANCELLED', label: 'Cancelled' },
};

export const statusLabel = (status: LeaveStatus) => STATUSES[status].label;

export function LeaveStatusBadge({ status, className }: { status: LeaveStatus; className?: string }) {
  return <StatusBadge status={STATUSES[status].badge} label={STATUSES[status].label} className={className} />;
}

export const SESSION_LABELS: Record<LeaveSession, string> = {
  FULL_DAY: 'Full day',
  FIRST_HALF: 'First half (morning)',
  SECOND_HALF: 'Second half (afternoon)',
};

/** The leave type's own colour as a small swatch; the type name always appears beside it. */
export function TypeDot({ color, className }: { color: string; className?: string }) {
  return (
    <span
      aria-hidden="true"
      style={{ backgroundColor: color }}
      className={cn('inline-block size-2.5 shrink-0 rounded-full ring-1 ring-text/15', className)}
    />
  );
}

export function TypeName({ type, className }: { type: { name: string; color: string }; className?: string }) {
  return (
    <span className={cn('inline-flex min-w-0 items-center gap-2', className)}>
      <TypeDot color={type.color} />
      <span className="truncate">{type.name}</span>
    </span>
  );
}

const number = new Intl.NumberFormat(LOCALE, { maximumFractionDigits: 2 });

export const formatNumber = (value: number) => number.format(value);

export function formatDays(value: number): string {
  return `${number.format(value)} ${Math.abs(value) === 1 ? 'day' : 'days'}`;
}

function parts(iso: string): [number, number, number] {
  const [year = 1970, month = 1, day = 1] = iso.split('-').map(Number);
  return [year, month, day];
}

/** A local Date for an ISO date, so formatting never shifts it through the browser time zone. */
export function toDate(iso: string): Date {
  const [year, month, day] = parts(iso);
  return new Date(year, month - 1, day);
}

function toIso(date: Date): string {
  const pad = (value: number) => String(value).padStart(2, '0');
  return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())}`;
}

/** Today in the organisation's time zone (see lib/time). */
export const todayIso = orgToday;

export function addDays(iso: string, days: number): string {
  const date = toDate(iso);
  date.setDate(date.getDate() + days);
  return toIso(date);
}

const dayMonth = new Intl.DateTimeFormat(LOCALE, { day: 'numeric', month: 'short' });
const full = new Intl.DateTimeFormat(LOCALE, { day: 'numeric', month: 'short', year: 'numeric' });
const weekdayFormat = new Intl.DateTimeFormat(LOCALE, { weekday: 'short', day: 'numeric', month: 'short' });

/** "4 Dec 2026", "4–6 Dec 2026", "28 Nov – 2 Dec 2026" or "30 Dec 2026 – 2 Jan 2027". */
export function formatRange(start: string, end: string): string {
  if (start === end) return full.format(toDate(start));
  const [startYear, startMonth, startDay] = parts(start);
  const [endYear, endMonth] = parts(end);
  if (startYear !== endYear) return `${full.format(toDate(start))} – ${full.format(toDate(end))}`;
  if (startMonth !== endMonth) return `${dayMonth.format(toDate(start))} – ${full.format(toDate(end))}`;
  return `${startDay}–${full.format(toDate(end))}`;
}

/** "Sat, 6 Dec". */
export const formatWeekday = (iso: string) => weekdayFormat.format(toDate(iso));

/** Mirrors LeaveRequest.cancellableOn: pending requests, or approved leave that has not started. */
export function canCancel(item: Pick<LeaveItem, 'status' | 'startDate'>, today = todayIso()): boolean {
  return item.status === 'PENDING_MANAGER' || item.status === 'PENDING_HR' || (item.status === 'APPROVED' && item.startDate > today);
}
