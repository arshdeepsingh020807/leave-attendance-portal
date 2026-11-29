import { AlarmClock, Building2, ChartNoAxesColumn, ClockAlert, FileText } from 'lucide-react';
import { Link } from 'react-router';
import { StatusBadge } from '@/components/ui/Badge';
import { Card } from '@/components/ui/Card';
import { EmptyState, ErrorState } from '@/components/ui/EmptyState';
import { cn } from '@/lib/utils';
import { useDashboard, type HrDashboard } from './api';
import { ChartFrame, Legend } from './charts/ChartFrame';
import { formatDays, formatNumber, formatPercent, longMonth, shortMonth } from './format';
import { leaveStatus } from './labels';
import { BarList, CardLink, HolidayList, KpiStrip, SegmentedBar, segmentSummary, teamSegments, ViewSkeleton } from './widgets';

function Exceptions({ data }: { data: HrDashboard }) {
  const { exceptions } = data;
  const rows = [
    { label: 'Late today', value: exceptions.lateToday, icon: AlarmClock },
    { label: 'Late this week', value: exceptions.lateThisWeek, icon: AlarmClock },
    { label: 'Missing check-outs this week', value: exceptions.missingCheckoutsThisWeek, icon: ClockAlert },
    { label: 'Open missing check-outs', value: exceptions.openMissingCheckouts, icon: ClockAlert, hint: 'All past days still without a check-out' },
  ];
  return (
    <Card title="Attendance exceptions" actions={<CardLink to="/attendance">Attendance register</CardLink>} flush>
      <ul className="divide-y divide-border">
        {rows.map(({ label, value, icon: Icon, hint }) => (
          <li key={label} className="flex items-center gap-3 px-5 py-3">
            <span
              className={cn(
                'flex size-8 shrink-0 items-center justify-center rounded-md',
                value > 0 ? 'bg-warning-soft text-warning-text' : 'bg-subtle text-text-muted',
              )}
            >
              <Icon aria-hidden="true" className="size-4" />
            </span>
            <span className="min-w-0 flex-1">
              <span className="block text-base text-text">{label}</span>
              {hint && <span className="block text-sm text-text-muted">{hint}</span>}
            </span>
            <span className="text-lg font-semibold text-text tabular-nums">{formatNumber(value)}</span>
          </li>
        ))}
      </ul>
    </Card>
  );
}

function Departments({ data }: { data: HrDashboard }) {
  const ranked = data.departments
    .map((department) => ({ ...department, share: department.headcount > 0 ? department.today.present / department.headcount : -1 }))
    .sort((a, b) => b.share - a.share || a.name.localeCompare(b.name));
  const legend = teamSegments(data.today);
  return (
    <Card title="Attendance by department" description="Today, sorted by share present">
      {ranked.length === 0 ? (
        <EmptyState icon={Building2} title="No departments yet" description="Departments created by an administrator will appear here." className="py-6" />
      ) : (
        <>
          <Legend items={legend} />
          <ul className="mt-4 flex flex-col gap-3.5">
            {ranked.map((department) => {
              const segments = teamSegments(department.today);
              return (
                <li key={department.departmentId}>
                  <div className="mb-1.5 flex items-baseline justify-between gap-3 text-sm">
                    <span className="min-w-0 truncate text-text">{department.name}</span>
                    <span className="shrink-0 text-text-muted tabular-nums">
                      {department.headcount === 0 ? (
                        'No active employees'
                      ) : (
                        <>
                          <span className="font-medium text-text">{formatPercent(department.share)}</span> present ·{' '}
                          {department.today.present} of {department.headcount}
                        </>
                      )}
                    </span>
                  </div>
                  <SegmentedBar segments={segments} label={department.name} />
                </li>
              );
            })}
          </ul>
          <p className="sr-only">{`Organisation today: ${segmentSummary(legend)}.`}</p>
        </>
      )}
    </Card>
  );
}

function LeaveByType({ data }: { data: HrDashboard }) {
  const total = data.leaveByType.reduce((sum, type) => sum + type.approvedDays, 0);
  return (
    <Card title="Leave taken by type" description={`Approved days this year · ${formatDays(total)} in total`}>
      {total === 0 ? (
        <EmptyState icon={ChartNoAxesColumn} title="No approved leave yet" description="Approved leave days for each type will be charted here." className="py-6" />
      ) : (
        <BarList
          label="Approved leave days by type"
          items={[...data.leaveByType]
            .sort((a, b) => b.approvedDays - a.approvedDays)
            .map((type) => ({
              key: type.leaveTypeId,
              label: (
                <span className="flex items-center gap-2">
                  <span aria-hidden="true" className="size-2.5 rounded-sm" style={{ background: type.color }} />
                  {type.name}
                </span>
              ),
              value: type.approvedDays,
              display: `${formatDays(type.approvedDays)} days`,
              color: type.color,
            }))}
        />
      )}
    </Card>
  );
}

function LeaveByStatus({ data }: { data: HrDashboard }) {
  const total = data.leaveByStatus.reduce((sum, item) => sum + item.requests, 0);
  return (
    <Card title="Leave requests this month" description={`${formatNumber(total)} request${total === 1 ? '' : 's'} touching this month`}>
      <ul className="divide-y divide-border">
        {data.leaveByStatus.map((item) => {
          const status = leaveStatus(item.status);
          return (
            <li key={item.status} className="flex items-center justify-between gap-3 py-2 first:pt-0 last:pb-0">
              <StatusBadge status={status.status} label={status.label} />
              <span className={cn('text-base font-semibold tabular-nums', item.requests === 0 ? 'text-text-subtle' : 'text-text')}>
                {formatNumber(item.requests)}
              </span>
            </li>
          );
        })}
      </ul>
    </Card>
  );
}

function Workforce({ data }: { data: HrDashboard }) {
  const points = data.workforce.map((point) => ({ ...point, label: shortMonth(point.month) }));
  const first = data.workforce[0];
  const last = data.workforce.at(-1);
  const joiners = data.workforce.reduce((sum, point) => sum + point.joiners, 0);
  const leavers = data.workforce.reduce((sum, point) => sum + point.leavers, 0);
  const count = (value: number | null) => formatNumber(value ?? 0);
  if (!first || !last) return null;
  const table = {
    caption: 'Workforce by month',
    columns: ['Month', 'Headcount', 'Joiners', 'Leavers'],
    rows: data.workforce.map((point) => [longMonth(point.month), point.headcount, point.joiners, point.leavers]),
  };
  return (
    <Card title="Workforce" description="Last 12 months">
      <div className="grid gap-6 xl:grid-cols-2">
        <div className="min-w-0">
          <p className="mb-1 text-sm font-medium text-text">Headcount</p>
          <ChartFrame
            kind="line"
            data={points}
            xKey="label"
            height={180}
            series={[{ key: 'headcount', label: 'Headcount', color: 'var(--accent)', format: count }]}
            aside={
              <p className="text-sm text-text-muted">
                <span className="text-md font-semibold text-text">{formatNumber(last.headcount)}</span> now ·{' '}
                {last.headcount >= first.headcount ? '+' : '−'}
                {formatNumber(Math.abs(last.headcount - first.headcount))} since {shortMonth(first.month)}
              </p>
            }
            summary={`Headcount went from ${first.headcount} in ${longMonth(first.month)} to ${last.headcount} in ${longMonth(last.month)}.`}
            table={table}
          />
        </div>
        <div className="min-w-0">
          <p className="mb-1 text-sm font-medium text-text">Joiners and leavers</p>
          <ChartFrame
            kind="columns"
            data={points}
            xKey="label"
            height={180}
            series={[
              { key: 'joiners', label: `Joiners (${joiners})`, color: 'var(--accent)', format: count },
              { key: 'leavers', label: `Leavers (${leavers})`, color: 'var(--border-strong)', format: count },
            ]}
            summary={`${joiners} people joined and ${leavers} left over the last 12 months.`}
            table={table}
          />
        </div>
      </div>
    </Card>
  );
}

const shortcuts = [
  { type: 'monthly-attendance', label: 'Monthly attendance' },
  { type: 'department-summary', label: 'Department summary' },
  { type: 'leave-utilisation', label: 'Leave utilisation' },
  { type: 'leave-balances', label: 'Leave balances' },
  { type: 'absenteeism', label: 'Absenteeism' },
  { type: 'late-arrivals', label: 'Late arrivals' },
];

function Shortcuts() {
  return (
    <Card title="Reports" actions={<CardLink to="/reports">All reports</CardLink>} flush>
      <ul className="grid grid-cols-1 divide-y divide-border sm:grid-cols-2 sm:divide-y-0">
        {shortcuts.map((shortcut) => (
          <li key={shortcut.type}>
            <Link
              to={`/reports?type=${shortcut.type}`}
              className="flex items-center gap-2.5 px-5 py-2.5 text-base text-text transition-colors hover:bg-subtle"
            >
              <FileText aria-hidden="true" className="size-4 text-text-muted" />
              {shortcut.label}
            </Link>
          </li>
        ))}
      </ul>
    </Card>
  );
}

export function OrganisationView() {
  const query = useDashboard('hr');
  if (query.isPending) {
    return <ViewSkeleton blocks={['h-24 lg:col-span-12', 'h-80 lg:col-span-7', 'h-80 lg:col-span-5', 'h-72 lg:col-span-12']} />;
  }
  if (query.isError) {
    return <ErrorState title="The organisation dashboard could not be loaded" message={query.error.message} onRetry={() => void query.refetch()} />;
  }
  const data = query.data;
  const expected = data.activeEmployees - data.today.onLeave;
  return (
    <div className="flex flex-col gap-5">
      <KpiStrip
        label="Organisation today"
        items={[
          { label: 'Active employees', value: data.activeEmployees, to: '/employees' },
          {
            label: 'Present today',
            value: data.today.present,
            hint: expected > 0 ? `${formatPercent(data.today.present / expected)} of those expected` : undefined,
            to: '/attendance',
          },
          { label: 'On leave today', value: data.today.onLeave, to: '/calendar' },
          { label: 'Awaiting HR approval', value: data.pendingHrApprovals, to: '/approvals', attention: data.pendingHrApprovals > 0 },
          {
            label: 'Correction requests',
            value: data.pendingCorrections,
            to: '/attendance/corrections',
            attention: data.pendingCorrections > 0,
          },
        ]}
      />
      <div className="grid gap-5 lg:grid-cols-12">
        <div className="flex min-w-0 flex-col gap-5 lg:col-span-7">
          <Departments data={data} />
          <LeaveByType data={data} />
        </div>
        <div className="flex min-w-0 flex-col gap-5 lg:col-span-5">
          <Exceptions data={data} />
          <LeaveByStatus data={data} />
        </div>
      </div>
      <Workforce data={data} />
      <div className="grid gap-5 lg:grid-cols-12">
        <Card title="Upcoming holidays" actions={<CardLink to="/holidays">Manage</CardLink>} className="min-w-0 lg:col-span-5">
          <HolidayList holidays={data.upcomingHolidays} />
        </Card>
        <div className="min-w-0 lg:col-span-7">
          <Shortcuts />
        </div>
      </div>
    </div>
  );
}
