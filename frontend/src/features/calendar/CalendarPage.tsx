import { useMemo, useState } from 'react';
import { CalendarOff, ChevronLeft, ChevronRight, Hourglass } from 'lucide-react';
import { Navigate, NavLink, useSearchParams } from 'react-router';
import { usePermission } from '@/auth/AuthProvider';
import { Badge } from '@/components/ui/Badge';
import { Button, IconButton } from '@/components/ui/Button';
import { Card, PageHeader, Skeleton } from '@/components/ui/Card';
import { EmptyState, ErrorState } from '@/components/ui/EmptyState';
import { Select } from '@/components/ui/Select';
import { cn } from '@/lib/utils';
import { useLeaveTypes } from '@/features/leave/api';
import { formatWeekday, todayIso } from '@/features/leave/display';
import { MOBILE_QUERY, useCalendarMonth, useDepartments, useMediaQuery, type CalendarDay, type CalendarScope } from './api';
import { DayDetails, MonthGrid } from './MonthGrid';
import { chipStyle, formatMonth, shiftMonth } from './parts';
import { calendarPaths } from './paths';

const ALL = 'all';
type StatusFilter = typeof ALL | 'APPROVED' | 'PENDING';

const SCOPES: { scope: CalendarScope; label: string; to: string }[] = [
  { scope: 'me', label: 'My calendar', to: calendarPaths.me },
  { scope: 'team', label: 'Team', to: calendarPaths.team },
  { scope: 'org', label: 'Organisation', to: calendarPaths.org },
];

const DESCRIPTIONS: Record<CalendarScope, string> = {
  me: 'Your leave, attendance and the holidays that affect you.',
  team: 'Who in your team is away, including you.',
  org: 'Leave across the organisation.',
};

function ScopeSwitcher({ scope }: { scope: CalendarScope }) {
  const team = usePermission('TEAM_VIEW');
  const org = usePermission('LEAVE_VIEW_ALL');
  const available = SCOPES.filter((item) => item.scope === 'me' || (item.scope === 'team' ? team : org));
  if (available.length < 2) return null;
  return (
    <nav aria-label="Calendar scope" className="inline-flex rounded-md border border-border bg-subtle p-0.5">
      {available.map((item) => (
        <NavLink
          key={item.scope}
          to={item.to}
          end
          aria-current={item.scope === scope ? 'page' : undefined}
          className={cn(
            'inline-flex h-8 items-center rounded-sm px-3 text-sm font-medium transition-colors',
            item.scope === scope ? 'bg-surface text-text shadow-1' : 'text-text-muted hover:text-text',
          )}
        >
          {item.label}
        </NavLink>
      ))}
    </nav>
  );
}

function Legend({ scope }: { scope: CalendarScope }) {
  const swatch = 'inline-block h-3.5 w-5 rounded-sm border border-border';
  const chip = 'inline-flex h-4 w-6 items-center justify-center rounded-sm border-l-[3px]';
  return (
    <ul aria-label="Legend" className="flex flex-wrap items-center gap-x-4 gap-y-2 text-sm text-text-muted">
      <li className="flex items-center gap-1.5">
        <span aria-hidden="true" className={cn(swatch, 'bg-subtle')} />
        Weekend
      </li>
      <li className="flex items-center gap-1.5">
        <span aria-hidden="true" className={cn(swatch, 'bg-status-holiday-bg')} />
        Holiday
      </li>
      <li className="flex items-center gap-1.5">
        <span aria-hidden="true" className={chip} style={chipStyle('var(--accent)', false)} />
        Approved leave
      </li>
      <li className="flex items-center gap-1.5">
        <span aria-hidden="true" className={cn(chip, 'border border-l-[3px] border-dashed')} style={chipStyle('var(--accent)', true)}>
          <Hourglass className="size-2.5 text-text-muted" />
        </span>
        Pending leave
      </li>
      {scope === 'me' && (
        <li className="flex items-center gap-1.5">
          <span aria-hidden="true" className="size-1.5 rounded-full bg-success" />
          <span aria-hidden="true" className="size-1.5 rounded-full bg-warning" />
          Attendance: present, half or short day
        </li>
      )}
    </ul>
  );
}

function Agenda({ days, scope, today }: { days: CalendarDay[]; scope: CalendarScope; today: string }) {
  const busy = days.filter((day) => day.holiday || day.leaves.length > 0 || day.attendance || day.date === today);
  if (busy.length === 0) {
    return (
      <Card>
        <EmptyState icon={CalendarOff} title="Nothing this month" description="No holidays or leave fall in this month." />
      </Card>
    );
  }
  return (
    <ol aria-label="Agenda" className="overflow-hidden rounded-lg border border-border bg-surface shadow-1">
      {busy.map((day) => (
        <li key={day.date} className={cn('flex gap-3 border-b border-border px-4 py-3 last:border-b-0', day.kind !== 'WORKING' && 'bg-subtle/60')}>
          <div className="w-22 shrink-0">
            <p className="text-sm font-semibold whitespace-nowrap text-text tabular-nums">{formatWeekday(day.date)}</p>
            {day.date === today && (
              <Badge tone="accent" className="mt-1">
                Today
              </Badge>
            )}
          </div>
          <div className="min-w-0 flex-1">
            <DayDetails day={day} scope={scope} today={today} />
          </div>
        </li>
      ))}
    </ol>
  );
}

function CalendarPage({ scope }: { scope: CalendarScope }) {
  const [params, setParams] = useSearchParams();
  const today = todayIso();
  const month = /^\d{4}-\d{2}$/.test(params.get('month') ?? '') ? (params.get('month') as string) : today.slice(0, 7);
  const [type, setType] = useState<string>(ALL);
  const [status, setStatus] = useState<StatusFilter>(ALL);
  const [departmentId, setDepartmentId] = useState<number | undefined>(undefined);
  const mobile = useMediaQuery(MOBILE_QUERY);
  const types = useLeaveTypes();
  const departments = useDepartments(scope === 'org');
  const calendar = useCalendarMonth(month, scope, scope === 'org' ? departmentId : undefined);

  const setMonth = (next: string) =>
    setParams((current) => {
      const copy = new URLSearchParams(current);
      if (next === today.slice(0, 7)) copy.delete('month');
      else copy.set('month', next);
      return copy;
    });

  const days = useMemo(
    () =>
      calendar.data?.days.map((day) => ({
        ...day,
        leaves: day.leaves.filter(
          (leave) =>
            (type === ALL || leave.leaveType.code === type) &&
            (status === ALL || (status === 'APPROVED' ? leave.status === 'APPROVED' : leave.status !== 'APPROVED')),
        ),
      })),
    [calendar.data, type, status],
  );

  let body;
  if (calendar.isPending) {
    body = <Skeleton className="h-[34rem]" />;
  } else if (calendar.isError || !days) {
    body = (
      <Card>
        <ErrorState title="The calendar could not be loaded" message={calendar.error?.message} onRetry={() => void calendar.refetch()} />
      </Card>
    );
  } else if (mobile) {
    body = <Agenda days={days} scope={scope} today={today} />;
  } else {
    body = (
      <div className={cn('transition-opacity', calendar.isPlaceholderData && 'opacity-60')}>
        <MonthGrid month={month} days={days} scope={scope} today={today} onMonthChange={(by) => setMonth(shiftMonth(month, by))} />
      </div>
    );
  }

  return (
    <>
      <PageHeader title="Calendar" description={DESCRIPTIONS[scope]} actions={<ScopeSwitcher scope={scope} />} />
      <div className="mb-4 flex flex-wrap items-center justify-between gap-3">
        <div className="flex items-center gap-2">
          <IconButton aria-label="Previous month" variant="secondary" icon={<ChevronLeft aria-hidden="true" />} onClick={() => setMonth(shiftMonth(month, -1))} />
          <IconButton aria-label="Next month" variant="secondary" icon={<ChevronRight aria-hidden="true" />} onClick={() => setMonth(shiftMonth(month, 1))} />
          <h2 aria-live="polite" className="min-w-40 text-lg font-semibold tracking-tight text-text">
            {formatMonth(month)}
          </h2>
          <Button variant="ghost" disabled={month === today.slice(0, 7)} onClick={() => setMonth(today.slice(0, 7))}>
            Today
          </Button>
        </div>
        <div className="flex w-full flex-wrap gap-2 sm:w-auto">
          <Select
            aria-label="Filter by leave type"
            className="w-full sm:w-44"
            value={type}
            onValueChange={setType}
            options={[{ value: ALL, label: 'All leave types' }, ...(types.data ?? []).map((item) => ({ value: item.code, label: item.name }))]}
          />
          <Select
            aria-label="Filter by status"
            className="w-full sm:w-40"
            value={status}
            onValueChange={(value) => setStatus(value as StatusFilter)}
            options={[
              { value: ALL, label: 'All statuses' },
              { value: 'APPROVED', label: 'Approved' },
              { value: 'PENDING', label: 'Pending' },
            ]}
          />
          {scope === 'org' && (
            <Select
              aria-label="Filter by department"
              className="w-full sm:w-48"
              value={departmentId === undefined ? ALL : String(departmentId)}
              onValueChange={(value) => setDepartmentId(value === ALL ? undefined : Number(value))}
              options={[{ value: ALL, label: 'All departments' }, ...(departments.data ?? []).map((item) => ({ value: String(item.id), label: item.name }))]}
            />
          )}
        </div>
      </div>
      {body}
      <div className="mt-4">
        <Legend scope={scope} />
      </div>
    </>
  );
}

const SCOPE_PATHS: Partial<Record<string, string>> = { team: calendarPaths.team, org: calendarPaths.org };

/** Also keeps `/calendar?scope=team` links working by moving the scope into the path. */
export function MyCalendarPage() {
  const [params] = useSearchParams();
  const target = SCOPE_PATHS[params.get('scope') ?? ''];
  if (target) {
    const rest = new URLSearchParams(params);
    rest.delete('scope');
    return <Navigate to={rest.size ? `${target}?${rest.toString()}` : target} replace />;
  }
  return <CalendarPage scope="me" />;
}

export const TeamCalendarPage = () => <CalendarPage scope="team" />;
export const OrganisationCalendarPage = () => <CalendarPage scope="org" />;
