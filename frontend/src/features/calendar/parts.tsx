import type { CSSProperties } from 'react';
import { Hourglass } from 'lucide-react';
import { Link } from 'react-router';
import { cn } from '@/lib/utils';
import { SESSION_LABELS, statusLabel, toDate } from '@/features/leave/display';
import { leavePaths } from '@/features/leave/paths';
import type { CalendarDay, CalendarLeave, CalendarScope } from './api';

const longDate = new Intl.DateTimeFormat('en-IN', { weekday: 'long', day: 'numeric', month: 'long' });
const monthTitle = new Intl.DateTimeFormat('en-IN', { month: 'long', year: 'numeric' });

export const formatMonth = (month: string) => monthTitle.format(toDate(`${month}-01`));
export const formatLongDate = (iso: string) => longDate.format(toDate(iso)).replace(',', '');

export function shiftMonth(month: string, by: number): string {
  const date = toDate(`${month}-01`);
  date.setMonth(date.getMonth() + by);
  return `${date.getFullYear()}-${String(date.getMonth() + 1).padStart(2, '0')}`;
}

export function shiftDate(iso: string, by: number): string {
  const date = toDate(iso);
  date.setDate(date.getDate() + by);
  return `${date.getFullYear()}-${String(date.getMonth() + 1).padStart(2, '0')}-${String(date.getDate()).padStart(2, '0')}`;
}

/** Monday-first weekday index, 0–6. */
export const weekdayIndex = (iso: string) => (toDate(iso).getDay() + 6) % 7;

const isPending = (leave: CalendarLeave) => leave.status !== 'APPROVED';

const ATTENDANCE_LABELS = {
  PRESENT: 'Present',
  HALF_DAY: 'Half day',
  SHORT_DAY: 'Short day',
  WORKED_HOLIDAY: 'Worked',
  OPEN: 'Checked in',
} as const;

export function attendanceLabel(day: CalendarDay): string | null {
  if (!day.attendance) return null;
  return ATTENDANCE_LABELS[day.attendance.status ?? 'OPEN'];
}

/** Approved leave is a solid tint; pending leave is hatched with a dashed edge and an hourglass, so it never relies on colour. */
function chipStyle(leave: CalendarLeave): CSSProperties {
  const color = leave.leaveType.color;
  return isPending(leave)
    ? {
        borderColor: color,
        backgroundImage: `repeating-linear-gradient(135deg, color-mix(in srgb, ${color} 22%, transparent) 0 3px, transparent 3px 7px)`,
      }
    : { borderColor: color, backgroundColor: `color-mix(in srgb, ${color} 16%, var(--surface))` };
}

function leaveLabel(leave: CalendarLeave, scope: CalendarScope): string {
  const who = scope === 'me' ? '' : `${leave.employee.name}, `;
  const part = leave.session === 'FULL_DAY' ? '' : `, ${SESSION_LABELS[leave.session].toLowerCase()}`;
  return `${who}${leave.leaveType.name}${part}, ${statusLabel(leave.status).toLowerCase()}`;
}

interface LeaveChipProps {
  leave: CalendarLeave;
  scope: CalendarScope;
  /** Grid chips are reached by mouse only; keyboard users open the day's details instead. */
  mouseOnly?: boolean;
  className?: string;
}

export function LeaveChip({ leave, scope, mouseOnly = false, className }: LeaveChipProps) {
  return (
    <Link
      to={leavePaths.request(leave.requestId)}
      tabIndex={mouseOnly ? -1 : undefined}
      aria-label={leaveLabel(leave, scope)}
      title={leaveLabel(leave, scope)}
      style={chipStyle(leave)}
      className={cn(
        'flex h-5 min-w-0 items-center gap-1 rounded-sm border-l-[3px] px-1.5 text-xs font-medium text-text hover:brightness-95',
        isPending(leave) && 'border border-l-[3px] border-dashed',
        className,
      )}
    >
      {isPending(leave) && <Hourglass aria-hidden="true" className="size-3 shrink-0 text-text-muted" />}
      <span className="truncate">{scope === 'me' ? leave.leaveType.name : leave.employee.name}</span>
    </Link>
  );
}
