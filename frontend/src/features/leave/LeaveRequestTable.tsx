import { useState, type ReactNode } from 'react';
import { Ban, Eye, MoreHorizontal } from 'lucide-react';
import { Link, useNavigate } from 'react-router';
import { recordPaths } from '@/app/navigation';
import { Button, IconButton } from '@/components/ui/Button';
import { DataTable, type Column, type SortState } from '@/components/ui/DataTable';
import { ConfirmDialog } from '@/components/ui/Dialog';
import { DateInput } from '@/components/ui/Input';
import { Menu, MenuContent, MenuItem, MenuTrigger } from '@/components/ui/Menu';
import { Select } from '@/components/ui/Select';
import { useToast } from '@/components/ui/Toast';
import { api } from '@/lib/api';
import { formatRelative } from '@/lib/format';
import {
  LEAVE_STATUSES,
  useInvalidateLeave,
  useLeaveRequests,
  useLeaveTypes,
  type LeaveDetail,
  type LeaveItem,
  type LeaveListParams,
  type LeaveStatus,
} from './api';
import { canCancel, formatDays, formatRange, LeaveStatusBadge, SESSION_LABELS, statusLabel, TypeName } from './display';
import { leavePaths } from './paths';

const ALL = 'all';

interface Filters {
  status: LeaveStatus | undefined;
  leaveTypeId: number | undefined;
  from: string;
  to: string;
}

const NO_FILTERS: Filters = { status: undefined, leaveTypeId: undefined, from: '', to: '' };

/** Cancels with the latest version; the server re-checks that cancelling is still allowed. */
function useCancelLeave() {
  const toast = useToast();
  const invalidate = useInvalidateLeave();
  return async (id: number, version?: number) => {
    const current = version ?? (await api.get<LeaveDetail>(`/api/leave-requests/${id}`)).version;
    const detail = await api.post<LeaveDetail>(`/api/leave-requests/${id}/cancel`, { version: current });
    await invalidate();
    toast.success('Leave request cancelled', `${detail.leaveType.name}, ${formatRange(detail.startDate, detail.endDate)}`);
  };
}

function RowActions({ item, cancellable, onCancel }: { item: LeaveItem; cancellable: boolean; onCancel: () => void }) {
  const navigate = useNavigate();
  return (
    <Menu>
      <MenuTrigger asChild>
        <IconButton aria-label={`Actions for request ${item.id}`} size="sm" icon={<MoreHorizontal aria-hidden="true" />} />
      </MenuTrigger>
      <MenuContent>
        <MenuItem onSelect={() => void navigate(leavePaths.request(item.id))}>
          <Eye aria-hidden="true" />
          View details
        </MenuItem>
        {cancellable && (
          <MenuItem onSelect={onCancel} className="text-danger-text [&_svg]:text-danger-text">
            <Ban aria-hidden="true" />
            Cancel request
          </MenuItem>
        )}
      </MenuContent>
    </Menu>
  );
}

interface LeaveRequestTableProps {
  scope: LeaveListParams['scope'];
  caption: string;
  /** Shown when there are no requests at all (no filters applied). */
  empty: { title: string; description: string; action?: ReactNode };
}

export function LeaveRequestTable({ scope, caption, empty }: LeaveRequestTableProps) {
  const [filters, setFilters] = useState<Filters>(NO_FILTERS);
  const [sort, setSort] = useState<SortState>({ key: 'submittedAt', direction: 'desc' });
  const [page, setPage] = useState(0);
  const [size, setSize] = useState(20);
  const [cancelling, setCancelling] = useState<LeaveItem | null>(null);
  const types = useLeaveTypes();
  const cancel = useCancelLeave();
  const filtered = filters.status !== undefined || filters.leaveTypeId !== undefined || Boolean(filters.from || filters.to);
  const list = useLeaveRequests({
    scope,
    page,
    size,
    sort: `${sort.key},${sort.direction}`,
    status: filters.status,
    leaveTypeId: filters.leaveTypeId,
    from: filters.from || undefined,
    to: filters.to || undefined,
  });

  const update = (change: Partial<Filters>) => {
    setFilters((current) => ({ ...current, ...change }));
    setPage(0);
  };

  const columns: Column<LeaveItem>[] = [
    ...(scope === 'mine'
      ? []
      : [
          {
            id: 'employee',
            header: 'Employee',
            cell: (row: LeaveItem) => (
              <div className="min-w-36">
                <Link to={recordPaths.employee(row.employee.id)} className="font-medium text-text hover:underline">
                  {row.employee.name}
                </Link>
                <p className="text-sm text-text-muted">{row.employee.department}</p>
              </div>
            ),
          },
        ]),
    { id: 'type', header: 'Leave type', cell: (row) => <TypeName type={row.leaveType} className="max-w-48" /> },
    {
      id: 'dates',
      header: 'Dates',
      sortKey: 'startDate',
      cell: (row) => (
        <div className="whitespace-nowrap">
          <Link to={leavePaths.request(row.id)} className="font-medium text-text hover:underline">
            {formatRange(row.startDate, row.endDate)}
          </Link>
          {row.session !== 'FULL_DAY' && <p className="text-sm text-text-muted">{SESSION_LABELS[row.session]}</p>}
        </div>
      ),
    },
    { id: 'days', header: 'Days', align: 'right', cell: (row) => <span className="whitespace-nowrap tabular-nums">{formatDays(row.days)}</span> },
    { id: 'status', header: 'Status', sortKey: 'status', cell: (row) => <LeaveStatusBadge status={row.status} /> },
    {
      id: 'submitted',
      header: 'Submitted',
      sortKey: 'submittedAt',
      className: 'whitespace-nowrap text-text-muted',
      cell: (row) => <time dateTime={row.submittedAt}>{formatRelative(row.submittedAt)}</time>,
    },
    {
      id: 'actions',
      header: 'Actions',
      align: 'right',
      className: 'w-12 [&>span]:sr-only',
      cell: (row) => (
        <RowActions item={row} cancellable={scope === 'mine' && canCancel(row)} onCancel={() => setCancelling(row)} />
      ),
    },
  ];

  const typeOptions = [{ value: ALL, label: 'All leave types' }, ...(types.data ?? []).map((type) => ({ value: String(type.id), label: type.name }))];
  const statusOptions = [{ value: ALL, label: 'All statuses' }, ...LEAVE_STATUSES.map((status) => ({ value: status, label: statusLabel(status) }))];

  return (
    <>
      <DataTable
        caption={caption}
        columns={columns}
        rows={list.data?.items}
        rowKey={(row) => row.id}
        loading={list.isFetching}
        error={list.error}
        onRetry={() => void list.refetch()}
        sort={sort}
        onSortChange={(next) => {
          setSort(next);
          setPage(0);
        }}
        toolbar={
          <div className="flex w-full flex-wrap items-center gap-2">
            <Select
              aria-label="Filter by status"
              className="w-full sm:w-44"
              options={statusOptions}
              value={filters.status ?? ALL}
              onValueChange={(value) => update({ status: value === ALL ? undefined : (value as LeaveStatus) })}
            />
            <Select
              aria-label="Filter by leave type"
              className="w-full sm:w-44"
              options={typeOptions}
              value={filters.leaveTypeId === undefined ? ALL : String(filters.leaveTypeId)}
              onValueChange={(value) => update({ leaveTypeId: value === ALL ? undefined : Number(value) })}
            />
            <div className="flex w-full items-center gap-2 sm:w-auto">
              <DateInput aria-label="From date" className="min-w-0 flex-1 sm:w-40 sm:flex-none" value={filters.from} max={filters.to || undefined} onChange={(event) => update({ from: event.target.value })} />
              <span aria-hidden="true" className="text-text-subtle">
                –
              </span>
              <DateInput aria-label="To date" className="min-w-0 flex-1 sm:w-40 sm:flex-none" value={filters.to} min={filters.from || undefined} onChange={(event) => update({ to: event.target.value })} />
            </div>
            {filtered && (
              <Button variant="ghost" onClick={() => update(NO_FILTERS)}>
                Clear filters
              </Button>
            )}
          </div>
        }
        pagination={
          list.data && {
            page: list.data.page,
            size: list.data.size,
            totalItems: list.data.totalItems,
            totalPages: list.data.totalPages,
            onPageChange: setPage,
            onSizeChange: (next) => {
              setSize(next);
              setPage(0);
            },
          }
        }
        empty={
          filtered
            ? { title: 'No requests match these filters', description: 'Try a different status, leave type or date range.' }
            : empty
        }
      />
      <ConfirmDialog
        open={cancelling !== null}
        onOpenChange={(open) => !open && setCancelling(null)}
        title="Cancel this leave request?"
        description={
          cancelling &&
          `${cancelling.leaveType.name}, ${formatRange(cancelling.startDate, cancelling.endDate)} (${formatDays(cancelling.days)}). The days go back to your balance and your approvers are told. This cannot be undone.`
        }
        confirmLabel="Cancel request"
        cancelLabel="Keep request"
        onConfirm={() => cancelling && cancel(cancelling.id)}
      />
    </>
  );
}
