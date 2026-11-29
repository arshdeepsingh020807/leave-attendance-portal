import { useId, useState, type ReactNode } from 'react';
import { ChevronLeft, ChevronRight, FilePenLine, LayoutGrid, List } from 'lucide-react';
import { Button, IconButton } from '@/components/ui/Button';
import { Skeleton } from '@/components/ui/Card';
import { Dialog } from '@/components/ui/Dialog';
import { ErrorState } from '@/components/ui/EmptyState';
import { StatCard } from '@/components/ui/Timeline';
import { cn } from '@/lib/utils';
import type { AttendanceDay, AttendanceMonth, AttendanceSummary } from './api';
import { DAY_STATUS, DayStatusBadge, TimeFlags } from './DayStatusBadge';
import { calendarDate, clockTime, formatMinutes, longDateLabel, monthLabel, shiftMonth, weekdayIndex, weekdayLabel } from './time';

const WEEKDAYS = ['Mon', 'Tue', 'Wed', 'Thu', 'Fri', 'Sat', 'Sun'];
const QUIET = new Set(['WEEKEND', 'HOLIDAY', 'NOT_JOINED', 'UPCOMING']);
const NEEDS_FIX = new Set(['MISSING_CHECKOUT', 'ABSENT', 'SHORT_DAY']);

/** Past days in the employment period can be corrected; the server enforces the correction window. */
function canRequestCorrection(day: AttendanceDay, today: string | undefined): boolean {
  return Boolean(today) && day.date < (today ?? '') && day.status !== 'NOT_JOINED';
}

function times(day: AttendanceDay): string | null {
  if (!day.checkIn) return null;
  return `${clockTime(day.checkIn)}–${day.checkOut ? clockTime(day.checkOut) : '…'}`;
}

/** The cell's visible text in reading order (so voice users can say what they see, WCAG 2.5.3), then hidden detail. */
function dayDescription(day: AttendanceDay): string {
  const shown = day.status === 'UPCOMING' ? null : day.holiday && day.status === 'HOLIDAY' ? day.holiday : DAY_STATUS[day.status].label;
  return [
    `${weekdayLabel(day.date)} ${calendarDate(day.date).getDate()}`,
    day.late && 'Late',
    shown,
    times(day),
    day.workedMinutes !== null && formatMinutes(day.workedMinutes),
    day.status === 'HOLIDAY' && day.holiday && 'holiday',
    day.earlyDeparture && 'left early',
  ]
    .filter(Boolean)
    .join(', ');
}

function MonthSummary({ summary }: { summary: AttendanceSummary }) {
  const attended = summary.present + summary.halfDays + summary.shortDays;
  const secondary: [string, ReactNode][] = [
    ['Half days', summary.halfDays],
    ['Short days', summary.shortDays],
    ['Absent', summary.absent],
    ['Leave days', summary.leaveDays],
    ['Early departures', summary.earlyDepartures],
    ['Missing check-outs', summary.missingCheckouts],
    ['Worked holidays', summary.workedHolidays],
  ];
  return (
    <div className="flex flex-col gap-3">
      <div className="grid grid-cols-2 gap-3 lg:grid-cols-4">
        <StatCard label="Days attended" value={attended} hint={`of ${summary.workingDays} working days`} />
        <StatCard label="Hours worked" value={formatMinutes(summary.workedMinutes)} hint="on completed days" />
        <StatCard label="Average day" value={formatMinutes(summary.averageMinutesPerDay)} hint="per completed day" />
        <StatCard label="Late arrivals" value={summary.late} hint={summary.late === 1 ? 'day' : 'days'} />
      </div>
      <dl className="grid grid-cols-2 gap-x-6 gap-y-2 rounded-lg border border-border bg-surface px-4 py-3 shadow-1 sm:grid-cols-4 lg:grid-cols-7">
        {secondary.map(([label, value]) => (
          <div key={label} className="flex items-baseline justify-between gap-2 sm:flex-col sm:items-start sm:gap-0">
            <dt className="text-sm text-text-muted">{label}</dt>
            <dd className="text-md font-semibold text-text tabular-nums">{value}</dd>
          </div>
        ))}
      </dl>
    </div>
  );
}

function CalendarGrid({ data, today, onSelect }: { data: AttendanceMonth; today?: string; onSelect: (day: AttendanceDay) => void }) {
  const offset = data.days[0] ? weekdayIndex(data.days[0].date) : 0;
  const trailing = (7 - ((offset + data.days.length) % 7)) % 7;
  const legend = [...new Set(data.days.map((day) => day.status))];
  return (
    <div>
      <div aria-hidden="true" className="grid grid-cols-7 border-b border-border bg-subtle">
        {WEEKDAYS.map((name) => (
          <span key={name} className="px-1 py-2 text-center text-xs font-medium text-text-muted sm:px-2 sm:text-left">
            {name}
          </span>
        ))}
      </div>
      <ul aria-label={`Attendance for ${monthLabel(data.month)}`} className="grid grid-cols-7 gap-px bg-border">
        {Array.from({ length: offset }, (_, index) => (
          <li key={`pad-${index}`} aria-hidden="true" className="bg-canvas" />
        ))}
        {data.days.map((day) => {
          const style = DAY_STATUS[day.status];
          const quiet = QUIET.has(day.status);
          const isToday = day.date === today;
          const span = times(day);
          return (
            <li key={day.date} className="bg-surface">
              <button
                type="button"
                aria-label={dayDescription(day)}
                aria-current={isToday ? 'date' : undefined}
                onClick={() => onSelect(day)}
                className={cn(
                  'flex h-full min-h-14 w-full flex-col items-center gap-1 p-1 text-left transition-colors hover:bg-hover sm:min-h-24 sm:items-stretch sm:p-2',
                  quiet && 'bg-subtle/60',
                )}
              >
                <span className="flex items-center justify-between gap-1">
                  <span
                    className={cn(
                      'inline-flex size-6 items-center justify-center rounded-full text-sm tabular-nums',
                      isToday ? 'bg-accent font-semibold text-accent-fg' : quiet ? 'text-text-subtle' : 'font-medium text-text',
                    )}
                  >
                    {calendarDate(day.date).getDate()}
                  </span>{' '}
                  {day.late && (
                    <span className="hidden rounded-sm px-1 text-xs font-medium text-warning-text sm:inline">Late</span>
                  )}
                </span>
                {/* The spaces keep words apart in the text that voice control and axe read from the cell. */}{' '}
                <span aria-hidden="true" className={cn('size-1.5 rounded-full sm:hidden', style.marker)} />
                <span className="hidden min-w-0 sm:block">
                  {day.status !== 'UPCOMING' && (
                    <span className={cn('block truncate rounded-sm px-1.5 py-0.5 text-xs font-medium', style.colours)}>
                      {day.holiday && day.status === 'HOLIDAY' ? day.holiday : style.label}
                    </span>
                  )}{' '}
                  {span && <span className="mt-1 block truncate text-xs text-text-muted tabular-nums">{span}</span>}{' '}
                  {day.workedMinutes !== null && (
                    <span className="block text-xs text-text-subtle tabular-nums">{formatMinutes(day.workedMinutes)}</span>
                  )}
                </span>
              </button>
            </li>
          );
        })}
        {Array.from({ length: trailing }, (_, index) => (
          <li key={`end-${index}`} aria-hidden="true" className="bg-canvas" />
        ))}
      </ul>
      <ul aria-label="Legend" className="flex flex-wrap gap-x-3 gap-y-1.5 border-t border-border px-3 py-2.5 sm:hidden">
        {legend.map((status) => (
          <li key={status} className="flex items-center gap-1.5 text-xs text-text-muted">
            <span aria-hidden="true" className={cn('size-1.5 rounded-full', DAY_STATUS[status].marker)} />
            {DAY_STATUS[status].label}
          </li>
        ))}
        <li className="w-full text-xs text-text-subtle">Tap a day for its times.</li>
      </ul>
    </div>
  );
}

function DayList({ data, today, onSelect }: { data: AttendanceMonth; today?: string; onSelect: (day: AttendanceDay) => void }) {
  return (
    <div role="region" aria-label={`Attendance list for ${monthLabel(data.month)}`} tabIndex={0} className="relative overflow-x-auto">
      <table className="w-full border-collapse text-base">
        <caption className="sr-only">{`Attendance for ${monthLabel(data.month)}`}</caption>
        <thead>
          <tr className="border-b border-border bg-subtle text-left text-sm text-text-muted">
            {['Date', 'Status', 'Check in', 'Check out', 'Worked'].map((heading) => (
              <th key={heading} scope="col" className="h-9 px-4 font-medium whitespace-nowrap">
                {heading}
              </th>
            ))}
            <th scope="col" className="h-9 px-4">
              <span className="sr-only">Details</span>
            </th>
          </tr>
        </thead>
        <tbody>
          {data.days.map((day) => (
            <tr
              key={day.date}
              className={cn('border-b border-border last:border-0', day.date === today && 'bg-accent-soft/40', QUIET.has(day.status) && 'text-text-muted')}
            >
              <td className="h-11 px-4 whitespace-nowrap tabular-nums">
                <span className="inline-block w-9 text-text-muted">{weekdayLabel(day.date)}</span>
                {calendarDate(day.date).getDate()}
              </td>
              <td className="px-4 py-1.5">
                <span className="flex flex-wrap items-center gap-1">
                  <DayStatusBadge status={day.status} />
                  <TimeFlags late={day.late} earlyDeparture={day.earlyDeparture} />
                  {day.holiday && day.status !== 'HOLIDAY' && <span className="text-sm text-text-muted">{day.holiday}</span>}
                </span>
              </td>
              <td className="px-4 tabular-nums">{clockTime(day.checkIn)}</td>
              <td className="px-4 tabular-nums">{clockTime(day.checkOut)}</td>
              <td className="px-4 whitespace-nowrap tabular-nums">{formatMinutes(day.workedMinutes)}</td>
              <td className="px-2 text-right">
                <Button variant="ghost" size="sm" aria-label={`Details for ${longDateLabel(day.date)}`} onClick={() => onSelect(day)}>
                  Details
                </Button>
              </td>
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  );
}

const sessionLabels = { FULL_DAY: 'Full day', FIRST_HALF: 'Morning', SECOND_HALF: 'Afternoon' };

function DayDialog({
  day,
  onClose,
  correctable,
  onRequestCorrection,
}: {
  day: AttendanceDay | null;
  onClose: () => void;
  correctable: boolean;
  onRequestCorrection?: (day: AttendanceDay) => void;
}) {
  const rows: [string, ReactNode][] = day
    ? [
        ['Check in', clockTime(day.checkIn)],
        ['Check out', clockTime(day.checkOut)],
        ['Worked', formatMinutes(day.workedMinutes)],
        ...(day.leave ? [['Approved leave', `${day.leave.type} · ${sessionLabels[day.leave.session]}`] as [string, ReactNode]] : []),
        ...(day.holiday ? [['Holiday', day.holiday] as [string, ReactNode]] : []),
      ]
    : [];
  return (
    <Dialog
      open={day !== null}
      onOpenChange={(open) => !open && onClose()}
      size="sm"
      title={day ? longDateLabel(day.date) : ''}
      footer={
        day && correctable && onRequestCorrection ? (
          <Button
            variant={NEEDS_FIX.has(day.status) ? 'primary' : 'secondary'}
            onClick={() => {
              onClose();
              onRequestCorrection(day);
            }}
          >
            <FilePenLine aria-hidden="true" />
            Request correction
          </Button>
        ) : undefined
      }
    >
      {day && (
        <div className="flex flex-col gap-4">
          <div className="flex flex-wrap items-center gap-1.5">
            <DayStatusBadge status={day.status} />
            <TimeFlags late={day.late} earlyDeparture={day.earlyDeparture} />
          </div>
          <dl className="divide-y divide-border rounded-md border border-border">
            {rows.map(([label, value]) => (
              <div key={label} className="flex items-center justify-between gap-4 px-3 py-2">
                <dt className="text-sm text-text-muted">{label}</dt>
                <dd className="text-base text-text tabular-nums">{value}</dd>
              </div>
            ))}
          </dl>
          {day.status === 'MISSING_CHECKOUT' && (
            <p className="text-sm text-text-muted">
              The day was left open without a check-out. {correctable ? 'Request a correction with the times you worked.' : ''}
            </p>
          )}
        </div>
      )}
    </Dialog>
  );
}

interface MonthViewProps {
  month: string | undefined;
  onMonthChange: (month: string) => void;
  query: { data?: AttendanceMonth; isPending: boolean; isFetching: boolean; error: Error | null; refetch: () => unknown };
  /** The organisation's current date, for highlighting today and deciding which days can be corrected. */
  today?: string;
  onRequestCorrection?: (day: AttendanceDay) => void;
  /** Hides the summary cards, for narrow containers such as a drawer. */
  compact?: boolean;
}

export function MonthView({ month, onMonthChange, query, today, onRequestCorrection, compact = false }: MonthViewProps) {
  const headingId = useId();
  const [view, setView] = useState<'calendar' | 'list'>('calendar');
  const [selected, setSelected] = useState<AttendanceDay | null>(null);
  const data = query.data;
  const shown = data?.month ?? month;
  const currentMonth = today?.slice(0, 7);

  if (query.isPending) {
    return (
      <div aria-busy="true" className="flex flex-col gap-3">
        {!compact && <Skeleton className="h-24" />}
        <Skeleton className="h-96" />
        <span className="sr-only">Loading attendance…</span>
      </div>
    );
  }
  if (!data) {
    return (
      <div className="rounded-lg border border-border bg-surface shadow-1">
        <ErrorState message={query.error?.message} onRetry={() => void query.refetch()} />
      </div>
    );
  }

  return (
    <div className="flex flex-col gap-4">
      {!compact && <MonthSummary summary={data.summary} />}
      <section aria-labelledby={headingId} className="overflow-hidden rounded-lg border border-border bg-surface shadow-1">
        <header className="flex flex-wrap items-center justify-between gap-2 border-b border-border px-3 py-2.5 sm:px-4">
          <div className="flex items-center gap-1">
            <IconButton
              aria-label="Previous month"
              size="sm"
              icon={<ChevronLeft aria-hidden="true" />}
              onClick={() => shown && onMonthChange(shiftMonth(shown, -1))}
            />
            <h2 id={headingId} aria-live="polite" className="min-w-36 text-center text-md font-semibold text-text">
              {shown ? monthLabel(shown) : ''}
            </h2>
            <IconButton
              aria-label="Next month"
              size="sm"
              icon={<ChevronRight aria-hidden="true" />}
              disabled={Boolean(currentMonth && shown && shown >= currentMonth)}
              onClick={() => shown && onMonthChange(shiftMonth(shown, 1))}
            />
            {currentMonth && shown !== currentMonth && (
              <Button variant="ghost" size="sm" onClick={() => onMonthChange(currentMonth)}>
                This month
              </Button>
            )}
          </div>
          <div role="group" aria-label="View" className="flex rounded-md border border-border p-0.5">
            {(
              [
                ['calendar', 'Calendar', LayoutGrid],
                ['list', 'List', List],
              ] as const
            ).map(([value, label, Icon]) => (
              <button
                key={value}
                type="button"
                aria-pressed={view === value}
                onClick={() => setView(value)}
                className={cn(
                  'inline-flex h-7 items-center gap-1.5 rounded-sm px-2.5 text-sm font-medium transition-colors',
                  view === value ? 'bg-subtle text-text shadow-1' : 'text-text-muted hover:text-text',
                )}
              >
                <Icon aria-hidden="true" className="size-3.5" />
                {label}
              </button>
            ))}
          </div>
        </header>
        <div className={cn(query.isFetching && 'opacity-60 transition-opacity')} aria-busy={query.isFetching || undefined}>
          {view === 'calendar' ? (
            <CalendarGrid data={data} today={today} onSelect={setSelected} />
          ) : (
            <DayList data={data} today={today} onSelect={setSelected} />
          )}
        </div>
      </section>
      <DayDialog
        day={selected}
        onClose={() => setSelected(null)}
        correctable={selected ? canRequestCorrection(selected, today) : false}
        onRequestCorrection={onRequestCorrection}
      />
    </div>
  );
}
