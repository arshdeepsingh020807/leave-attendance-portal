import { useEffect, useRef, useState, type KeyboardEvent } from 'react';
import { CalendarPlus } from 'lucide-react';
import { Link } from 'react-router';
import { Popover, PopoverContent, PopoverTrigger } from '@/components/ui/Menu';
import { cn } from '@/lib/utils';
import { leavePaths } from '@/features/leave/paths';
import type { CalendarDay, CalendarScope } from './api';
import { addDays } from '@/features/leave/display';
import { attendanceLabel, attendanceOf, formatLongDate, LeaveChip, weekdayIndex } from './parts';

const WEEKDAYS = ['Monday', 'Tuesday', 'Wednesday', 'Thursday', 'Friday', 'Saturday', 'Sunday'];
const VISIBLE_CHIPS = 3;

function dayDescription(day: CalendarDay, today: string): string {
  const label = formatLongDate(day.date);
  const details: string[] = [];
  if (day.date === today) details.push('today');
  if (day.holiday) details.push(`${day.holiday.name} holiday`);
  else if (day.kind === 'WEEKEND') details.push('weekend');
  const attendance = attendanceLabel(day);
  if (attendance) details.push(attendance.toLowerCase());
  if (day.leaves.length > 0) details.push(`${day.leaves.length} on leave`);
  return details.length ? `${label}: ${details.join(', ')}` : label;
}

/** What happens on one day; shared by the grid's popover and the mobile agenda. */
export function DayDetails({ day, scope, today }: { day: CalendarDay; scope: CalendarScope; today: string }) {
  const attendance = attendanceLabel(day);
  const canApply = scope === 'me' && day.kind === 'WORKING' && day.date >= today && day.leaves.length === 0;
  return (
    <div className="flex flex-col gap-2">
      {day.holiday && (
        <p className="rounded-md bg-status-holiday-bg px-2 py-1 text-sm font-medium text-status-holiday-fg">
          {day.holiday.name} · {day.holiday.type === 'PUBLIC' ? 'Public holiday' : 'Organisational holiday'}
        </p>
      )}
      {!day.holiday && day.kind === 'WEEKEND' && <p className="text-sm text-text-muted">Weekend</p>}
      {attendance && <p className="text-sm text-text">Attendance: {attendance}</p>}
      {day.leaves.length > 0 && (
        <ul className="flex flex-col gap-1">
          {day.leaves.map((leave) => (
            <li key={leave.requestId}>
              <LeaveChip leave={leave} scope={scope} className="h-7 text-sm" />
            </li>
          ))}
        </ul>
      )}
      {!day.holiday && day.kind === 'WORKING' && !attendance && day.leaves.length === 0 && (
        <p className="text-sm text-text-muted">{scope === 'me' ? 'Nothing planned.' : 'Everyone is in.'}</p>
      )}
      {canApply && (
        <Link to={`${leavePaths.apply}?start=${day.date}`} className="inline-flex items-center gap-1.5 text-sm font-medium text-accent-text hover:underline">
          <CalendarPlus aria-hidden="true" className="size-4" />
          Apply for leave on this day
        </Link>
      )}
    </div>
  );
}

interface MonthGridProps {
  month: string;
  days: CalendarDay[];
  scope: CalendarScope;
  today: string;
  /** Called when keyboard navigation leaves the month; the grid focuses `date` once the new month renders. */
  onMonthChange: (by: number) => void;
}

/** Month view as an ARIA grid: one tab stop, arrow keys move by day and week, Page Up/Down change month. */
export function MonthGrid({ month, days, scope, today, onMonthChange }: MonthGridProps) {
  const [focused, setFocused] = useState(() => (today.startsWith(month) ? today : `${month}-01`));
  const [open, setOpen] = useState<string | null>(null);
  const pendingFocus = useRef<string | null>(null);
  const grid = useRef<HTMLDivElement>(null);
  const first = days[0]?.date ?? `${month}-01`;
  const last = days.at(-1)?.date ?? first;
  const current = focused >= first && focused <= last ? focused : today.startsWith(month) ? today : first;

  // After a keyboard move into another month, focus the target once that month's days have rendered.
  useEffect(() => {
    if (pendingFocus.current !== current) return;
    pendingFocus.current = null;
    grid.current?.querySelector<HTMLElement>(`[data-date="${current}"]`)?.focus();
  }, [current, days]);

  const move = (target: string) => {
    pendingFocus.current = target;
    setFocused(target);
    if (target < first) onMonthChange(-1);
    else if (target > last) onMonthChange(1);
  };

  const onKeyDown = (event: KeyboardEvent, date: string) => {
    const steps: Record<string, number> = { ArrowLeft: -1, ArrowRight: 1, ArrowUp: -7, ArrowDown: 7 };
    const step = steps[event.key];
    if (step !== undefined) move(addDays(date, step));
    else if (event.key === 'Home') move(addDays(date, -weekdayIndex(date)));
    else if (event.key === 'End') move(addDays(date, 6 - weekdayIndex(date)));
    else if (event.key === 'PageUp' || event.key === 'PageDown') {
      const by = event.key === 'PageUp' ? -1 : 1;
      const target = new Date(Number(date.slice(0, 4)), Number(date.slice(5, 7)) - 1 + by, 1);
      const lastDay = new Date(target.getFullYear(), target.getMonth() + 1, 0).getDate();
      const day = Math.min(Number(date.slice(8)), lastDay);
      move(`${target.getFullYear()}-${String(target.getMonth() + 1).padStart(2, '0')}-${String(day).padStart(2, '0')}`);
    } else return;
    event.preventDefault();
  };

  const cells: (CalendarDay | null)[] = [...Array<null>(weekdayIndex(first)).fill(null), ...days];
  while (cells.length % 7 !== 0) cells.push(null);
  const weeks = Array.from({ length: cells.length / 7 }, (_, index) => cells.slice(index * 7, index * 7 + 7));

  return (
    <div ref={grid} role="grid" aria-label="Month calendar" aria-readonly="true" className="overflow-hidden rounded-lg border border-border bg-surface shadow-1">
      <div role="row" className="grid grid-cols-7 border-b border-border bg-subtle">
        {WEEKDAYS.map((name) => (
          <div key={name} role="columnheader" aria-label={name} className="px-2 py-2 text-xs font-medium text-text-muted">
            <span aria-hidden="true">{name.slice(0, 3)}</span>
          </div>
        ))}
      </div>
      {weeks.map((week, row) => (
        <div key={row} role="row" className="grid grid-cols-7 border-b border-border last:border-b-0">
          {week.map((day, column) => {
            if (!day) return <div key={`empty-${column}`} role="gridcell" className="min-h-28 border-r border-border bg-canvas/60 last:border-r-0" />;
            const off = day.kind !== 'WORKING';
            const extra = day.leaves.length - VISIBLE_CHIPS;
            const attendance = attendanceOf(day);
            return (
              <div
                key={day.date}
                role="gridcell"
                className={cn(
                  'relative min-h-28 min-w-0 border-r border-border p-1.5 last:border-r-0',
                  day.holiday ? 'bg-status-holiday-bg/60' : off && 'bg-subtle',
                )}
              >
                <Popover open={open === day.date} onOpenChange={(next) => setOpen(next ? day.date : null)}>
                  <PopoverTrigger
                    data-date={day.date}
                    tabIndex={day.date === current ? 0 : -1}
                    aria-label={dayDescription(day, today)}
                    onFocus={() => setFocused(day.date)}
                    onKeyDown={(event) => onKeyDown(event, day.date)}
                    className="absolute inset-0 rounded-none hover:bg-hover/50 focus-visible:-outline-offset-2"
                  />
                  <PopoverContent align="start" className="w-72 p-3">
                    <p className="mb-2 text-base font-semibold text-text">{formatLongDate(day.date)}</p>
                    <DayDetails day={day} scope={scope} today={today} />
                  </PopoverContent>
                </Popover>
                <div className="pointer-events-none relative flex h-full flex-col gap-1">
                  <div className="flex items-start justify-between gap-1">
                    <span
                      aria-hidden="true"
                      className={cn(
                        'flex size-6 items-center justify-center rounded-full text-sm tabular-nums',
                        day.date === today ? 'bg-accent font-semibold text-accent-fg' : off ? 'text-text-muted' : 'text-text',
                      )}
                    >
                      {Number(day.date.slice(8))}
                    </span>
                    {attendance && (
                      <span aria-hidden="true" className="flex min-w-0 items-center gap-1 pt-1 text-xs text-text-muted">
                        <span className={cn('size-1.5 shrink-0 rounded-full', attendance.dot)} />
                        <span className="truncate">{attendance.label}</span>
                      </span>
                    )}
                  </div>
                  {day.holiday && (
                    <p aria-hidden="true" className="truncate text-xs font-medium text-status-holiday-fg">
                      {day.holiday.name}
                    </p>
                  )}
                  <ul className="flex min-w-0 flex-col gap-0.5">
                    {day.leaves.slice(0, VISIBLE_CHIPS).map((leave) => (
                      <li key={leave.requestId} className="pointer-events-auto min-w-0">
                        <LeaveChip leave={leave} scope={scope} mouseOnly />
                      </li>
                    ))}
                  </ul>
                  {extra > 0 && (
                    <p aria-hidden="true" className="px-1 text-xs font-medium text-text-muted">
                      +{extra} more
                    </p>
                  )}
                </div>
              </div>
            );
          })}
        </div>
      ))}
    </div>
  );
}
