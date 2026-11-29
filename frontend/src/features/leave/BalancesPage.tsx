import { useState } from 'react';
import { zodResolver } from '@hookform/resolvers/zod';
import { useQueryClient } from '@tanstack/react-query';
import { History, Scale, SlidersHorizontal } from 'lucide-react';
import { Controller, useForm } from 'react-hook-form';
import { Link } from 'react-router';
import { z } from 'zod';
import { useCurrentUser, usePermission } from '@/auth/AuthProvider';
import { Button } from '@/components/ui/Button';
import { PageHeader, Skeleton } from '@/components/ui/Card';
import { DataTable, type Column } from '@/components/ui/DataTable';
import { Dialog, Drawer } from '@/components/ui/Dialog';
import { Alert, EmptyState, ErrorState } from '@/components/ui/EmptyState';
import { FormField } from '@/components/ui/FormField';
import { Input, Textarea } from '@/components/ui/Input';
import { Select } from '@/components/ui/Select';
import { useToast } from '@/components/ui/Toast';
import { api } from '@/lib/api';
import { orgYear } from '@/lib/time';
import { formatDateTime } from '@/lib/format';
import { applyServerErrors } from '@/lib/forms';
import { queryKeys } from '@/lib/query';
import { useSingleFlight } from '@/lib/utils';
import { useBalances, useLedger, type Balance, type LedgerEntry, type LedgerEntryType } from './api';
import { formatDays, formatNumber, TypeName } from './display';
import { EmployeePicker } from '@/features/people/EmployeePicker';
import type { DirectoryEntry } from '@/features/people/api';
import { LeaveTabs } from './LeaveTabs';
import { leavePaths } from './paths';

const LEDGER_COPY: Record<LedgerEntryType, { label: string; explain: string }> = {
  ALLOCATION: { label: 'Yearly allocation', explain: 'The annual quota granted at the start of the year (pro-rated in the joining year).' },
  ACCRUAL: { label: 'Monthly accrual', explain: 'One month’s share of the annual quota, credited on the first of the month.' },
  CARRY_FORWARD: { label: 'Carried forward', explain: 'Unused days brought over from last year, up to the policy’s cap.' },
  RESERVE: { label: 'Reserved for a request', explain: 'Held while a request waits for approval, so the days cannot be spent twice.' },
  RELEASE: { label: 'Reservation released', explain: 'A pending request was rejected or cancelled, so its held days came back.' },
  DEDUCT: { label: 'Used', explain: 'A request received final approval and its days were taken from the balance.' },
  REVERSAL: { label: 'Returned', explain: 'Approved leave was cancelled or shortened, so the unused days came back.' },
  ADJUSTMENT: { label: 'HR adjustment', explain: 'HR added or removed days by hand; the note gives the reason.' },
  COMP_OFF_CREDIT: { label: 'Comp-off earned', explain: 'Credited for approved work on a weekend or holiday.' },
  EXPIRY: { label: 'Comp-off expired', explain: 'Comp-off days that were not used before they expired.' },
};

/** Ledger amounts are positive quantities except adjustments; show the direction the balance moved. */
function signed(entry: LedgerEntry): number {
  const negative = entry.entryType === 'RESERVE' || entry.entryType === 'DEDUCT' || entry.entryType === 'EXPIRY';
  return negative ? -entry.amount : entry.amount;
}

function LedgerDrawer({ balance, onClose }: { balance: Balance | null; onClose: () => void }) {
  const ledger = useLedger(balance?.balanceId ?? null);
  let body;
  if (ledger.isPending) {
    body = (
      <div className="flex flex-col gap-3 p-5" aria-busy="true">
        {Array.from({ length: 4 }, (_, index) => (
          <Skeleton key={index} className="h-14" />
        ))}
      </div>
    );
  } else if (ledger.isError) {
    body = <ErrorState message={ledger.error.message} onRetry={() => void ledger.refetch()} />;
  } else if (ledger.data.length === 0) {
    body = <EmptyState icon={History} title="No entries yet" description="Nothing has been credited to or taken from this balance." />;
  } else {
    body = (
      <ol className="divide-y divide-border">
        {ledger.data.map((entry) => {
          const amount = signed(entry);
          const copy = LEDGER_COPY[entry.entryType];
          return (
            <li key={entry.id} className="flex gap-4 px-5 py-3.5">
              <div className="min-w-0 flex-1">
                <p className="text-base font-medium text-text">{copy.label}</p>
                <p className="mt-0.5 text-sm text-text-muted">{copy.explain}</p>
                {entry.note && <p className="mt-1 text-sm text-text">“{entry.note}”</p>}
                <p className="mt-1 text-xs text-text-subtle">
                  {formatDateTime(entry.createdAt)}
                  {entry.actor && ` · ${entry.actor.name}`}
                  {entry.requestId !== null && (
                    <>
                      {' · '}
                      <Link to={leavePaths.request(entry.requestId)} className="font-medium text-accent-text hover:underline">
                        View request
                      </Link>
                    </>
                  )}
                </p>
              </div>
              <p className={amount < 0 ? 'shrink-0 font-semibold text-danger-text tabular-nums' : 'shrink-0 font-semibold text-success-text tabular-nums'}>
                {amount > 0 ? '+' : amount < 0 ? '−' : ''}
                {formatNumber(Math.abs(amount))}
              </p>
            </li>
          );
        })}
      </ol>
    );
  }
  return (
    <Drawer
      open={balance !== null}
      onOpenChange={(open) => !open && onClose()}
      title={balance ? `${balance.leaveType.name} · ${balance.year}` : 'Ledger'}
      description="Every change to this balance, oldest first."
    >
      {body}
    </Drawer>
  );
}

const adjustSchema = z.object({
  leaveTypeId: z.string().min(1, 'Choose a leave type.'),
  amount: z
    .string()
    .trim()
    .min(1, 'Enter the number of days.')
    .refine((value) => /^-?\d{1,3}(\.\d{1,2})?$/.test(value), 'Enter a number with at most two decimal places, such as 1.5 or -2.')
    .refine((value) => Math.abs(Number(value)) <= 365, 'The adjustment must be between -365 and 365 days.')
    .refine((value) => Number(value) !== 0, 'The adjustment cannot be zero.'),
  note: z.string().trim().min(3, 'The reason must be 3 to 300 characters.').max(300, 'The reason must be 3 to 300 characters.'),
});
type AdjustValues = z.infer<typeof adjustSchema>;

function AdjustDialog({ open, onOpenChange, employee, year, balances }: {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  employee: DirectoryEntry;
  year: number;
  balances: Balance[];
}) {
  const toast = useToast();
  const queryClient = useQueryClient();
  const [formError, setFormError] = useState<string | null>(null);
  const tracked = balances.filter((balance) => balance.available !== null);
  const form = useForm<AdjustValues>({ resolver: zodResolver(adjustSchema), defaultValues: { leaveTypeId: '', amount: '', note: '' } });
  const { errors, isSubmitting } = form.formState;

  const close = (next: boolean) => {
    if (isSubmitting) return;
    if (!next) {
      form.reset();
      setFormError(null);
    }
    onOpenChange(next);
  };

  const submit = useSingleFlight(async (values: AdjustValues) => {
    setFormError(null);
    try {
      await api.post('/api/leave-balances/adjustments', {
        employeeId: employee.id,
        leaveTypeId: Number(values.leaveTypeId),
        year,
        amount: Number(values.amount),
        note: values.note.trim(),
      });
      await queryClient.invalidateQueries({ queryKey: queryKeys.leave.all });
      const amount = Number(values.amount);
      toast.success('Balance adjusted', `${amount > 0 ? 'Added' : 'Removed'} ${formatDays(Math.abs(amount))} for ${employee.name}.`);
      close(false);
    } catch (error) {
      setFormError(applyServerErrors(error, form.setError, ['leaveTypeId', 'amount', 'note']));
    }
  });

  return (
    <Dialog
      open={open}
      onOpenChange={close}
      title="Adjust balance"
      description={`${employee.name} · ${year}. Use a positive number to add days and a negative number to remove them. The employee is notified.`}
      footer={
        <>
          <Button variant="secondary" disabled={isSubmitting} onClick={() => close(false)}>
            Cancel
          </Button>
          <Button type="submit" form="adjust-balance" loading={isSubmitting}>
            Save adjustment
          </Button>
        </>
      }
    >
      <form id="adjust-balance" noValidate onSubmit={form.handleSubmit(submit)} className="flex flex-col gap-4">
        {formError && <Alert tone="danger">{formError}</Alert>}
        <FormField label="Leave type" required error={errors.leaveTypeId?.message}>
          <Controller
            control={form.control}
            name="leaveTypeId"
            render={({ field }) => (
              <Select
                value={field.value}
                onValueChange={field.onChange}
                placeholder="Choose a leave type"
                options={tracked.map((balance) => ({
                  value: String(balance.leaveType.id),
                  label: `${balance.leaveType.name} (${formatDays(balance.available ?? 0)} available)`,
                }))}
              />
            )}
          />
        </FormField>
        <FormField label="Days" required error={errors.amount?.message} hint="For example 2, 0.5 or -1.">
          <Input inputMode="decimal" className="sm:max-w-40" {...form.register('amount')} />
        </FormField>
        <FormField label="Reason" required error={errors.note?.message} hint="Recorded in the ledger and shown to the employee.">
          <Textarea rows={3} {...form.register('note')} />
        </FormField>
      </form>
    </Dialog>
  );
}

export function BalancesPage() {
  const user = useCurrentUser();
  const canViewOthers = usePermission(['LEAVE_VIEW_ALL', 'BALANCE_ADJUST']);
  const canAdjust = usePermission('BALANCE_ADJUST');
  const current = orgYear();
  const [year, setYear] = useState(current);
  const [employee, setEmployee] = useState<DirectoryEntry | null>(null);
  const [ledgerFor, setLedgerFor] = useState<Balance | null>(null);
  const [adjusting, setAdjusting] = useState(false);
  const other = employee && employee.id !== user.employeeId ? employee : null;
  const self = other === null;
  const balances = useBalances(other?.id ?? user.employeeId, year, self);

  const columns: Column<Balance>[] = [
    { id: 'type', header: 'Leave type', cell: (row) => <TypeName type={row.leaveType} className="font-medium" /> },
    ...(['allocated', 'carried', 'adjusted', 'used', 'pending'] as const).map((key) => ({
      id: key,
      header: { allocated: 'Allocated', carried: 'Carried', adjusted: 'Adjusted', used: 'Used', pending: 'Pending' }[key],
      align: 'right' as const,
      className: 'tabular-nums',
      cell: (row: Balance) => formatNumber(row[key]),
    })),
    {
      id: 'available',
      header: 'Available',
      align: 'right',
      className: 'tabular-nums font-semibold',
      cell: (row) => (row.available === null ? <span className="font-normal text-text-muted">Not tracked</span> : formatNumber(row.available)),
    },
    {
      id: 'ledger',
      header: 'Ledger',
      align: 'right',
      className: '[&>span]:sr-only',
      cell: (row) => (
        <Button variant="ghost" size="sm" onClick={() => setLedgerFor(row)} aria-label={`View ledger for ${row.leaveType.name}`}>
          <History aria-hidden="true" />
          Ledger
        </Button>
      ),
    },
  ];

  const years = [current + 1, current, current - 1, current - 2, current - 3].map((value) => ({ value: String(value), label: String(value) }));
  return (
    <>
      <PageHeader
        title="Leave balances"
        description={other ? `${other.name} · ${other.designation}, ${other.department.name}` : 'What you have been granted, used and still have, with the full history behind each number.'}
        actions={
          canAdjust && other && balances.data ? (
            <Button onClick={() => setAdjusting(true)}>
              <SlidersHorizontal aria-hidden="true" />
              Adjust balance
            </Button>
          ) : undefined
        }
      />
      {self && <LeaveTabs />}
      <div className="mb-4 flex flex-wrap items-end gap-3">
        <div className="flex flex-col gap-1.5">
          <span aria-hidden="true" className="text-sm font-medium text-text">
            Year
          </span>
          <Select aria-label="Year" className="w-28" options={years} value={String(year)} onValueChange={(value) => setYear(Number(value))} />
        </div>
        {canViewOthers && (
          <div className="flex min-w-0 flex-1 flex-col gap-1.5 sm:max-w-xs">
            <span aria-hidden="true" className="text-sm font-medium text-text">
              Employee
            </span>
            <EmployeePicker aria-label="Employee" value={employee} onChange={setEmployee} />
          </div>
        )}
        {other && (
          <Button variant="ghost" onClick={() => setEmployee(null)}>
            Show my balances
          </Button>
        )}
      </div>
      <DataTable
        caption={`Leave balances for ${year}`}
        columns={columns}
        rows={balances.data}
        rowKey={(row) => row.balanceId}
        loading={balances.isFetching}
        error={balances.error}
        onRetry={() => void balances.refetch()}
        skeletonRows={4}
        empty={{ title: 'No leave types are active', description: 'Balances appear once HR sets up leave types and a policy.' }}
      />
      <p className="mt-3 flex items-start gap-2 text-sm text-text-muted">
        <Scale aria-hidden="true" className="mt-0.5 size-4 shrink-0" />
        Available = allocated + carried + adjusted − used − pending. Pending days are held for requests awaiting approval.
      </p>
      <LedgerDrawer balance={ledgerFor} onClose={() => setLedgerFor(null)} />
      {other && balances.data && (
        <AdjustDialog open={adjusting} onOpenChange={setAdjusting} employee={other} year={year} balances={balances.data} />
      )}
    </>
  );
}
