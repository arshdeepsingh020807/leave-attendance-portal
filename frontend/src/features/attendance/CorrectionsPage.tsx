import { useState } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { Check, FilePenLine, X } from 'lucide-react';
import { useSearchParams } from 'react-router';
import { usePermission } from '@/auth/AuthProvider';
import { Avatar } from '@/components/ui/Avatar';
import { StatusBadge } from '@/components/ui/Badge';
import { Button } from '@/components/ui/Button';
import { PageHeader } from '@/components/ui/Card';
import { ConfirmDialog, Dialog } from '@/components/ui/Dialog';
import { DataTable, type Column, type SortState } from '@/components/ui/DataTable';
import { Alert } from '@/components/ui/EmptyState';
import { FormField } from '@/components/ui/FormField';
import { Textarea } from '@/components/ui/Input';
import { Select } from '@/components/ui/Select';
import { Tabs, TabsContent, TabsList, TabsTrigger } from '@/components/ui/Tabs';
import { useToast } from '@/components/ui/Toast';
import { api, ApiError } from '@/lib/api';
import { formatDate, formatRelative } from '@/lib/format';
import { queryKeys } from '@/lib/query';
import { useSingleFlight } from '@/lib/utils';
import { usePagedList, useToday, type Correction, type CorrectionStatus } from './api';
import { CorrectionDialog } from './CorrectionDialog';

const PAGE_SIZE = 20;
const sortParam = (sort: SortState) => `${sort.key},${sort.direction}`;

function Reason({ text }: { text: string }) {
  return (
    <span title={text} className="line-clamp-2 max-w-72 min-w-40 text-sm text-text-muted">
      {text}
    </span>
  );
}

const requestedTimes = (correction: Correction) => (
  <span className="tabular-nums whitespace-nowrap">
    {correction.checkIn}–{correction.checkOut}
  </span>
);

function useCorrectionsInvalidation() {
  const queryClient = useQueryClient();
  return () =>
    Promise.all([
      queryClient.invalidateQueries({ queryKey: queryKeys.corrections.all }),
      queryClient.invalidateQueries({ queryKey: queryKeys.attendance.all }),
    ]);
}

function MyCorrections() {
  const toast = useToast();
  const invalidate = useCorrectionsInvalidation();
  const [page, setPage] = useState(0);
  const [sort, setSort] = useState<SortState>({ key: 'workDate', direction: 'desc' });
  const [cancelling, setCancelling] = useState<Correction | null>(null);
  const params = { page, size: PAGE_SIZE, sort: sortParam(sort) };
  const list = usePagedList<Correction>(queryKeys.corrections.mine(params), '/api/attendance-corrections/mine', params);

  const cancel = async () => {
    if (!cancelling) return;
    try {
      await api.post(`/api/attendance-corrections/${cancelling.id}/cancel`);
      toast.success('Correction cancelled', `Your request for ${formatDate(cancelling.workDate)} was withdrawn.`);
    } finally {
      await invalidate();
    }
  };

  const columns: Column<Correction>[] = [
    { id: 'date', header: 'Date', sortKey: 'workDate', cell: (row) => <span className="whitespace-nowrap">{formatDate(row.workDate)}</span> },
    { id: 'times', header: 'Requested times', cell: requestedTimes },
    { id: 'reason', header: 'Reason', cell: (row) => <Reason text={row.reason} /> },
    { id: 'status', header: 'Status', cell: (row) => <StatusBadge status={row.status} /> },
    {
      id: 'remarks',
      header: 'HR remarks',
      cell: (row) => (row.reviewRemarks ? <Reason text={row.reviewRemarks} /> : <span className="text-text-subtle">—</span>),
    },
    {
      id: 'submitted',
      header: 'Submitted',
      sortKey: 'createdAt',
      cell: (row) => <span className="whitespace-nowrap text-sm text-text-muted">{formatRelative(row.createdAt)}</span>,
    },
    {
      id: 'actions',
      header: 'Actions',
      align: 'right',
      cell: (row) =>
        row.status === 'PENDING' ? (
          <Button variant="ghost" size="sm" onClick={() => setCancelling(row)} aria-label={`Cancel correction for ${formatDate(row.workDate)}`}>
            Cancel
          </Button>
        ) : null,
    },
  ];

  return (
    <>
      <DataTable
        caption="My correction requests"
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
        pagination={list.data && { ...list.data, onPageChange: setPage }}
        empty={{ title: 'No correction requests', description: 'Requests you make to fix past attendance appear here.' }}
      />
      <ConfirmDialog
        open={cancelling !== null}
        onOpenChange={(open) => !open && setCancelling(null)}
        title="Cancel this correction?"
        description={cancelling ? `Your request to change ${formatDate(cancelling.workDate)} will be withdrawn. You can submit a new one later.` : ''}
        confirmLabel="Cancel request"
        cancelLabel="Keep request"
        onConfirm={cancel}
      />
    </>
  );
}

type Decision = { correction: Correction; action: 'approve' | 'reject' };

function ReviewDialog({ decision, onClose }: { decision: Decision | null; onClose: () => void }) {
  const toast = useToast();
  const invalidate = useCorrectionsInvalidation();
  const [remarks, setRemarks] = useState('');
  const [error, setError] = useState<string | null>(null);
  const [fieldError, setFieldError] = useState<string>();
  const [saving, setSaving] = useState(false);
  const reject = decision?.action === 'reject';

  const close = () => {
    setRemarks('');
    setError(null);
    setFieldError(undefined);
    onClose();
  };

  const submit = useSingleFlight(async () => {
    if (!decision) return;
    const text = remarks.trim();
    if (reject && !text) {
      setFieldError('Enter the reason for rejecting.');
      return;
    }
    setSaving(true);
    setError(null);
    try {
      const { correction } = decision;
      await api.post(`/api/attendance-corrections/${correction.id}/${decision.action}`, {
        remarks: text || null,
        version: correction.version,
      });
      toast.success(reject ? 'Correction rejected' : 'Correction approved', `${correction.employee.name} has been notified.`);
      await invalidate();
      close();
    } catch (failure) {
      if (failure instanceof ApiError && (failure.code === 'STALE_VERSION' || failure.code === 'INVALID_TRANSITION')) {
        setError('This request changed or was already reviewed since you opened it. The queue has been refreshed.');
        await invalidate();
      } else {
        setError(failure instanceof Error ? failure.message : 'The review could not be saved.');
      }
    } finally {
      setSaving(false);
    }
  });

  const correction = decision?.correction;
  return (
    <Dialog
      open={decision !== null}
      onOpenChange={(open) => !open && !saving && close()}
      title={reject ? 'Reject correction' : 'Approve correction'}
      description={
        correction &&
        `${correction.employee.name} asked to set ${formatDate(correction.workDate)} to ${correction.checkIn}–${correction.checkOut}.`
      }
      footer={
        <>
          <Button variant="secondary" disabled={saving} onClick={close}>
            Cancel
          </Button>
          <Button variant={reject ? 'danger' : 'primary'} loading={saving} onClick={() => void submit()}>
            {reject ? 'Reject' : 'Approve'}
          </Button>
        </>
      }
    >
      <div className="flex flex-col gap-4">
        {correction && (
          <blockquote className="rounded-md border-l-2 border-border-strong bg-subtle px-3 py-2 text-sm text-text-muted">
            {correction.reason}
          </blockquote>
        )}
        {!reject && (
          <p className="text-sm text-text-muted">
            Approving writes these times to the attendance record and recalculates late arrival, early departure and the day&apos;s
            status.
          </p>
        )}
        {error && <Alert tone="danger">{error}</Alert>}
        <FormField label="Remarks" required={reject} error={fieldError} hint={reject ? 'The employee sees these remarks.' : 'Optional.'}>
          <Textarea
            maxLength={1000}
            value={remarks}
            onChange={(event) => {
              setRemarks(event.target.value);
              setFieldError(undefined);
            }}
          />
        </FormField>
      </div>
    </Dialog>
  );
}

const STATUS_OPTIONS: { value: CorrectionStatus; label: string }[] = [
  { value: 'PENDING', label: 'Pending' },
  { value: 'APPROVED', label: 'Approved' },
  { value: 'REJECTED', label: 'Rejected' },
  { value: 'CANCELLED', label: 'Cancelled' },
];

function ReviewQueue() {
  const [status, setStatus] = useState<CorrectionStatus>('PENDING');
  const [page, setPage] = useState(0);
  const [sort, setSort] = useState<SortState>({ key: 'createdAt', direction: 'asc' });
  const [decision, setDecision] = useState<Decision | null>(null);
  const params = { status, page, size: PAGE_SIZE, sort: sortParam(sort) };
  const list = usePagedList<Correction>(queryKeys.corrections.queue(params), '/api/attendance-corrections/queue', params);

  const columns: Column<Correction>[] = [
    {
      id: 'employee',
      header: 'Employee',
      cell: (row) => (
        <span className="flex items-center gap-2.5">
          <Avatar name={row.employee.name} />
          <span className="min-w-0">
            <span className="block truncate font-medium">{row.employee.name}</span>
            <span className="block truncate text-sm text-text-muted">
              {row.employee.employeeCode} · {row.employee.department}
            </span>
          </span>
        </span>
      ),
    },
    { id: 'date', header: 'Date', sortKey: 'workDate', cell: (row) => <span className="whitespace-nowrap">{formatDate(row.workDate)}</span> },
    { id: 'times', header: 'Requested times', cell: requestedTimes },
    { id: 'reason', header: 'Reason', cell: (row) => <Reason text={row.reason} /> },
    {
      id: 'submitted',
      header: 'Submitted',
      sortKey: 'createdAt',
      cell: (row) => <span className="whitespace-nowrap text-sm text-text-muted">{formatRelative(row.createdAt)}</span>,
    },
    status === 'PENDING'
      ? {
          id: 'actions',
          header: 'Actions',
          align: 'right',
          cell: (row) => (
            <span className="inline-flex gap-1.5">
              <Button size="sm" variant="secondary" aria-label={`Reject correction for ${row.employee.name}`} onClick={() => setDecision({ correction: row, action: 'reject' })}>
                <X aria-hidden="true" />
                Reject
              </Button>
              <Button size="sm" aria-label={`Approve correction for ${row.employee.name}`} onClick={() => setDecision({ correction: row, action: 'approve' })}>
                <Check aria-hidden="true" />
                Approve
              </Button>
            </span>
          ),
        }
      : {
          id: 'outcome',
          header: 'Outcome',
          cell: (row) => (
            <span className="flex flex-col items-start gap-1">
              <StatusBadge status={row.status} />
              {row.reviewRemarks && <Reason text={row.reviewRemarks} />}
            </span>
          ),
        },
  ];

  return (
    <>
      <DataTable
        caption="Corrections to review"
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
          <Select
            aria-label="Status"
            className="w-40"
            value={status}
            onValueChange={(value) => {
              setStatus(value as CorrectionStatus);
              setPage(0);
            }}
            options={STATUS_OPTIONS}
          />
        }
        pagination={list.data && { ...list.data, onPageChange: setPage }}
        empty={
          status === 'PENDING'
            ? { title: 'Nothing to review', description: 'New correction requests from employees appear here.' }
            : { title: 'No corrections', description: 'No requests have this status.' }
        }
      />
      <ReviewDialog decision={decision} onClose={() => setDecision(null)} />
    </>
  );
}

export function CorrectionsPage() {
  const canReview = usePermission('ATTENDANCE_MANAGE');
  const today = useToday();
  const [params, setParams] = useSearchParams();
  const [creating, setCreating] = useState(false);
  const tab = canReview && params.get('tab') === 'review' ? 'review' : 'mine';

  return (
    <>
      <PageHeader
        title="Attendance corrections"
        description={canReview ? 'Request fixes to your own attendance and review requests from employees.' : 'Ask HR to fix the times of a past day.'}
        actions={
          <Button onClick={() => setCreating(true)}>
            <FilePenLine aria-hidden="true" />
            New correction
          </Button>
        }
      />
      {canReview ? (
        <Tabs value={tab} onValueChange={(value) => setParams(value === 'review' ? { tab: 'review' } : {}, { replace: true })}>
          <TabsList aria-label="Corrections" className="mb-4">
            <TabsTrigger value="mine">My requests</TabsTrigger>
            <TabsTrigger value="review">Review queue</TabsTrigger>
          </TabsList>
          <TabsContent value="mine" className="pt-0">
            <MyCorrections />
          </TabsContent>
          <TabsContent value="review" className="pt-0">
            <ReviewQueue />
          </TabsContent>
        </Tabs>
      ) : (
        <MyCorrections />
      )}
      <CorrectionDialog open={creating} onOpenChange={setCreating} today={today.data?.workDate} />
    </>
  );
}
