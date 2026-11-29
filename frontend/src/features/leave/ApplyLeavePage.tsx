import { useState } from 'react';
import { zodResolver } from '@hookform/resolvers/zod';
import { CalendarCheck2, CalendarX2, CircleAlert, LoaderCircle } from 'lucide-react';
import { Controller, useForm, useWatch } from 'react-hook-form';
import { Link, useNavigate, useSearchParams } from 'react-router';
import { z } from 'zod';
import { useCurrentUser } from '@/auth/AuthProvider';
import { Button } from '@/components/ui/Button';
import { Card, PageHeader, Skeleton } from '@/components/ui/Card';
import { Alert, EmptyState, ErrorState } from '@/components/ui/EmptyState';
import { FormField } from '@/components/ui/FormField';
import { DateInput, Textarea } from '@/components/ui/Input';
import { useToast } from '@/components/ui/Toast';
import { api, ApiError } from '@/lib/api';
import { orgYear } from '@/lib/time';
import { applyServerErrors } from '@/lib/forms';
import { cn, useDebouncedValue, useSingleFlight } from '@/lib/utils';
import {
  useBalances,
  useInvalidateLeave,
  useLeaveTypes,
  useQuote,
  type LeaveDetail,
  type LeaveSession,
  type LeaveType,
  type Quote,
  type QuoteBody,
} from './api';
import { formatDays, formatRange, formatWeekday, SESSION_LABELS } from './display';
import { LeaveTypeSelect } from './LeaveTypeSelect';
import { leavePaths } from './paths';

const QUOTE_DELAY_MS = 400;
const ISO_DATE = /^\d{4}-\d{2}-\d{2}$/;

const schema = z
  .object({
    leaveTypeId: z.string().min(1, 'Choose a leave type.'),
    startDate: z.string().min(1, 'Enter a start date.'),
    endDate: z.string().min(1, 'Enter an end date.'),
    session: z.enum(['FULL_DAY', 'FIRST_HALF', 'SECOND_HALF']),
    reason: z.string().trim().min(3, 'The reason must be 3 to 1000 characters.').max(1000, 'The reason must be 3 to 1000 characters.'),
  })
  .refine((values) => !values.startDate || !values.endDate || values.endDate >= values.startDate, {
    path: ['endDate'],
    message: 'The end date cannot be before the start date.',
  });

type Values = z.infer<typeof schema>;
const FIELDS = ['leaveTypeId', 'startDate', 'endDate', 'session', 'reason'] as const;

/** The server names the cross-field date rule after its validator method; show it on the end date. */
function withDateField(error: unknown): unknown {
  if (!(error instanceof ApiError) || !error.fieldErrors.rangeOrdered) return error;
  const { rangeOrdered, ...rest } = error.fieldErrors;
  return new ApiError(error.status, error.code, error.message, { ...rest, endDate: rangeOrdered });
}

function quoteBody(values: Partial<Values>, halfDayAllowed: boolean): QuoteBody | null {
  const { leaveTypeId, startDate, endDate } = values;
  if (!leaveTypeId || !startDate || !endDate || !ISO_DATE.test(startDate) || !ISO_DATE.test(endDate) || endDate < startDate) return null;
  const session: LeaveSession = halfDayAllowed && startDate === endDate ? (values.session ?? 'FULL_DAY') : 'FULL_DAY';
  return { leaveTypeId: Number(leaveTypeId), startDate, endDate, session };
}

function SessionPicker({ value, onChange }: { value: LeaveSession; onChange: (value: LeaveSession) => void }) {
  return (
    <fieldset>
      <legend className="mb-1.5 text-sm font-medium text-text">Duration</legend>
      <div className="grid gap-2 sm:grid-cols-3">
        {(Object.keys(SESSION_LABELS) as LeaveSession[]).map((session) => (
          <label
            key={session}
            className={cn(
              'flex h-9 cursor-pointer items-center gap-2 rounded-md border px-3 text-base transition-colors has-focus-visible:outline-2 has-focus-visible:outline-focus',
              value === session ? 'border-accent bg-accent-soft text-accent-soft-text' : 'border-border-strong bg-surface text-text hover:bg-hover',
            )}
          >
            <input
              type="radio"
              name="session"
              value={session}
              checked={value === session}
              onChange={() => onChange(session)}
              className="size-3.5 accent-(--accent)"
            />
            {SESSION_LABELS[session]}
          </label>
        ))}
      </div>
    </fieldset>
  );
}

function Figure({ label, value, tone }: { label: string; value: string; tone?: 'danger' }) {
  return (
    <div className="flex items-baseline justify-between gap-3 py-2">
      <dt className="text-sm text-text-muted">{label}</dt>
      <dd className={cn('text-base font-medium tabular-nums text-text', tone === 'danger' && 'text-danger-text')}>{value}</dd>
    </div>
  );
}

function QuotePanel({ quote, type, pending, error }: { quote?: Quote; type?: LeaveType; pending: boolean; error: Error | null }) {
  if (error && !quote) return <Alert tone="danger">{error.message}</Alert>;
  if (!quote || !type) {
    return (
      <p className="text-base text-text-muted">
        Choose a leave type and dates to see how many working days the request uses and what it leaves in your balance.
      </p>
    );
  }
  return (
    <div className={cn('flex flex-col gap-4 transition-opacity', pending && 'opacity-60')} aria-busy={pending || undefined}>
      <div>
        <p className="text-sm text-text-muted">This request uses</p>
        <p className="text-xl font-semibold tracking-tight text-text tabular-nums">{formatDays(quote.days)}</p>
        <p className="text-sm text-text-muted">
          {quote.workingDates.length === 1 ? '1 working day' : `${quote.workingDates.length} working days`} in the selected range
        </p>
      </div>
      {type.requiresBalance && quote.available !== null && quote.projected !== null ? (
        <dl className="divide-y divide-border border-y border-border">
          <Figure label="Available now" value={formatDays(quote.available)} />
          <Figure label="After this request" value={formatDays(quote.projected)} tone={quote.projected < 0 ? 'danger' : undefined} />
        </dl>
      ) : (
        <p className="rounded-md bg-subtle px-3 py-2 text-sm text-text-muted">
          {type.name} needs no balance. The days are recorded{type.paid ? '' : ' as unpaid'} but nothing is deducted.
        </p>
      )}
      {quote.excludedDates.length > 0 && (
        <div>
          <p className="mb-1.5 text-sm font-medium text-text">Not counted</p>
          <ul className="flex flex-col gap-1 text-sm">
            {quote.excludedDates.map((excluded) => (
              <li key={excluded.date} className="flex items-center justify-between gap-3">
                <span className="text-text tabular-nums">{formatWeekday(excluded.date)}</span>
                <span className="truncate text-text-muted">
                  {excluded.reason === 'HOLIDAY' ? `${excluded.name ?? 'Holiday'} (holiday)` : 'Weekend'}
                </span>
              </li>
            ))}
          </ul>
        </div>
      )}
      {quote.problems.length > 0 ? (
        <Alert tone="danger">
          <p className="font-medium">This request cannot be submitted yet</p>
          <ul className="mt-1 list-disc pl-4">
            {quote.problems.map((problem) => (
              <li key={problem.message}>{problem.message}</li>
            ))}
          </ul>
        </Alert>
      ) : (
        <Alert tone="success">
          <span className="flex items-center gap-2">
            <CalendarCheck2 aria-hidden="true" className="size-4 shrink-0" />
            Ready to submit. Your manager reviews it first, then HR.
          </span>
        </Alert>
      )}
    </div>
  );
}

function ApplyForm({ types }: { types: LeaveType[] }) {
  const user = useCurrentUser();
  const navigate = useNavigate();
  const toast = useToast();
  const invalidate = useInvalidateLeave();
  const [params] = useSearchParams();
  const [formError, setFormError] = useState<string | null>(null);
  const year = orgYear();
  const balances = useBalances(user.employeeId, year, true);
  const start = params.get('start') ?? '';
  const form = useForm<Values>({
    resolver: zodResolver(schema),
    defaultValues: { leaveTypeId: '', startDate: start, endDate: start, session: 'FULL_DAY', reason: '' },
  });
  const { errors, isSubmitting } = form.formState;
  const values = useWatch({ control: form.control });
  const type = types.find((candidate) => String(candidate.id) === values.leaveTypeId);
  const singleDay = Boolean(values.startDate) && values.startDate === values.endDate;
  const showSession = Boolean(type?.allowHalfDay) && singleDay;
  const debounced = useDebouncedValue(quoteBody(values, Boolean(type?.allowHalfDay)), QUOTE_DELAY_MS);
  const quote = useQuote(debounced);
  const blocked = quote.data ? !quote.data.valid : false;

  const submit = useSingleFlight(async (input: Values) => {
    setFormError(null);
    try {
      const created = await api.post<LeaveDetail>('/api/leave-requests', {
        leaveTypeId: Number(input.leaveTypeId),
        startDate: input.startDate,
        endDate: input.endDate,
        session: showSession ? input.session : 'FULL_DAY',
        reason: input.reason.trim(),
      });
      await invalidate();
      toast.success('Leave request submitted', `${created.leaveType.name}, ${formatRange(created.startDate, created.endDate)}`);
      void navigate(leavePaths.request(created.id));
    } catch (error) {
      setFormError(applyServerErrors(withDateField(error), form.setError, FIELDS));
    }
  });

  const reasonLength = values.reason?.length ?? 0;
  return (
    <form noValidate onSubmit={form.handleSubmit(submit)} className="grid items-start gap-6 lg:grid-cols-[minmax(0,1fr)_22rem]">
      <Card title="Request details" description="Weekends and holidays inside the range are not counted.">
        <div className="flex flex-col gap-5">
          {formError && <Alert tone="danger">{formError}</Alert>}
          <FormField label="Leave type" required error={errors.leaveTypeId?.message} hint={type?.description ?? undefined}>
            <Controller
              control={form.control}
              name="leaveTypeId"
              render={({ field }) => (
                <LeaveTypeSelect types={types} balances={balances.data} value={field.value} onValueChange={field.onChange} />
              )}
            />
          </FormField>
          <div className="grid gap-4 sm:grid-cols-2">
            <FormField label="Start date" required error={errors.startDate?.message}>
              <DateInput
                className="sm:max-w-none"
                {...form.register('startDate', {
                  onChange: (event: { target: { value: string } }) => {
                    const end = form.getValues('endDate');
                    if (!end || end < event.target.value) form.setValue('endDate', event.target.value);
                  },
                })}
              />
            </FormField>
            <FormField label="End date" required error={errors.endDate?.message}>
              <DateInput className="sm:max-w-none" min={values.startDate || undefined} {...form.register('endDate')} />
            </FormField>
          </div>
          {showSession && (
            <Controller
              control={form.control}
              name="session"
              render={({ field }) => <SessionPicker value={field.value} onChange={field.onChange} />}
            />
          )}
          <FormField
            label="Reason"
            required
            error={errors.reason?.message}
            hint={<span className="tabular-nums">{reasonLength} / 1000</span>}
          >
            <Textarea rows={4} placeholder="For example: family function in Jaipur" {...form.register('reason')} />
          </FormField>
          <div className="flex flex-wrap items-center justify-end gap-2 border-t border-border pt-4">
            {blocked && (
              <p className="mr-auto flex items-center gap-1.5 text-sm text-danger-text">
                <CircleAlert aria-hidden="true" className="size-4" />
                Resolve the problems shown to submit.
              </p>
            )}
            <Button variant="secondary" asChild>
              <Link to={leavePaths.mine}>Cancel</Link>
            </Button>
            <Button type="submit" loading={isSubmitting} disabled={blocked}>
              Submit request
            </Button>
          </div>
        </div>
      </Card>
      <div className="lg:sticky lg:top-20">
        <Card
          title="Summary"
          actions={quote.isFetching ? <LoaderCircle aria-label="Updating summary" className="size-4 animate-spin text-text-muted" /> : undefined}
        >
          <div aria-live="polite">
            <QuotePanel quote={debounced ? quote.data : undefined} type={type} pending={quote.isFetching} error={quote.error} />
          </div>
          {balances.data && (
            <p className="mt-4 border-t border-border pt-3 text-sm text-text-muted">
              Balances for {year}.{' '}
              <Link to={leavePaths.balances} className="font-medium text-accent-text hover:underline">
                View all balances
              </Link>
            </p>
          )}
        </Card>
      </div>
    </form>
  );
}

export function ApplyLeavePage() {
  const types = useLeaveTypes();
  let body;
  if (types.isPending) {
    body = (
      <div className="grid gap-6 lg:grid-cols-[minmax(0,1fr)_22rem]" aria-busy="true">
        <Skeleton className="h-96" />
        <Skeleton className="h-64" />
      </div>
    );
  } else if (types.isError) {
    body = (
      <Card>
        <ErrorState message={types.error.message} onRetry={() => void types.refetch()} />
      </Card>
    );
  } else if (types.data.length === 0) {
    body = (
      <Card>
        <EmptyState icon={CalendarX2} title="No leave types are offered" description="Ask HR to set up leave types before applying." />
      </Card>
    );
  } else {
    body = <ApplyForm types={types.data} />;
  }
  return (
    <>
      <PageHeader title="Apply for leave" description="See exactly how many days a request uses before you submit it." />
      {body}
    </>
  );
}
