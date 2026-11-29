import { Bell, CalendarPlus, Check, Wallet } from 'lucide-react';
import { Link } from 'react-router';
import { Badge, StatusBadge } from '@/components/ui/Badge';
import { Button } from '@/components/ui/Button';
import { Card } from '@/components/ui/Card';
import { EmptyState, ErrorState } from '@/components/ui/EmptyState';
import { NotificationSummary } from '@/features/notifications/NotificationSummary';
import { formatDateTime } from '@/lib/format';
import { cn, safeInternalPath } from '@/lib/utils';
import { useDashboard, type Balance, type EmployeeDashboard, type LeaveItem } from './api';
import { ChartFrame } from './charts/ChartFrame';
import { daysLabel, formatDays, formatMinutes, formatRange, longMonth, shortMonth } from './format';
import { isPending, leaveStatus, sessionLabel } from './labels';
import { TodayCard } from './TodayCard';
import { CardLink, HolidayList, ViewSkeleton } from './widgets';

function BalanceRow({ balance }: { balance: Balance }) {
  const total = balance.allocated + balance.carried + balance.adjusted;
  const available = balance.available;
  return (
    <li className="py-3 first:pt-0 last:pb-0">
      <div className="flex items-baseline justify-between gap-3">
        <span className="flex min-w-0 items-center gap-2 text-base text-text">
          <span aria-hidden="true" className="size-2.5 shrink-0 rounded-sm" style={{ background: balance.color }} />
          <span className="truncate">{balance.name}</span>
        </span>
        {available === null ? (
          <span className="shrink-0 text-sm text-text-muted">
            <span className="font-semibold text-text">{formatDays(balance.used)}</span> used this year
          </span>
        ) : (
          <span className="shrink-0 text-sm text-text-muted">
            <span className="text-md font-semibold text-text">{formatDays(available)}</span> of {formatDays(total)} left
          </span>
        )}
      </div>
      {available !== null && (
        <div aria-hidden="true" className="mt-2 h-1.5 overflow-hidden rounded-full bg-subtle">
          <div
            className="h-full rounded-full"
            style={{ width: `${total > 0 ? Math.min(Math.max(available, 0) / total, 1) * 100 : 0}%`, background: balance.color }}
          />
        </div>
      )}
      {balance.pending > 0 && (
        <p className="mt-1 text-xs text-text-muted">{daysLabel(balance.pending)} awaiting approval</p>
      )}
    </li>
  );
}

function Balances({ balances, year }: { balances: readonly Balance[]; year: string }) {
  return (
    <Card title="Leave balance" description={`Days available in ${year}`} actions={<CardLink to="/leave">Details</CardLink>}>
      {balances.length === 0 ? (
        <EmptyState
          icon={Wallet}
          title="No balances yet"
          description="Your leave allocation for the year will appear here once HR assigns a leave policy."
          className="py-6"
        />
      ) : (
        <ul className="divide-y divide-border">
          {balances.map((balance) => (
            <BalanceRow key={balance.leaveTypeId} balance={balance} />
          ))}
        </ul>
      )}
    </Card>
  );
}

function Attendance({ data }: { data: EmployeeDashboard }) {
  const { summary } = data.month;
  const stats = [
    { label: 'Present', value: summary.present + summary.halfDays + summary.shortDays },
    { label: 'Late', value: summary.late },
    { label: 'Absent', value: summary.absent },
    { label: 'Leave days', value: summary.leaveDays },
  ];
  const trend = data.trend.map((point) => ({ ...point, label: shortMonth(point.month) }));
  const attended = data.trend.reduce((sum, point) => sum + point.daysAttended, 0);
  const late = data.trend.reduce((sum, point) => sum + point.late, 0);
  return (
    <Card title="Attendance" description={longMonth(data.month.month)} actions={<CardLink to="/attendance">History</CardLink>}>
      <dl className="grid grid-cols-2 gap-x-4 gap-y-3 sm:grid-cols-5 lg:grid-cols-3 xl:grid-cols-5">
        {stats.map((stat) => (
          <div key={stat.label}>
            <dt className="text-sm text-text-muted">{stat.label}</dt>
            <dd className="text-lg font-semibold text-text">{formatDays(stat.value)}</dd>
          </div>
        ))}
        <div>
          <dt className="text-sm text-text-muted">Average day</dt>
          <dd className="text-lg font-semibold text-text">
            {summary.averageMinutesPerDay > 0 ? formatMinutes(summary.averageMinutesPerDay) : '–'}
          </dd>
        </div>
      </dl>
      <div className="mt-5 border-t border-border pt-4">
        <p className="mb-2 text-sm font-medium text-text">Last 6 months</p>
        <ChartFrame
          kind="columns"
          data={trend}
          xKey="label"
          height={200}
          series={[
            { key: 'daysAttended', label: 'Days attended', color: 'var(--accent)', format: (value) => String(value ?? 0) },
            { key: 'late', label: 'Late arrivals', color: 'var(--warning)', format: (value) => String(value ?? 0) },
          ]}
          summary={`Attendance over the last ${data.trend.length} months: ${attended} days attended and ${late} late arrivals in total.`}
          table={{
            caption: 'Attendance by month',
            columns: ['Month', 'Days attended', 'Late arrivals', 'Average day'],
            rows: data.trend.map((point) => [
              longMonth(point.month),
              point.daysAttended,
              point.late,
              point.averageWorkedMinutes > 0 ? formatMinutes(point.averageWorkedMinutes) : '–',
            ]),
          }}
        />
      </div>
    </Card>
  );
}

function RequestRow({ request }: { request: LeaveItem }) {
  const status = leaveStatus(request.status);
  const session = sessionLabel(request.session);
  return (
    <li>
      <Link
        to={`/leave/requests/${request.id}`}
        className="flex items-center gap-3 px-5 py-3 transition-colors hover:bg-subtle"
      >
        <span aria-hidden="true" className="h-8 w-1 shrink-0 rounded-full" style={{ background: request.color }} />
        <span className="min-w-0 flex-1">
          <span className="block truncate text-base font-medium text-text">{request.leaveType}</span>
          <span className="block text-sm text-text-muted">
            {formatRange(request.startDate, request.endDate)} · {daysLabel(request.days)}
            {session && ` · ${session}`}
          </span>
        </span>
        <StatusBadge status={status.status} label={status.label} />
      </Link>
    </li>
  );
}

function RecentRequests({ data }: { data: EmployeeDashboard }) {
  const { leaveRequests, corrections } = data.pending;
  const waiting = [
    leaveRequests > 0 && `${leaveRequests} awaiting approval`,
    corrections > 0 && `${corrections} correction${corrections === 1 ? '' : 's'} pending`,
  ].filter(Boolean);
  return (
    <Card
      title="Recent leave requests"
      description={waiting.length > 0 ? waiting.join(' · ') : 'Nothing waiting for approval'}
      actions={<CardLink to="/leave">All requests</CardLink>}
      flush
    >
      {data.recentRequests.length === 0 ? (
        <EmptyState
          icon={CalendarPlus}
          title="No leave requests yet"
          description="Requests you submit appear here with their approval status."
          action={
            <Button asChild variant="secondary" size="sm">
              <Link to="/leave/apply">Apply for leave</Link>
            </Button>
          }
        />
      ) : (
        <ul className="divide-y divide-border py-1">
          {data.recentRequests.map((request) => (
            <RequestRow key={request.id} request={request} />
          ))}
        </ul>
      )}
    </Card>
  );
}

type StepState = 'done' | 'current' | 'upcoming';

/** Submitted → manager → HR for the most recent pending request. */
function ApprovalProgress({ request }: { request: LeaveItem }) {
  const atHr = request.status === 'PENDING_HR';
  const steps: { label: string; detail: string; state: StepState }[] = [
    { label: 'Submitted', detail: formatDateTime(request.submittedAt), state: 'done' },
    { label: 'Manager review', detail: atHr ? 'Approved' : 'In review', state: atHr ? 'done' : 'current' },
    { label: 'HR review', detail: atHr ? 'In review' : 'Next', state: atHr ? 'current' : 'upcoming' },
  ];
  return (
    <Card
      title="Approval progress"
      description={`${request.leaveType}, ${formatRange(request.startDate, request.endDate)}`}
      actions={<CardLink to={`/leave/requests/${request.id}`}>Open</CardLink>}
    >
      <ol className="flex flex-col">
        {steps.map((step, index) => (
          <li key={step.label} className="relative flex gap-3 pb-4 last:pb-0">
            {index < steps.length - 1 && (
              <span
                aria-hidden="true"
                className={cn('absolute top-6 bottom-0 left-[11px] w-0.5 rounded-full', step.state === 'done' ? 'bg-accent' : 'bg-border')}
              />
            )}
            <span
              aria-hidden="true"
              className={cn(
                'flex size-6 shrink-0 items-center justify-center rounded-full border-2',
                step.state === 'done' && 'border-accent bg-accent text-accent-fg',
                step.state === 'current' && 'border-accent bg-surface',
                step.state === 'upcoming' && 'border-border bg-surface',
              )}
            >
              {step.state === 'done' ? (
                <Check className="size-3.5" />
              ) : (
                step.state === 'current' && <span className="size-2 rounded-full bg-accent" />
              )}
            </span>
            <div className="min-w-0 pt-0.5">
              <p className={cn('text-base font-medium', step.state === 'upcoming' ? 'text-text-muted' : 'text-text')}>
                {step.label}
                <span className="sr-only">{step.state === 'done' ? ' (complete)' : step.state === 'current' ? ' (current step)' : ' (not started)'}</span>
              </p>
              <p className="text-sm text-text-muted">{step.detail}</p>
            </div>
          </li>
        ))}
      </ol>
    </Card>
  );
}

function Notifications({ data }: { data: EmployeeDashboard }) {
  return (
    <Card
      title={
        <span className="flex items-center gap-2">
          Notifications
          {data.unreadNotifications > 0 && <Badge tone="accent">{data.unreadNotifications} unread</Badge>}
        </span>
      }
      actions={<CardLink to="/notifications">View all</CardLink>}
      flush
    >
      {data.notifications.length === 0 ? (
        <EmptyState icon={Bell} title="No notifications yet" description="Updates about your requests and approvals will appear here." />
      ) : (
        <ul className="divide-y divide-border py-1">
          {data.notifications.map((notification) => {
            const link = safeInternalPath(notification.link);
            return (
              <li key={notification.id} className="px-5 py-3">
                {link ? (
                  <Link to={link} className="group flex rounded-md">
                    <NotificationSummary notification={notification} compact />
                  </Link>
                ) : (
                  <NotificationSummary notification={notification} compact />
                )}
              </li>
            );
          })}
        </ul>
      )}
    </Card>
  );
}

export function MyDayView() {
  const query = useDashboard('employee');
  if (query.isPending) {
    return <ViewSkeleton blocks={['h-56 lg:col-span-7', 'h-56 lg:col-span-5', 'h-80 lg:col-span-7', 'h-80 lg:col-span-5']} />;
  }
  if (query.isError) {
    return <ErrorState title="Your dashboard could not be loaded" message={query.error.message} onRetry={() => void query.refetch()} />;
  }
  const data = query.data;
  const pending = data.recentRequests.find((request) => isPending(request.status));
  return (
    <div className="grid gap-5 lg:grid-cols-12">
      <div className="flex min-w-0 flex-col gap-5 lg:col-span-7">
        <TodayCard today={data.today} receivedAt={query.dataUpdatedAt} />
        <Attendance data={data} />
        <RecentRequests data={data} />
      </div>
      <div className="flex min-w-0 flex-col gap-5 lg:col-span-5">
        <Balances balances={data.balances} year={data.today.workDate.slice(0, 4)} />
        {pending && <ApprovalProgress request={pending} />}
        <Card title="Upcoming holidays" actions={<CardLink to="/holidays">Calendar</CardLink>}>
          <HolidayList holidays={data.upcomingHolidays} />
        </Card>
        <Notifications data={data} />
      </div>
    </div>
  );
}
