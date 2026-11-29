import { CalendarCheck, ClipboardCheck, History, TriangleAlert, Users } from 'lucide-react';
import { Link } from 'react-router';
import { Avatar } from '@/components/ui/Avatar';
import { StatusBadge } from '@/components/ui/Badge';
import { Card } from '@/components/ui/Card';
import { EmptyState, ErrorState } from '@/components/ui/EmptyState';
import { formatRelative } from '@/lib/format';
import { useDashboard, type Away, type ManagerDashboard } from './api';
import { ChartFrame } from './charts/ChartFrame';
import { dayMonth, daysLabel, formatNumber, formatRange, weekdayDate } from './format';
import { approvalAction, leaveStatus, sessionLabel } from './labels';
import { CardLink, SegmentedMeter, teamSegments, ViewSkeleton } from './widgets';

function TodayPanel({ data }: { data: ManagerDashboard }) {
  const { today } = data;
  return (
    <Card
      title="Team today"
      description={`${formatNumber(data.teamSize)} direct report${data.teamSize === 1 ? '' : 's'}`}
      actions={<CardLink to="/attendance/team">Team attendance</CardLink>}
    >
      {data.teamSize === 0 ? (
        <EmptyState
          icon={Users}
          title="No direct reports yet"
          description="When HR assigns people to you, their attendance and leave will appear here."
          className="py-6"
        />
      ) : (
        <>
          <SegmentedMeter segments={teamSegments(today)} label="Team status today" />
          <p className="mt-4 border-t border-border pt-3 text-sm text-text-muted">
            {today.late > 0 ? (
              <>
                <span className="font-medium text-text">{formatNumber(today.late)}</span> of those present arrived late today.
              </>
            ) : (
              'Nobody has arrived late today.'
            )}
          </p>
        </>
      )}
    </Card>
  );
}

function AwayRow({ away, showDates }: { away: Away; showDates: boolean }) {
  const session = sessionLabel(away.session);
  return (
    <li>
      <Link to={`/leave/requests/${away.requestId}`} className="flex items-center gap-3 px-5 py-2.5 transition-colors hover:bg-subtle">
        <Avatar name={away.name} size="sm" />
        <span className="min-w-0 flex-1">
          <span className="block truncate text-base text-text">{away.name}</span>
          <span className="block truncate text-sm text-text-muted">
            {away.leaveType}
            {showDates && ` · ${formatRange(away.startDate, away.endDate)}`}
            {session && ` · ${session}`}
          </span>
        </span>
        {away.status !== 'APPROVED' && <StatusBadge status="PENDING" label={leaveStatus(away.status).label} />}
      </Link>
    </li>
  );
}

function AwayPanel({ data }: { data: ManagerDashboard }) {
  const todayIds = new Set(data.onLeaveToday.map((away) => away.requestId));
  const later = data.onLeaveThisWeek.filter((away) => !todayIds.has(away.requestId));
  return (
    <Card title="Who's away" description="Approved leave this week" actions={<CardLink to="/calendar">Team calendar</CardLink>} flush>
      {data.onLeaveThisWeek.length === 0 ? (
        <EmptyState icon={CalendarCheck} title="Everyone is in this week" description="Approved leave for your team this week will appear here." />
      ) : (
        <div className="py-2">
          <h3 className="px-5 pt-1 pb-1 text-xs font-medium text-text-muted">Today</h3>
          {data.onLeaveToday.length === 0 ? (
            <p className="px-5 pb-2 text-sm text-text-muted">Nobody is on leave today.</p>
          ) : (
            <ul>
              {data.onLeaveToday.map((away) => (
                <AwayRow key={away.requestId} away={away} showDates={away.startDate !== away.endDate} />
              ))}
            </ul>
          )}
          {later.length > 0 && (
            <>
              <h3 className="mt-2 border-t border-border px-5 pt-3 pb-1 text-xs font-medium text-text-muted">Also this week</h3>
              <ul>
                {later.map((away) => (
                  <AwayRow key={away.requestId} away={away} showDates />
                ))}
              </ul>
            </>
          )}
        </div>
      )}
    </Card>
  );
}

function PendingPanel({ data }: { data: ManagerDashboard }) {
  const { count, items } = data.pendingApprovals;
  return (
    <Card
      title={
        <span className="flex items-center gap-2">
          Waiting for you
          <span className="rounded-md bg-subtle px-1.5 text-sm font-medium text-text-muted tabular-nums">{count}</span>
        </span>
      }
      description={count > items.length ? `Oldest ${items.length} of ${count} requests` : 'Leave requests awaiting your review'}
      actions={<CardLink to="/approvals">Review all</CardLink>}
      flush
    >
      {items.length === 0 ? (
        <EmptyState icon={ClipboardCheck} title="You are all caught up" description="New leave requests from your team will appear here." />
      ) : (
        <ul className="divide-y divide-border">
          {items.map((item) => (
            <li key={item.id}>
              <Link to={`/leave/requests/${item.id}`} className="flex items-center gap-3 px-5 py-3 transition-colors hover:bg-subtle">
                <Avatar name={item.employeeName} size="sm" />
                <span className="min-w-0 flex-1">
                  <span className="block truncate text-base font-medium text-text">{item.employeeName}</span>
                  <span className="block truncate text-sm text-text-muted">
                    {item.leaveType} · {formatRange(item.startDate, item.endDate)} · {daysLabel(item.days)}
                  </span>
                </span>
                <span className="shrink-0 text-xs text-text-subtle">{formatRelative(item.submittedAt)}</span>
              </Link>
            </li>
          ))}
        </ul>
      )}
    </Card>
  );
}

function OverlapPanel({ data }: { data: ManagerDashboard }) {
  if (data.overlaps.length === 0) return null;
  return (
    <section
      aria-labelledby="overlap-heading"
      className="rounded-lg border border-warning/40 bg-warning-soft p-4 sm:p-5"
    >
      <h2 id="overlap-heading" className="flex items-center gap-2 text-md font-semibold text-warning-text">
        <TriangleAlert aria-hidden="true" className="size-4" />
        Overlapping leave in the next 30 days
      </h2>
      <p className="mt-1 text-sm text-warning-text">
        Several people are away at the same time. Check cover before approving more leave for these dates.
      </p>
      <ul className="mt-3 grid gap-2 md:grid-cols-2">
        {data.overlaps.map((overlap) => (
          <li key={overlap.from} className="rounded-md border border-border bg-surface px-3 py-2.5">
            <p className="flex flex-wrap items-baseline justify-between gap-x-3 text-base font-medium text-text">
              {formatRange(overlap.from, overlap.to)}
              <span className="text-sm font-normal text-text-muted">Up to {overlap.peak} away</span>
            </p>
            <p className="mt-0.5 text-sm text-text-muted">
              {overlap.members.map((member, index) => (
                <span key={member.requestId}>
                  {index > 0 && ', '}
                  <Link to={`/leave/requests/${member.requestId}`} className="text-text hover:underline">
                    {member.name}
                  </Link>
                  {member.status !== 'APPROVED' && ' (pending)'}
                </span>
              ))}
            </p>
          </li>
        ))}
      </ul>
    </section>
  );
}

function TrendPanel({ data }: { data: ManagerDashboard }) {
  const rated = data.trend.filter((day) => day.rate !== null);
  const average = rated.length > 0 ? rated.reduce((sum, day) => sum + Number(day.rate), 0) / rated.length : null;
  const latest = rated.at(-1);
  const format = (value: number | null) => (value === null ? 'No one expected' : `${formatNumber(Math.round(value))}%`);
  return (
    <Card title="Attendance rate" description="Share of expected team members who came in, last 30 days">
      {rated.length === 0 ? (
        <EmptyState icon={Users} title="No attendance yet" description="The daily attendance rate appears once your team has working days on record." className="py-6" />
      ) : (
        <ChartFrame
          kind="line"
          data={rated}
          xKey="date"
          height={200}
          yDomain={[0, 100]}
          yTickFormatter={(value) => `${value}%`}
          tickFormatter={dayMonth}
          labelFormatter={weekdayDate}
          series={[{ key: 'rate', label: 'Attendance rate', color: 'var(--accent)', format }]}
          aside={
            <p className="text-sm text-text-muted">
              Average <span className="text-md font-semibold text-text">{format(average)}</span>
              {latest && <> · latest {format(Number(latest.rate))}</>}
            </p>
          }
          summary={`Team attendance rate over the last 30 days averaged ${format(average)}${latest ? `, latest ${format(Number(latest.rate))} on ${dayMonth(latest.date)}` : ''}.`}
          table={{
            caption: 'Team attendance by day',
            columns: ['Date', 'Attended', 'Absent', 'On leave', 'Rate'],
            rows: data.trend.map((day) => [weekdayDate(day.date), day.attended, day.absent, day.onLeave, day.rate === null ? '–' : format(day.rate)]),
          }}
        />
      )}
    </Card>
  );
}

function ActivityPanel({ data }: { data: ManagerDashboard }) {
  return (
    <Card title="Your recent decisions" flush>
      {data.recentActivity.length === 0 ? (
        <EmptyState icon={History} title="No decisions yet" description="Requests you approve or reject will be listed here." />
      ) : (
        <ul className="divide-y divide-border">
          {data.recentActivity.map((item) => {
            const status = leaveStatus(item.toStatus);
            return (
              <li key={`${item.requestId}-${item.createdAt}`}>
                <Link to={`/leave/requests/${item.requestId}`} className="flex items-start gap-3 px-5 py-3 transition-colors hover:bg-subtle">
                  <span className="min-w-0 flex-1">
                    <span className="block text-base text-text">
                      <span className="font-medium">{approvalAction(item.action)}</span> {item.employeeName}'s {item.leaveType.toLowerCase()}
                    </span>
                    {item.remarks && <span className="mt-0.5 block truncate text-sm text-text-muted">“{item.remarks}”</span>}
                    <span className="mt-0.5 block text-xs text-text-subtle">{formatRelative(item.createdAt)}</span>
                  </span>
                  <StatusBadge status={status.status} label={status.label} />
                </Link>
              </li>
            );
          })}
        </ul>
      )}
    </Card>
  );
}

export function TeamView() {
  const query = useDashboard('manager');
  if (query.isPending) {
    return <ViewSkeleton blocks={['h-48 lg:col-span-7', 'h-48 lg:col-span-5', 'h-72 lg:col-span-7', 'h-72 lg:col-span-5']} />;
  }
  if (query.isError) {
    return <ErrorState title="The team dashboard could not be loaded" message={query.error.message} onRetry={() => void query.refetch()} />;
  }
  const data = query.data;
  return (
    <div className="flex flex-col gap-5">
      <OverlapPanel data={data} />
      <div className="grid gap-5 lg:grid-cols-12">
        {/* Actionable items come first on narrow screens. */}
        <div className="flex min-w-0 flex-col gap-5 lg:order-last lg:col-span-5">
          <PendingPanel data={data} />
          <AwayPanel data={data} />
        </div>
        <div className="flex min-w-0 flex-col gap-5 lg:col-span-7">
          <TodayPanel data={data} />
          <TrendPanel data={data} />
          <ActivityPanel data={data} />
        </div>
      </div>
    </div>
  );
}
