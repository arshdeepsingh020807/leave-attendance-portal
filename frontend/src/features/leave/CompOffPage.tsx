import { useState } from 'react';
import { zodResolver } from '@hookform/resolvers/zod';
import { keepPreviousData, useQuery, useQueryClient } from '@tanstack/react-query';
import { Check, X } from 'lucide-react';
import { useForm } from 'react-hook-form';
import { Link } from 'react-router';
import { z } from 'zod';
import { usePermission } from '@/auth/AuthProvider';
import { Badge, StatusBadge, type Status } from '@/components/ui/Badge';
import { Button } from '@/components/ui/Button';
import { Card, PageHeader } from '@/components/ui/Card';
import { DataTable, type Column } from '@/components/ui/DataTable';
import { ConfirmDialog, Dialog } from '@/components/ui/Dialog';
import { Alert } from '@/components/ui/EmptyState';
import { FormField } from '@/components/ui/FormField';
import { DateInput, Textarea } from '@/components/ui/Input';
import { TabNav } from '@/components/ui/Tabs';
import { useToast } from '@/components/ui/Toast';
import { api, ApiError, type PageResponse } from '@/lib/api';
import { formatRelative } from '@/lib/format';
import { applyServerErrors } from '@/lib/forms';
import { queryKeys } from '@/lib/query';
import { useSingleFlight } from '@/lib/utils';
import { formatDays, formatRange, todayIso } from './display';
import { LeaveTabs } from './LeaveTabs';
import { leavePaths } from './paths';

type CompOffStatus = 'PENDING' | 'APPROVED' | 'REJECTED' | 'CANCELLED';

interface CompOff {
  id: number;
  employee: { id: number; name: string; employeeCode: string; department: string };
  workDate: string;
  days: number;
  reason: string;
  status: CompOffStatus;
  reviewRemarks: string | null;
  reviewedAt: string | null;
  expiresOn: string | null;
  expired: boolean;
  createdAt: string;
  version: number;
}

const STATUS: Record<CompOffStatus, Status> = { PENDING: 'PENDING', APPROVED: 'APPROVED', REJECTED: 'REJECTED', CANCELLED: 'CANCELLED' };
const date = (iso: string) => formatRange(iso, iso);

function useCompOff(list: 'mine' | 'queue', page: number) {
  return useQuery({
    queryKey: queryKeys.leave.compOff(list, { page }),
    queryFn: () => api.get<PageResponse<CompOff>>(`/api/comp-off/${list}`, { page, size: 20 }),
    placeholderData: keepPreviousData,
  });
}

const requestSchema = z.object({
  workDate: z.string().min(1, 'Enter the date you worked.').refine((value) => value <= todayIso(), 'Choose a date that has passed.'),
  reason: z.string().trim().min(3, 'The reason must be 3 to 1000 characters.').max(1000, 'The reason must be 3 to 1000 characters.'),
});
type RequestValues = z.infer<typeof requestSchema>;

function RequestForm() {
  const toast = useToast();
  const queryClient = useQueryClient();
  const [formError, setFormError] = useState<string | null>(null);
  const form = useForm<RequestValues>({ resolver: zodResolver(requestSchema), defaultValues: { workDate: '', reason: '' } });
  const { errors, isSubmitting } = form.formState;

  const submit = useSingleFlight(async (values: RequestValues) => {
    setFormError(null);
    try {
      const created = await api.post<CompOff>('/api/comp-off', { workDate: values.workDate, reason: values.reason.trim() });
      await queryClient.invalidateQueries({ queryKey: queryKeys.leave.all });
      toast.success('Comp-off requested', `${formatDays(created.days)} for work on ${date(created.workDate)}. HR will review it.`);
      form.reset();
    } catch (error) {
      setFormError(applyServerErrors(error, form.setError, ['workDate', 'reason']));
    }
  });

  return (
    <Card
      title="Request comp-off"
      description="Worked on a weekend or holiday? Claim it here. A full day of work earns 1 day, at least half a day earns 0.5."
    >
      <form noValidate onSubmit={form.handleSubmit(submit)} className="flex flex-col gap-4">
        {formError && <Alert tone="danger">{formError}</Alert>}
        <FormField label="Date worked" required error={errors.workDate?.message} hint="Must have a completed attendance record.">
          <DateInput max={todayIso()} {...form.register('workDate')} />
        </FormField>
        <FormField label="Reason" required error={errors.reason?.message}>
          <Textarea rows={3} placeholder="For example: quarter-end close on Sunday" {...form.register('reason')} />
        </FormField>
        <div className="flex justify-end">
          <Button type="submit" loading={isSubmitting}>
            Submit request
          </Button>
        </div>
      </form>
    </Card>
  );
}

function StatusCell({ row }: { row: CompOff }) {
  return (
    <span className="flex flex-wrap items-center gap-1.5">
      <StatusBadge status={STATUS[row.status]} />
      {row.expired && <Badge tone="warning">Expired</Badge>}
    </span>
  );
}

function MyCompOff() {
  const toast = useToast();
  const queryClient = useQueryClient();
  const [page, setPage] = useState(0);
  const [withdrawing, setWithdrawing] = useState<CompOff | null>(null);
  const list = useCompOff('mine', page);

  const columns: Column<CompOff>[] = [
    { id: 'date', header: 'Date worked', className: 'whitespace-nowrap font-medium', cell: (row) => date(row.workDate) },
    { id: 'days', header: 'Days', align: 'right', className: 'whitespace-nowrap tabular-nums', cell: (row) => formatDays(row.days) },
    { id: 'status', header: 'Status', cell: (row) => <StatusCell row={row} /> },
    {
      id: 'expires',
      header: 'Use by',
      className: 'whitespace-nowrap text-text-muted',
      cell: (row) => (row.expiresOn ? date(row.expiresOn) : '—'),
    },
    { id: 'remarks', header: 'Reviewer remarks', className: 'min-w-48 text-text-muted', cell: (row) => row.reviewRemarks ?? '—' },
    {
      id: 'actions',
      header: 'Actions',
      align: 'right',
      className: '[&>span]:sr-only',
      cell: (row) =>
        row.status === 'PENDING' && (
          <Button variant="ghost" size="sm" onClick={() => setWithdrawing(row)}>
            Withdraw
          </Button>
        ),
    },
  ];

  return (
    <div className="grid items-start gap-6 lg:grid-cols-[22rem_minmax(0,1fr)]">
      <RequestForm />
      <div className="min-w-0">
        <DataTable
          caption="My comp-off requests"
          columns={columns}
          rows={list.data?.items}
          rowKey={(row) => row.id}
          loading={list.isFetching}
          error={list.error}
          onRetry={() => void list.refetch()}
          pagination={list.data && { ...list.data, onPageChange: setPage }}
          empty={{ title: 'No comp-off requests', description: 'Approved comp-off is credited to your compensatory leave balance.' }}
        />
      </div>
      <ConfirmDialog
        open={withdrawing !== null}
        onOpenChange={(open) => !open && setWithdrawing(null)}
        title="Withdraw this comp-off request?"
        description={withdrawing && `Your request for work on ${date(withdrawing.workDate)} will be cancelled. You can submit it again later.`}
        confirmLabel="Withdraw request"
        cancelLabel="Keep request"
        onConfirm={async () => {
          if (!withdrawing) return;
          await api.post(`/api/comp-off/${withdrawing.id}/cancel`, { version: withdrawing.version });
          await queryClient.invalidateQueries({ queryKey: queryKeys.leave.all });
          toast.success('Comp-off request withdrawn');
        }}
      />
    </div>
  );
}

function ReviewDialog({ target, onClose }: { target: { request: CompOff; decision: 'approve' | 'reject' } | null; onClose: () => void }) {
  const toast = useToast();
  const queryClient = useQueryClient();
  const [remarks, setRemarks] = useState('');
  const [error, setError] = useState<{ remarks?: string; form?: string }>({});
  const [pending, setPending] = useState(false);
  const reject = target?.decision === 'reject';

  const close = () => {
    if (pending) return;
    setRemarks('');
    setError({});
    onClose();
  };

  const submit = useSingleFlight(async () => {
    if (!target) return;
    const text = remarks.trim();
    if (reject && text.length < 3) {
      setError({ remarks: 'Enter the reason for rejecting (at least 3 characters).' });
      return;
    }
    setPending(true);
    try {
      await api.post(`/api/comp-off/${target.request.id}/${target.decision}`, { remarks: text || undefined, version: target.request.version });
      await queryClient.invalidateQueries({ queryKey: queryKeys.leave.all });
      toast.success(reject ? 'Comp-off rejected' : 'Comp-off approved', `${target.request.employee.name}, work on ${date(target.request.workDate)}`);
      setPending(false);
      close();
    } catch (failure) {
      setPending(false);
      if (failure instanceof ApiError && (failure.code === 'STALE_VERSION' || failure.code === 'INVALID_TRANSITION')) {
        await queryClient.invalidateQueries({ queryKey: queryKeys.leave.all });
        setError({ form: `${failure.message} The list has been refreshed.` });
      } else {
        setError({ remarks: failure instanceof ApiError ? failure.fieldErrors.remarks : undefined, form: failure instanceof Error ? failure.message : undefined });
      }
    }
  });

  return (
    <Dialog
      open={target !== null}
      onOpenChange={(open) => !open && close()}
      title={reject ? 'Reject comp-off' : 'Approve comp-off'}
      description={
        target &&
        `${target.request.employee.name} worked on ${date(target.request.workDate)} (${formatDays(target.request.days)}). ${
          reject ? 'The employee sees your remarks.' : 'The days are credited to their compensatory leave balance.'
        }`
      }
      footer={
        <>
          <Button variant="secondary" disabled={pending} onClick={close}>
            Back
          </Button>
          <Button variant={reject ? 'danger' : 'primary'} loading={pending} onClick={() => void submit()}>
            {reject ? 'Reject' : 'Approve'}
          </Button>
        </>
      }
    >
      <div className="flex flex-col gap-4">
        {error.form && <Alert tone="danger">{error.form}</Alert>}
        <FormField label={reject ? 'Reason for rejecting' : 'Remarks'} required={reject} hint={reject ? undefined : 'Optional'} error={error.remarks}>
          <Textarea rows={3} value={remarks} onChange={(event) => setRemarks(event.target.value)} />
        </FormField>
      </div>
    </Dialog>
  );
}

function ReviewQueue() {
  const [page, setPage] = useState(0);
  const [target, setTarget] = useState<{ request: CompOff; decision: 'approve' | 'reject' } | null>(null);
  const list = useCompOff('queue', page);
  const columns: Column<CompOff>[] = [
    {
      id: 'employee',
      header: 'Employee',
      cell: (row) => (
        <div className="min-w-36">
          <p className="font-medium">{row.employee.name}</p>
          <p className="text-sm text-text-muted">
            {row.employee.employeeCode} · {row.employee.department}
          </p>
        </div>
      ),
    },
    { id: 'date', header: 'Date worked', className: 'whitespace-nowrap', cell: (row) => date(row.workDate) },
    { id: 'days', header: 'Days', align: 'right', className: 'whitespace-nowrap tabular-nums', cell: (row) => formatDays(row.days) },
    { id: 'reason', header: 'Reason', className: 'min-w-56 text-text-muted', cell: (row) => row.reason },
    {
      id: 'submitted',
      header: 'Submitted',
      className: 'whitespace-nowrap text-text-muted',
      cell: (row) => <time dateTime={row.createdAt}>{formatRelative(row.createdAt)}</time>,
    },
    {
      id: 'actions',
      header: 'Actions',
      align: 'right',
      cell: (row) => (
        <span className="inline-flex gap-1.5">
          <Button size="sm" variant="secondary" onClick={() => setTarget({ request: row, decision: 'reject' })} aria-label={`Reject comp-off for ${row.employee.name}`}>
            <X aria-hidden="true" />
            Reject
          </Button>
          <Button size="sm" onClick={() => setTarget({ request: row, decision: 'approve' })} aria-label={`Approve comp-off for ${row.employee.name}`}>
            <Check aria-hidden="true" />
            Approve
          </Button>
        </span>
      ),
    },
  ];
  return (
    <>
      <DataTable
        caption="Comp-off requests to review"
        columns={columns}
        rows={list.data?.items}
        rowKey={(row) => row.id}
        loading={list.isFetching}
        error={list.error}
        onRetry={() => void list.refetch()}
        pagination={list.data && { ...list.data, onPageChange: setPage }}
        empty={{ title: 'Nothing to review', description: 'New comp-off requests from employees appear here, oldest first.' }}
      />
      <ReviewDialog target={target} onClose={() => setTarget(null)} />
    </>
  );
}

const reviewTabs = [
  { to: leavePaths.compOff, label: 'My requests', end: true },
  { to: leavePaths.compOffReview, label: 'Review queue' },
];

function CompOffPage({ view }: { view: 'mine' | 'review' }) {
  const canReview = usePermission('ATTENDANCE_MANAGE');
  return (
    <>
      <PageHeader
        title={view === 'mine' ? 'Comp-off' : 'Comp-off review'}
        description={view === 'mine' ? 'Time off earned for working on weekends and holidays.' : 'Requests from employees who worked on a weekend or holiday.'}
        actions={
          view === 'mine' && canReview ? (
            <Button variant="secondary" asChild>
              <Link to={leavePaths.compOffReview}>Review queue</Link>
            </Button>
          ) : undefined
        }
      />
      {view === 'mine' ? <LeaveTabs /> : <TabNav label="Comp-off" items={reviewTabs} className="mb-6" />}
      {view === 'mine' ? <MyCompOff /> : <ReviewQueue />}
    </>
  );
}

export function MyCompOffPage() {
  return <CompOffPage view="mine" />;
}

export function CompOffReviewPage() {
  return <CompOffPage view="review" />;
}
