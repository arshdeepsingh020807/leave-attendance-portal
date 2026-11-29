import { useState } from 'react';
import { useQuery } from '@tanstack/react-query';
import { Check, ClipboardCheck, Users, X } from 'lucide-react';
import { Link } from 'react-router';
import { usePermission } from '@/auth/AuthProvider';
import { Avatar } from '@/components/ui/Avatar';
import { Badge } from '@/components/ui/Badge';
import { Button } from '@/components/ui/Button';
import { Card, PageHeader, Skeleton } from '@/components/ui/Card';
import { EmptyState, ErrorState } from '@/components/ui/EmptyState';
import { Tabs, TabsContent, TabsList, TabsTrigger } from '@/components/ui/Tabs';
import { useToast } from '@/components/ui/Toast';
import { api } from '@/lib/api';
import { formatRelative } from '@/lib/format';
import { queryKeys } from '@/lib/query';
import { cn } from '@/lib/utils';
import { ActionDialog, isStale } from '@/features/leave/ActionDialog';
import { useInvalidateLeave, type LeaveActionBody, type LeaveDetail, type LeaveItem, type LeaveStatus } from '@/features/leave/api';
import { formatDays, formatRange, LeaveStatusBadge, SESSION_LABELS, TypeName } from '@/features/leave/display';
import { LeaveRequestTable } from '@/features/leave/LeaveRequestTable';
import { leavePaths } from '@/features/leave/paths';

type Stage = 'MANAGER' | 'HR';

interface QueueItem {
  request: LeaveItem;
  stage: Stage;
  overlaps: { employeeName: string; startDate: string; endDate: string; status: LeaveStatus }[];
}

interface Queue {
  items: QueueItem[];
  count: number;
}

const useQueue = () => useQuery({ queryKey: queryKeys.leave.queue, queryFn: () => api.get<Queue>('/api/approvals/queue') });

const STAGE_LABELS: Record<Stage, string> = { MANAGER: 'Manager stage', HR: 'HR stage' };

/** Fetches the current version first: the queue lists requests without it, and the server rejects stale versions. */
async function act(id: number, body: LeaveActionBody) {
  const { version } = await api.get<LeaveDetail>(`/api/leave-requests/${id}`);
  const { action, ...rest } = body;
  return api.post<LeaveDetail>(`/api/leave-requests/${id}/${action}`, { ...rest, version });
}

function QueueCard({ item, onReject }: { item: QueueItem; onReject: () => void }) {
  const toast = useToast();
  const invalidate = useInvalidateLeave();
  const [approving, setApproving] = useState(false);
  const { request } = item;

  const approve = async () => {
    if (approving) return;
    setApproving(true);
    try {
      await act(request.id, { action: 'approve' });
      toast.success('Leave approved', `${request.employee.name} · ${request.leaveType.name}, ${formatRange(request.startDate, request.endDate)}`);
      await invalidate();
    } catch (error) {
      toast.error('Could not approve', error instanceof Error ? error.message : undefined);
      if (isStale(error)) await invalidate();
      setApproving(false);
    }
  };

  return (
    <li className="rounded-lg border border-border bg-surface shadow-1">
      <div className="flex flex-col gap-4 p-4 sm:flex-row sm:items-start sm:justify-between sm:p-5">
        <div className="flex min-w-0 gap-3">
          <Avatar name={request.employee.name} />
          <div className="min-w-0">
            <p className="flex flex-wrap items-center gap-x-2 gap-y-1">
              <span className="font-semibold text-text">{request.employee.name}</span>
              <Badge tone={item.stage === 'HR' ? 'info' : 'accent'}>{STAGE_LABELS[item.stage]}</Badge>
            </p>
            <p className="text-sm text-text-muted">
              {request.employee.employeeCode} · {request.employee.department}
            </p>
            <div className="mt-2 flex flex-wrap items-center gap-x-3 gap-y-1 text-base text-text">
              <TypeName type={request.leaveType} />
              <span aria-hidden="true" className="hidden text-text-subtle sm:inline">
                ·
              </span>
              <span className="whitespace-nowrap">{formatRange(request.startDate, request.endDate)}</span>
              <span aria-hidden="true" className="hidden text-text-subtle sm:inline">
                ·
              </span>
              <span className="whitespace-nowrap tabular-nums">
                {formatDays(request.days)}
                {request.session !== 'FULL_DAY' && `, ${SESSION_LABELS[request.session].toLowerCase()}`}
              </span>
            </div>
            <p className="mt-1 text-sm text-text-muted">
              Submitted <time dateTime={request.submittedAt}>{formatRelative(request.submittedAt)}</time>
            </p>
          </div>
        </div>
        <div className="grid shrink-0 grid-cols-3 gap-2 sm:flex">
          <Button variant="ghost" asChild>
            <Link to={leavePaths.request(request.id)} aria-label={`View request from ${request.employee.name}`}>
              View
            </Link>
          </Button>
          <Button variant="secondary" disabled={approving} onClick={onReject} aria-label={`Reject request from ${request.employee.name}`}>
            <X aria-hidden="true" />
            Reject
          </Button>
          <Button loading={approving} onClick={() => void approve()} aria-label={`Approve request from ${request.employee.name}`}>
            {!approving && <Check aria-hidden="true" />}
            Approve
          </Button>
        </div>
      </div>
      {item.overlaps.length > 0 && (
        <div className="border-t border-warning/30 bg-warning-soft px-4 py-3 text-sm text-warning-text sm:px-5">
          <p className="flex items-center gap-2 font-medium">
            <Users aria-hidden="true" className="size-4 shrink-0" />
            {item.overlaps.length === 1 ? '1 teammate is' : `${item.overlaps.length} teammates are`} also off during these dates
          </p>
          <ul className="mt-1.5 flex flex-col gap-1 pl-6">
            {item.overlaps.map((overlap) => (
              <li key={`${overlap.employeeName}-${overlap.startDate}`} className="flex flex-wrap items-center gap-x-2 gap-y-1">
                <span className="font-medium">{overlap.employeeName}</span>
                <span>{formatRange(overlap.startDate, overlap.endDate)}</span>
                <LeaveStatusBadge status={overlap.status} />
              </li>
            ))}
          </ul>
        </div>
      )}
    </li>
  );
}

function QueueView() {
  const [stage, setStage] = useState<Stage | 'ALL'>('ALL');
  const [rejecting, setRejecting] = useState<LeaveItem | null>(null);
  const toast = useToast();
  const invalidate = useInvalidateLeave();
  const queue = useQueue();

  if (queue.isPending) {
    return (
      <div className="flex flex-col gap-3" aria-busy="true">
        {Array.from({ length: 3 }, (_, index) => (
          <Skeleton key={index} className="h-32" />
        ))}
      </div>
    );
  }
  if (queue.isError) {
    return (
      <Card>
        <ErrorState message={queue.error.message} onRetry={() => void queue.refetch()} />
      </Card>
    );
  }
  const { items, count } = queue.data;
  if (items.length === 0) {
    return (
      <Card>
        <EmptyState icon={ClipboardCheck} title="You are all caught up" description="Leave requests waiting for your decision appear here, oldest first." />
      </Card>
    );
  }
  const counts = { ALL: items.length, MANAGER: items.filter((i) => i.stage === 'MANAGER').length, HR: items.filter((i) => i.stage === 'HR').length };
  const shown = stage === 'ALL' ? items : items.filter((item) => item.stage === stage);
  const chips = (['ALL', 'MANAGER', 'HR'] as const).filter((value) => value === 'ALL' || counts[value] > 0);

  return (
    <>
      {chips.length > 2 && (
        <div role="group" aria-label="Filter by stage" className="mb-4 flex flex-wrap gap-2">
          {chips.map((value) => (
            <button
              key={value}
              type="button"
              aria-pressed={stage === value}
              onClick={() => setStage(value)}
              className={cn(
                'inline-flex h-8 items-center gap-2 rounded-full border px-3 text-sm font-medium transition-colors',
                stage === value ? 'border-accent bg-accent-soft text-accent-soft-text' : 'border-border bg-surface text-text-muted hover:bg-hover hover:text-text',
              )}
            >
              {value === 'ALL' ? 'All stages' : STAGE_LABELS[value]}
              <span className="tabular-nums">{counts[value]}</span>
            </button>
          ))}
        </div>
      )}
      <ul aria-label="Requests awaiting your decision" className="flex flex-col gap-3">
        {shown.map((item) => (
          <QueueCard key={item.request.id} item={item} onReject={() => setRejecting(item.request)} />
        ))}
      </ul>
      {count > items.length && (
        <p className="mt-4 text-sm text-text-muted">
          Showing the oldest {items.length} of {count} requests. Decide these to see the rest.
        </p>
      )}
      <ActionDialog
        kind={rejecting ? 'reject' : null}
        request={{
          employeeName: rejecting?.employee.name ?? '',
          typeName: rejecting?.leaveType.name ?? '',
          startDate: rejecting?.startDate ?? '',
          endDate: rejecting?.endDate ?? '',
        }}
        onOpenChange={(open) => !open && setRejecting(null)}
        onStale={(message) => {
          toast.error('The request changed', `${message} The queue has been refreshed.`);
          void invalidate();
        }}
        onSubmit={async (body) => {
          if (!rejecting) return;
          await act(rejecting.id, body);
          toast.success('Leave rejected', `${rejecting.employee.name} · ${rejecting.leaveType.name}`);
          await invalidate();
        }}
      />
    </>
  );
}

export function ApprovalsPage() {
  const canSeeTeam = usePermission('TEAM_VIEW');
  const canSeeAll = usePermission('LEAVE_VIEW_ALL');
  const [tab, setTab] = useState('queue');
  const queue = useQueue();
  return (
    <>
      <PageHeader title="Approvals" description="Decide leave requests and keep an eye on who is away." />
      <Tabs value={tab} onValueChange={setTab}>
        <TabsList aria-label="Approval views" className="mb-1">
          <TabsTrigger value="queue">
            Awaiting decision
            {Boolean(queue.data?.count) && <span className="rounded-sm bg-subtle px-1.5 text-xs tabular-nums text-text-muted">{queue.data?.count}</span>}
          </TabsTrigger>
          {canSeeTeam && <TabsTrigger value="team">Team requests</TabsTrigger>}
          {canSeeAll && <TabsTrigger value="all">All requests</TabsTrigger>}
        </TabsList>
        <TabsContent value="queue">
          <QueueView />
        </TabsContent>
        {canSeeTeam && (
          <TabsContent value="team">
            <LeaveRequestTable
              scope="team"
              caption="Leave requests from your team"
              empty={{ title: 'No team requests yet', description: 'Requests from your direct reports appear here.' }}
            />
          </TabsContent>
        )}
        {canSeeAll && (
          <TabsContent value="all">
            <LeaveRequestTable
              scope="all"
              caption="All leave requests"
              empty={{ title: 'No leave requests yet', description: 'Requests from everyone in the organisation appear here.' }}
            />
          </TabsContent>
        )}
      </Tabs>
    </>
  );
}
