import { useState } from 'react';
import { zodResolver } from '@hookform/resolvers/zod';
import { useQueryClient } from '@tanstack/react-query';
import { Pencil, Plus } from 'lucide-react';
import { Controller, useForm, type UseFormRegisterReturn } from 'react-hook-form';
import { Link } from 'react-router';
import { z } from 'zod';
import { recordPaths } from '@/app/navigation';
import { useCurrentUser } from '@/auth/AuthProvider';
import { Badge } from '@/components/ui/Badge';
import { Button } from '@/components/ui/Button';
import { PageHeader } from '@/components/ui/Card';
import { DataTable, type Column, type SortState } from '@/components/ui/DataTable';
import { Dialog } from '@/components/ui/Dialog';
import { Alert } from '@/components/ui/EmptyState';
import { FormField } from '@/components/ui/FormField';
import { DateInput, Input, Textarea } from '@/components/ui/Input';
import { Tooltip } from '@/components/ui/Menu';
import { Select } from '@/components/ui/Select';
import { useToast } from '@/components/ui/Toast';
import { api, ApiError } from '@/lib/api';
import { formatDate } from '@/lib/format';
import { applyServerErrors } from '@/lib/forms';
import { queryKeys } from '@/lib/query';
import { useSingleFlight } from '@/lib/utils';
import { useLookups, type NamedRef } from '@/features/people/api';
import { EmployeePicker } from '@/features/people/EmployeePicker';
import { usePagedList, type AttendanceRow, type AttendanceSource, type DayStatus } from './api';
import { checkOutAfterCheckIn, timesAndReason } from './CorrectionDialog';
import { DateFilter } from './DateFilter';
import { DAY_STATUS, DayStatusBadge, TimeFlags } from './DayStatusBadge';
import { clockTime, formatMinutes } from './time';

const ANY = 'any';
const STORED: DayStatus[] = ['PRESENT', 'HALF_DAY', 'SHORT_DAY', 'WORKED_HOLIDAY', 'MISSING_CHECKOUT', 'IN_PROGRESS'];
const SOURCES: Record<AttendanceSource, string> = { SELF: 'Self', CORRECTION: 'Correction', HR: 'HR edit' };
const SELF_EDIT = 'You cannot change your own attendance. Ask another HR colleague.';
const outAfterIn = { message: 'Check-out must be later than check-in.', path: ['checkOut'] };

const editSchema = z.object(timesAndReason).refine(checkOutAfterCheckIn, outAfterIn);
const createSchema = z
  .object({
    employee: z.object({ id: z.number(), name: z.string() }, { error: 'Choose an employee.' }).nullable().refine(Boolean, 'Choose an employee.'),
    workDate: z.string().min(1, 'Enter the work date.'),
    ...timesAndReason,
  })
  .refine(checkOutAfterCheckIn, outAfterIn);

type EditValues = z.infer<typeof editSchema>;
type CreateValues = z.infer<typeof createSchema>;

function useSaveFeedback() {
  const queryClient = useQueryClient();
  const toast = useToast();
  return async (title: string, description: string) => {
    toast.success(title, description);
    await queryClient.invalidateQueries({ queryKey: queryKeys.attendance.all });
  };
}

/** Messages for refusals that are not about a single field. */
function refusal(error: unknown, onStale?: () => void): string | undefined {
  if (!(error instanceof ApiError)) return undefined;
  if (error.code === 'SELF_APPROVAL') return SELF_EDIT;
  if (error.code !== 'STALE_VERSION') return undefined;
  onStale?.();
  return 'This record was changed by someone else. Close the dialog to load the latest times, then try again.';
}

type TimeField = 'checkIn' | 'checkOut' | 'reason';

interface TimesFieldsProps {
  register: (name: TimeField) => UseFormRegisterReturn;
  errors: Partial<Record<TimeField, { message?: string }>>;
}

function TimesFields({ register, errors }: TimesFieldsProps) {
  return (
    <>
      <div className="grid gap-4 sm:grid-cols-2">
        <FormField label="Check-in time" required error={errors.checkIn?.message}>
          <Input type="time" className="tabular-nums" {...register('checkIn')} />
        </FormField>
        <FormField label="Check-out time" required error={errors.checkOut?.message}>
          <Input type="time" className="tabular-nums" {...register('checkOut')} />
        </FormField>
      </div>
      <FormField label="Reason" required hint="Recorded in the audit log and sent to the employee." error={errors.reason?.message}>
        <Textarea maxLength={1000} {...register('reason')} />
      </FormField>
    </>
  );
}

function DialogFooter({ onCancel, saving, label }: { onCancel: () => void; saving: boolean; label: string }) {
  return (
    <div className="-mx-5 -mb-5 flex flex-wrap justify-end gap-2 border-t border-border px-5 py-3">
      <Button variant="secondary" disabled={saving} onClick={onCancel}>
        Cancel
      </Button>
      <Button type="submit" loading={saving}>
        {label}
      </Button>
    </div>
  );
}

function EditForm({ row, onDone }: { row: AttendanceRow; onDone: () => void }) {
  const saved = useSaveFeedback();
  const queryClient = useQueryClient();
  const [message, setMessage] = useState<string | null>(null);
  const form = useForm<EditValues>({
    resolver: zodResolver(editSchema),
    defaultValues: { checkIn: clockTime(row.checkIn), checkOut: row.checkOut ? clockTime(row.checkOut) : '', reason: '' },
  });
  const submit = useSingleFlight(async (values: EditValues) => {
    setMessage(null);
    try {
      await api.put(`/api/attendance/${row.id}`, { ...values, reason: values.reason.trim(), version: row.version });
      await saved('Attendance updated', `${row.employee.name} has been notified of the change.`);
      onDone();
    } catch (error) {
      const stale = () => void queryClient.invalidateQueries({ queryKey: queryKeys.attendance.all });
      setMessage(refusal(error, stale) ?? applyServerErrors(error, form.setError, ['checkIn', 'checkOut', 'reason']));
    }
  });
  return (
    <form noValidate onSubmit={form.handleSubmit(submit)} className="flex flex-col gap-4">
      {message && <Alert tone="danger">{message}</Alert>}
      <TimesFields register={(name) => form.register(name)} errors={form.formState.errors} />
      <DialogFooter onCancel={onDone} saving={form.formState.isSubmitting} label="Save changes" />
    </form>
  );
}

function CreateForm({ selfId, onDone }: { selfId: number; onDone: () => void }) {
  const saved = useSaveFeedback();
  const [message, setMessage] = useState<string | null>(null);
  const form = useForm<CreateValues>({
    resolver: zodResolver(
      createSchema.refine((values) => values.employee?.id !== selfId, { message: SELF_EDIT, path: ['employee'] }),
    ),
    defaultValues: { employee: null, workDate: '', checkIn: '', checkOut: '', reason: '' },
  });
  const { errors } = form.formState;
  const submit = useSingleFlight(async ({ employee, ...values }: CreateValues) => {
    setMessage(null);
    if (!employee) return;
    try {
      await api.post('/api/attendance', { ...values, employeeId: employee.id, reason: values.reason.trim() });
      await saved('Attendance added', `${employee.name}'s record for ${formatDate(values.workDate)} was created.`);
      onDone();
    } catch (error) {
      setMessage(refusal(error) ?? applyServerErrors(error, form.setError, ['workDate', 'checkIn', 'checkOut', 'reason']));
    }
  });
  return (
    <form noValidate onSubmit={form.handleSubmit(submit)} className="flex flex-col gap-4">
      {message && <Alert tone="danger">{message}</Alert>}
      <FormField label="Employee" required error={errors.employee?.message}>
        <Controller
          control={form.control}
          name="employee"
          render={({ field }) => <EmployeePicker value={field.value} onChange={field.onChange} />}
        />
      </FormField>
      <FormField label="Work date" required error={errors.workDate?.message}>
        <DateInput {...form.register('workDate')} />
      </FormField>
      <TimesFields register={(name) => form.register(name)} errors={errors} />
      <DialogFooter onCancel={onDone} saving={form.formState.isSubmitting} label="Add record" />
    </form>
  );
}

const PAGE_SIZES = [20, 50, 100];

export function RecordsPage() {
  const me = useCurrentUser();
  const lookups = useLookups();
  const [from, setFrom] = useState('');
  const [to, setTo] = useState('');
  const [employee, setEmployee] = useState<NamedRef | null>(null);
  const [department, setDepartment] = useState(ANY);
  const [status, setStatus] = useState(ANY);
  const [late, setLate] = useState(ANY);
  const [page, setPage] = useState(0);
  const [size, setSize] = useState(20);
  const [sort, setSort] = useState<SortState>({ key: 'workDate', direction: 'desc' });
  const [editing, setEditing] = useState<AttendanceRow | null>(null);
  const [creating, setCreating] = useState(false);

  const params = {
    from: from || undefined,
    to: to || undefined,
    employeeId: employee?.id,
    departmentId: department === ANY ? undefined : Number(department),
    status: status === ANY ? undefined : status,
    late: late === ANY ? undefined : late === 'yes',
    page,
    size,
    sort: `${sort.key},${sort.direction}`,
  };
  const list = usePagedList<AttendanceRow>(queryKeys.attendance.register(params), '/api/attendance', params);
  const filter = <T,>(setter: (value: T) => void) => (value: T) => {
    setter(value);
    setPage(0);
  };
  const filtered = Boolean(from || to || employee || department !== ANY || status !== ANY || late !== ANY);

  const columns: Column<AttendanceRow>[] = [
    {
      id: 'employee',
      header: 'Employee',
      sortKey: 'employee',
      cell: (row) => (
        <span className="block min-w-40">
          <Link to={recordPaths.employee(row.employee.id)} className="block truncate font-medium hover:underline">
            {row.employee.name}
          </Link>
          <span className="block truncate text-sm text-text-muted">
            {row.employee.employeeCode} · {row.employee.department}
          </span>
        </span>
      ),
    },
    { id: 'date', header: 'Date', sortKey: 'workDate', cell: (row) => <span className="whitespace-nowrap">{formatDate(row.workDate)}</span> },
    {
      id: 'status',
      header: 'Status',
      cell: (row) => (
        <span className="flex flex-wrap gap-1">
          <DayStatusBadge status={row.status} />
          <TimeFlags late={row.late} earlyDeparture={row.earlyDeparture} />
        </span>
      ),
    },
    { id: 'in', header: 'Check in', cell: (row) => <span className="tabular-nums">{clockTime(row.checkIn)}</span> },
    { id: 'out', header: 'Check out', cell: (row) => <span className="tabular-nums">{clockTime(row.checkOut)}</span> },
    { id: 'worked', header: 'Worked', cell: (row) => <span className="whitespace-nowrap tabular-nums">{formatMinutes(row.workedMinutes)}</span> },
    { id: 'source', header: 'Source', cell: (row) => <Badge tone={row.source === 'SELF' ? 'neutral' : 'info'}>{SOURCES[row.source]}</Badge> },
    {
      id: 'actions',
      header: 'Actions',
      align: 'right',
      cell: (row) =>
        row.employee.id === me.employeeId ? (
          <Tooltip content={SELF_EDIT}>
            <span tabIndex={0} className="inline-flex rounded-md">
              <Button variant="ghost" size="sm" disabled aria-label={`Edit attendance of ${row.employee.name} on ${formatDate(row.workDate)}`}>
                <Pencil aria-hidden="true" />
                Edit
              </Button>
            </span>
          </Tooltip>
        ) : (
          <Button variant="ghost" size="sm" aria-label={`Edit attendance of ${row.employee.name} on ${formatDate(row.workDate)}`} onClick={() => setEditing(row)}>
            <Pencil aria-hidden="true" />
            Edit
          </Button>
        ),
    },
  ];

  return (
    <>
      <PageHeader
        title="Attendance register"
        description="Every attendance record in the organisation. Edits need a reason and are audited."
        actions={
          <Button onClick={() => setCreating(true)}>
            <Plus aria-hidden="true" />
            Add record
          </Button>
        }
      />
      <DataTable
        caption="Attendance records"
        columns={columns}
        rows={list.data?.items}
        rowKey={(row) => row.id}
        loading={list.isFetching}
        error={list.error}
        onRetry={() => void list.refetch()}
        sort={sort}
        onSortChange={filter(setSort)}
        toolbar={
          <div className="grid w-full grid-cols-1 gap-2 sm:grid-cols-2 lg:grid-cols-[repeat(3,minmax(0,1fr))_auto] xl:grid-cols-[11rem_11rem_repeat(4,minmax(0,1fr))]">
            <DateFilter label="From" value={from} max={to || undefined} onChange={filter(setFrom)} />
            <DateFilter label="To" value={to} min={from || undefined} onChange={filter(setTo)} />
            <EmployeePicker aria-label="Employee" value={employee} onChange={filter(setEmployee)} placeholder="Any employee" clearLabel="Any employee" />
            <Select
              aria-label="Department"
              value={department}
              onValueChange={filter(setDepartment)}
              options={[{ value: ANY, label: 'All departments' }, ...(lookups.data?.departments ?? []).map((item) => ({ value: String(item.id), label: item.name }))]}
            />
            <Select
              aria-label="Status"
              value={status}
              onValueChange={filter(setStatus)}
              options={[{ value: ANY, label: 'Any status' }, ...STORED.map((value) => ({ value, label: DAY_STATUS[value].label }))]}
            />
            <Select
              aria-label="Arrival"
              value={late}
              onValueChange={filter(setLate)}
              options={[
                { value: ANY, label: 'Any arrival' },
                { value: 'yes', label: 'Late only' },
                { value: 'no', label: 'On time only' },
              ]}
            />
          </div>
        }
        pagination={list.data && { ...list.data, onPageChange: setPage, onSizeChange: filter(setSize), sizeOptions: PAGE_SIZES }}
        empty={
          filtered
            ? { title: 'No matching records', description: 'Try a wider date range or fewer filters.' }
            : { title: 'No attendance yet', description: 'Records appear here as employees check in.' }
        }
      />
      <Dialog
        open={editing !== null}
        onOpenChange={(open) => !open && setEditing(null)}
        title="Edit attendance"
        description={editing ? `${editing.employee.name} · ${formatDate(editing.workDate)}` : undefined}
      >
        {editing && <EditForm row={editing} onDone={() => setEditing(null)} />}
      </Dialog>
      <Dialog
        open={creating}
        onOpenChange={setCreating}
        title="Add attendance record"
        description="For a day with no record, such as a missed check-in. Late arrival and the day's status are worked out from the times."
      >
        {creating && <CreateForm selfId={me.employeeId} onDone={() => setCreating(false)} />}
      </Dialog>
    </>
  );
}
