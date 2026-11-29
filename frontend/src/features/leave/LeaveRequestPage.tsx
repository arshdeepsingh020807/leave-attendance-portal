import { useState, type ReactNode } from 'react';
import { ArrowLeft, Ban, Check, Scissors, X } from 'lucide-react';
import { Link, useParams } from 'react-router';
import { recordPaths } from '@/app/navigation';
import { NotFoundPage } from '@/app/pages';
import { useCurrentUser } from '@/auth/AuthProvider';
import { Avatar } from '@/components/ui/Avatar';
import { Button } from '@/components/ui/Button';
import { Card, PageHeader, Skeleton } from '@/components/ui/Card';
import { Alert, ErrorState } from '@/components/ui/EmptyState';
import { Timeline, type TimelineItem } from '@/components/ui/Timeline';
import { useToast } from '@/components/ui/Toast';
import { ApiError } from '@/lib/api';
import { formatDateTime } from '@/lib/format';
import { useLeaveAction, useLeaveRequest, type LeaveDetail, type TimelineEntry } from './api';
import { ActionDialog, type ActionKind } from './ActionDialog';
import { formatDays, formatRange, LeaveStatusBadge, SESSION_LABELS, TypeName } from './display';
import { leavePaths } from './paths';

const ROLE_NAMES: Record<TimelineEntry['actingRole'], string> = {
  EMPLOYEE: 'employee',
  MANAGER: 'manager',
  HR: 'HR',
  ADMIN_AS_HR: 'administrator acting as HR',
  SYSTEM: 'system',
};

function entryTitle(entry: TimelineEntry): string {
  const who = entry.actor?.name ?? 'LeaveDesk';
  const role = ROLE_NAMES[entry.actingRole];
  switch (entry.action) {
    case 'SUBMIT':
      return `Submitted by ${who}`;
    case 'APPROVE':
      return `Approved by ${who} (${role})`;
    case 'REJECT':
      return `Rejected by ${who} (${role})`;
    case 'CANCEL':
      return entry.actingRole === 'SYSTEM' ? 'Cancelled automatically' : `Cancelled by ${who}`;
    case 'CURTAIL':
      return `Shortened by ${who} (${role})`;
    case 'REQUOTE':
      return 'Recalculated after a holiday change';
    default:
      return `${entry.action.charAt(0)}${entry.action.slice(1).toLowerCase()} by ${who}`;
  }
}

const TONES: Record<string, TimelineItem['tone']> = { SUBMIT: 'accent', APPROVE: 'success', REJECT: 'danger' };

function timelineItems(detail: LeaveDetail): TimelineItem[] {
  return detail.timeline.map((entry, index) => ({
    id: index,
    title: entryTitle(entry),
    time: entry.at,
    timeLabel: formatDateTime(entry.at),
    tone: TONES[entry.action] ?? 'neutral',
    meta: entry.fromStatus !== entry.toStatus ? <LeaveStatusBadge status={entry.toStatus} /> : undefined,
    description: entry.remarks ? <p className="whitespace-pre-line">“{entry.remarks}”</p> : undefined,
  }));
}

const NEXT_STEP: Partial<Record<LeaveDetail['status'], string>> = {
  PENDING_MANAGER: 'Next: the reporting manager reviews the request, then HR.',
  PENDING_HR: 'Next: HR gives the final decision.',
};

function Field({ label, children, wide }: { label: string; children: ReactNode; wide?: boolean }) {
  return (
    <div className={wide ? 'min-w-0 sm:col-span-2' : 'min-w-0'}>
      <dt className="text-sm text-text-muted">{label}</dt>
      <dd className="mt-0.5 text-base text-text">{children}</dd>
    </div>
  );
}

function BalanceImpact({ detail }: { detail: LeaveDetail }) {
  const balance = detail.balance;
  if (!balance) return <p className="text-base text-text-muted">{detail.leaveType.name} has no balance for {detail.startDate.slice(0, 4)}.</p>;
  const effect: Partial<Record<LeaveDetail['status'], string>> = {
    PENDING_MANAGER: `${formatDays(detail.days)} are reserved while the request is pending.`,
    PENDING_HR: `${formatDays(detail.days)} are reserved while the request is pending.`,
    APPROVED: `${formatDays(detail.days)} were deducted when HR approved the request.`,
  };
  const rows: [string, number | null][] = [
    ['Allocated', balance.allocated],
    ['Carried forward', balance.carried],
    ['Adjustments', balance.adjusted],
    ['Used', balance.used],
    ['Pending', balance.pending],
    ['Available', balance.available],
  ];
  return (
    <>
      <p className="mb-3 text-base text-text-muted">
        {effect[detail.status] ?? 'This request no longer holds any days.'}
      </p>
      <dl className="divide-y divide-border">
        {rows.map(([label, value]) => (
          <div key={label} className="flex justify-between gap-3 py-1.5 text-base">
            <dt className="text-text-muted">{label}</dt>
            <dd className={label === 'Available' ? 'font-semibold text-text tabular-nums' : 'text-text tabular-nums'}>
              {value === null ? 'Not tracked' : formatDays(value)}
            </dd>
          </div>
        ))}
      </dl>
      <p className="mt-2 text-sm text-text-muted">{detail.leaveType.name} in {balance.year}</p>
    </>
  );
}

function RequestView({ detail, onReload }: { detail: LeaveDetail; onReload: () => void }) {
  const user = useCurrentUser();
  const toast = useToast();
  const action = useLeaveAction(detail.id);
  const [dialog, setDialog] = useState<ActionKind | null>(null);
  const [stale, setStale] = useState<string | null>(null);
  const own = detail.employee.id === user.employeeId;
  const allowed = new Set(detail.allowedActions);
  const shortened = detail.originalEndDate !== detail.endDate;

  const done: Record<ActionKind, string> = {
    approve: 'Leave approved',
    reject: 'Leave rejected',
    cancel: 'Leave request cancelled',
    curtail: 'Leave shortened',
  };

  const actions = (
    <>
      {allowed.has('REJECT') && (
        <Button variant="secondary" onClick={() => setDialog('reject')}>
          <X aria-hidden="true" />
          Reject
        </Button>
      )}
      {allowed.has('APPROVE') && (
        <Button onClick={() => setDialog('approve')}>
          <Check aria-hidden="true" />
          Approve
        </Button>
      )}
      {allowed.has('CURTAIL') && (
        <Button variant="secondary" onClick={() => setDialog('curtail')}>
          <Scissors aria-hidden="true" />
          Shorten leave
        </Button>
      )}
      {allowed.has('CANCEL') && (
        <Button variant="secondary" onClick={() => setDialog('cancel')}>
          <Ban aria-hidden="true" />
          Cancel request
        </Button>
      )}
    </>
  );

  return (
    <>
      <PageHeader
        breadcrumbs={
          <Link to={own ? leavePaths.mine : '/approvals'} className="mb-1 inline-flex items-center gap-1 self-start text-sm text-text-muted hover:text-text">
            <ArrowLeft aria-hidden="true" className="size-3.5" />
            {own ? 'My leave' : 'Approvals'}
          </Link>
        }
        title={
          <span className="flex flex-wrap items-center gap-x-3 gap-y-1">
            {detail.leaveType.name}
            <LeaveStatusBadge status={detail.status} />
          </span>
        }
        description={`${formatRange(detail.startDate, detail.endDate)} · ${formatDays(detail.days)}${own ? '' : ` · ${detail.employee.name}`}`}
        actions={detail.allowedActions.length > 0 && !stale ? actions : undefined}
      />
      {stale && (
        <Alert tone="warning" className="mb-6">
          <span className="flex flex-wrap items-center justify-between gap-2">
            {stale} Reload to see the latest version before acting again.
            <Button
              size="sm"
              variant="secondary"
              onClick={() => {
                setStale(null);
                onReload();
              }}
            >
              Reload request
            </Button>
          </span>
        </Alert>
      )}
      <div className="grid items-start gap-6 lg:grid-cols-[minmax(0,1fr)_20rem]">
        <div className="flex min-w-0 flex-col gap-6">
          <Card title="Request details">
            <dl className="grid gap-x-6 gap-y-4 sm:grid-cols-2">
              <Field label="Employee" wide>
                <span className="flex items-center gap-3">
                  <Avatar name={detail.employee.name} />
                  <span className="min-w-0">
                    <Link to={recordPaths.employee(detail.employee.id)} className="font-medium hover:underline">
                      {detail.employee.name}
                    </Link>
                    <span className="block text-sm text-text-muted">
                      {detail.employee.employeeCode} · {detail.employee.department}
                    </span>
                  </span>
                </span>
              </Field>
              <Field label="Leave type">
                <TypeName type={detail.leaveType} />
              </Field>
              <Field label="Duration">{`${formatDays(detail.days)} · ${SESSION_LABELS[detail.session]}`}</Field>
              <Field label="Dates">{formatRange(detail.startDate, detail.endDate)}</Field>
              {shortened && <Field label="Originally until">{formatRange(detail.originalEndDate, detail.originalEndDate)}</Field>}
              <Field label="Submitted">{formatDateTime(detail.submittedAt)}</Field>
              {detail.decidedAt && <Field label="Decided">{formatDateTime(detail.decidedAt)}</Field>}
              <Field label="Reason" wide>
                <span className="whitespace-pre-line">{detail.reason}</span>
              </Field>
            </dl>
          </Card>
          <Card title="Approval history" description={NEXT_STEP[detail.status]}>
            <Timeline items={timelineItems(detail)} />
          </Card>
        </div>
        <Card title="Balance impact">
          <BalanceImpact detail={detail} />
        </Card>
      </div>
      <ActionDialog
        kind={dialog}
        request={{ employeeName: detail.employee.name, typeName: detail.leaveType.name, startDate: detail.startDate, endDate: detail.endDate }}
        onOpenChange={(open) => !open && setDialog(null)}
        onStale={setStale}
        onSubmit={async (body) => {
          await action.mutateAsync({ ...body, version: detail.version });
          toast.success(done[body.action], `${detail.leaveType.name}, ${formatRange(detail.startDate, detail.endDate)}`);
        }}
      />
    </>
  );
}

export function LeaveRequestPage() {
  const id = Number(useParams().id);
  const request = useLeaveRequest(id);
  if (!Number.isInteger(id) || (request.error instanceof ApiError && request.error.status === 404)) return <NotFoundPage />;
  if (request.isPending) {
    return (
      <div className="flex flex-col gap-6" aria-busy="true">
        <Skeleton className="h-14 w-72" />
        <div className="grid gap-6 lg:grid-cols-[minmax(0,1fr)_20rem]">
          <Skeleton className="h-96" />
          <Skeleton className="h-64" />
        </div>
      </div>
    );
  }
  if (request.isError) {
    return (
      <Card>
        <ErrorState
          title={request.error instanceof ApiError && request.error.status === 403 ? 'You cannot view this request' : 'The request could not be loaded'}
          message={request.error.message}
          onRetry={() => void request.refetch()}
        />
      </Card>
    );
  }
  return <RequestView key={request.data.version} detail={request.data} onReload={() => void request.refetch()} />;
}
