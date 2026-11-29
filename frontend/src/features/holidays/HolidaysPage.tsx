import { useState } from 'react';
import { zodResolver } from '@hookform/resolvers/zod';
import { useQuery, useQueryClient } from '@tanstack/react-query';
import { MoreHorizontal, Pencil, Plus, Trash2, TreePalm } from 'lucide-react';
import { Controller, useForm, useWatch } from 'react-hook-form';
import { z } from 'zod';
import { usePermission } from '@/auth/AuthProvider';
import { Badge } from '@/components/ui/Badge';
import { Button, IconButton } from '@/components/ui/Button';
import { Card, PageHeader, Skeleton } from '@/components/ui/Card';
import { ConfirmDialog, Dialog } from '@/components/ui/Dialog';
import { Alert, EmptyState, ErrorState } from '@/components/ui/EmptyState';
import { FormField } from '@/components/ui/FormField';
import { DateInput, Input, Textarea } from '@/components/ui/Input';
import { Menu, MenuContent, MenuItem, MenuTrigger } from '@/components/ui/Menu';
import { Select } from '@/components/ui/Select';
import { useToast } from '@/components/ui/Toast';
import { api, ApiError } from '@/lib/api';
import { orgYear } from '@/lib/time';
import { applyServerErrors } from '@/lib/forms';
import { queryKeys } from '@/lib/query';
import { cn, useSingleFlight } from '@/lib/utils';
import { formatRange, toDate, todayIso } from '@/features/leave/display';

type HolidayType = 'PUBLIC' | 'ORGANIZATIONAL';

interface Holiday {
  id: number;
  date: string;
  name: string;
  type: HolidayType;
  description: string | null;
  version: number;
}

const TYPE_LABELS: Record<HolidayType, string> = { PUBLIC: 'Public', ORGANIZATIONAL: 'Organisational' };
const monthName = new Intl.DateTimeFormat('en-IN', { month: 'long' });
const weekday = new Intl.DateTimeFormat('en-IN', { weekday: 'short' });
const date = (iso: string) => formatRange(iso, iso);

const RECALCULATION =
  'Pending and approved leave that includes this date is recalculated automatically, and the difference is posted to the balances of the people affected.';

function useHolidays(year: number) {
  return useQuery({ queryKey: queryKeys.holidays.year(year), queryFn: () => api.get<Holiday[]>('/api/holidays', { year }) });
}

/** Holidays change leave costs and the calendar, so all three caches refresh together. */
function useInvalidateHolidays() {
  const queryClient = useQueryClient();
  return () =>
    Promise.all(
      [queryKeys.holidays.all, queryKeys.calendar.all, queryKeys.leave.all].map((queryKey) => queryClient.invalidateQueries({ queryKey })),
    );
}

const schema = z.object({
  date: z.string().min(1, 'Enter the date.'),
  name: z.string().trim().min(1, 'Enter a name.').max(80, 'Use at most 80 characters.'),
  type: z.enum(['PUBLIC', 'ORGANIZATIONAL']),
  description: z.string().trim().max(300, 'Use at most 300 characters.'),
});
type Values = z.infer<typeof schema>;

function HolidayDialog({ holiday, open, onOpenChange }: { holiday: Holiday | null; open: boolean; onOpenChange: (open: boolean) => void }) {
  const toast = useToast();
  const invalidate = useInvalidateHolidays();
  const [formError, setFormError] = useState<string | null>(null);
  const form = useForm<Values>({
    resolver: zodResolver(schema),
    defaultValues: holiday
      ? { date: holiday.date, name: holiday.name, type: holiday.type, description: holiday.description ?? '' }
      : { date: '', name: '', type: 'PUBLIC', description: '' },
  });
  const { errors, isSubmitting } = form.formState;
  const chosenDate = useWatch({ control: form.control, name: 'date' });
  const moving = holiday !== null && chosenDate !== holiday.date;

  const close = (next: boolean) => {
    if (isSubmitting) return;
    if (!next) {
      setFormError(null);
      form.reset();
    }
    onOpenChange(next);
  };

  const submit = useSingleFlight(async (values: Values) => {
    setFormError(null);
    const body = { ...values, name: values.name.trim(), description: values.description.trim() || null, version: holiday?.version };
    try {
      if (holiday) await api.put(`/api/holidays/${holiday.id}`, body);
      else await api.post('/api/holidays', body);
      await invalidate();
      toast.success(holiday ? 'Holiday updated' : 'Holiday added', `${body.name}, ${date(values.date)}`);
      close(false);
    } catch (error) {
      if (error instanceof ApiError && error.code === 'STALE_VERSION') {
        await invalidate();
        setFormError('Someone else changed this holiday. The list has been refreshed; close this dialog and edit it again.');
      } else {
        setFormError(applyServerErrors(error, form.setError, ['date', 'name', 'type', 'description']));
      }
    }
  });

  return (
    <Dialog
      open={open}
      onOpenChange={close}
      title={holiday ? 'Edit holiday' : 'Add holiday'}
      description={holiday ? undefined : 'Everyone sees the holiday in their calendar, and it no longer counts as a leave day.'}
      footer={
        <>
          <Button variant="secondary" disabled={isSubmitting} onClick={() => close(false)}>
            Cancel
          </Button>
          <Button type="submit" form="holiday-form" loading={isSubmitting}>
            {holiday ? 'Save changes' : 'Add holiday'}
          </Button>
        </>
      }
    >
      <form id="holiday-form" noValidate onSubmit={form.handleSubmit(submit)} className="flex flex-col gap-4">
        {formError && <Alert tone="danger">{formError}</Alert>}
        <div className="grid gap-4 sm:grid-cols-2">
          <FormField label="Date" required error={errors.date?.message}>
            <DateInput className="sm:max-w-none" {...form.register('date')} />
          </FormField>
          <FormField label="Type" required error={errors.type?.message}>
            <Controller
              control={form.control}
              name="type"
              render={({ field }) => (
                <Select
                  value={field.value}
                  onValueChange={field.onChange}
                  options={[
                    { value: 'PUBLIC', label: 'Public holiday' },
                    { value: 'ORGANIZATIONAL', label: 'Organisational holiday' },
                  ]}
                />
              )}
            />
          </FormField>
        </div>
        <FormField label="Name" required error={errors.name?.message}>
          <Input placeholder="For example: Diwali" {...form.register('name')} />
        </FormField>
        <FormField label="Description" error={errors.description?.message}>
          <Textarea rows={2} {...form.register('description')} />
        </FormField>
        {(!holiday || moving) && (
          <Alert tone="info">
            {moving ? 'Moving the holiday affects leave on both the old and the new date. ' : ''}
            {RECALCULATION} A request left with no working days is cancelled and the employee is told.
          </Alert>
        )}
      </form>
    </Dialog>
  );
}

function HolidayRow({ holiday, next, manage, onEdit, onDelete }: { holiday: Holiday; next: boolean; manage: boolean; onEdit: () => void; onDelete: () => void }) {
  const past = holiday.date < todayIso();
  const day = toDate(holiday.date);
  return (
    <li className={cn('flex items-center gap-4 px-4 py-3 sm:px-5', next && 'bg-accent-soft/50')}>
      <div
        className={cn(
          'flex size-12 shrink-0 flex-col items-center justify-center rounded-md border text-center',
          next ? 'border-accent bg-surface' : 'border-border bg-subtle',
        )}
      >
        <span className="text-xs text-text-muted uppercase">{weekday.format(day)}</span>
        <span className={cn('text-md leading-tight font-semibold tabular-nums', past ? 'text-text-muted' : 'text-text')}>{day.getDate()}</span>
      </div>
      <div className="min-w-0 flex-1">
        <p className="flex flex-wrap items-center gap-x-2 gap-y-1">
          <span className={cn('font-medium', past ? 'text-text-muted' : 'text-text')}>{holiday.name}</span>
          <Badge tone={holiday.type === 'PUBLIC' ? 'info' : 'accent'}>{TYPE_LABELS[holiday.type]}</Badge>
          {next && <Badge tone="success">Next holiday</Badge>}
        </p>
        <p className="text-sm text-text-muted">
          {date(holiday.date)}
          {holiday.description && ` · ${holiday.description}`}
        </p>
      </div>
      {manage && (
        <Menu>
          <MenuTrigger asChild>
            <IconButton aria-label={`Actions for ${holiday.name}`} size="sm" icon={<MoreHorizontal aria-hidden="true" />} />
          </MenuTrigger>
          <MenuContent>
            <MenuItem onSelect={onEdit}>
              <Pencil aria-hidden="true" />
              Edit
            </MenuItem>
            <MenuItem onSelect={onDelete} className="text-danger-text [&_svg]:text-danger-text">
              <Trash2 aria-hidden="true" />
              Delete
            </MenuItem>
          </MenuContent>
        </Menu>
      )}
    </li>
  );
}

export function HolidaysPage() {
  const manage = usePermission('HOLIDAY_MANAGE');
  const toast = useToast();
  const invalidate = useInvalidateHolidays();
  const current = orgYear();
  const [year, setYear] = useState(current);
  const [editing, setEditing] = useState<Holiday | null>(null);
  const [dialogOpen, setDialogOpen] = useState(false);
  const [deleting, setDeleting] = useState<Holiday | null>(null);
  const holidays = useHolidays(year);
  const today = todayIso();
  const nextId = year === current ? holidays.data?.find((holiday) => holiday.date >= today)?.id : undefined;

  const openDialog = (holiday: Holiday | null) => {
    setEditing(holiday);
    setDialogOpen(true);
  };

  let body;
  if (holidays.isPending) {
    body = (
      <div className="flex flex-col gap-3" aria-busy="true">
        {Array.from({ length: 3 }, (_, index) => (
          <Skeleton key={index} className="h-40" />
        ))}
      </div>
    );
  } else if (holidays.isError) {
    body = (
      <Card>
        <ErrorState message={holidays.error.message} onRetry={() => void holidays.refetch()} />
      </Card>
    );
  } else if (holidays.data.length === 0) {
    body = (
      <Card>
        <EmptyState
          icon={TreePalm}
          title={`No holidays for ${year}`}
          description={manage ? 'Add the public and organisational holidays your offices observe.' : 'HR has not published holidays for this year yet.'}
          action={
            manage && (
              <Button onClick={() => openDialog(null)}>
                <Plus aria-hidden="true" />
                Add holiday
              </Button>
            )
          }
        />
      </Card>
    );
  } else {
    const months = new Map<string, Holiday[]>();
    for (const holiday of holidays.data) months.set(holiday.date.slice(0, 7), [...(months.get(holiday.date.slice(0, 7)) ?? []), holiday]);
    body = (
      <div className="flex flex-col gap-4">
        {[...months].map(([month, items]) => (
          <section key={month} aria-labelledby={`month-${month}`} className="overflow-hidden rounded-lg border border-border bg-surface shadow-1">
            <h2 id={`month-${month}`} className="border-b border-border bg-subtle px-4 py-2 text-sm font-semibold text-text sm:px-5">
              {monthName.format(toDate(`${month}-01`))}
              <span className="ml-2 font-normal text-text-muted">{items.length === 1 ? '1 holiday' : `${items.length} holidays`}</span>
            </h2>
            <ul className="divide-y divide-border">
              {items.map((holiday) => (
                <HolidayRow
                  key={holiday.id}
                  holiday={holiday}
                  next={holiday.id === nextId}
                  manage={manage}
                  onEdit={() => openDialog(holiday)}
                  onDelete={() => setDeleting(holiday)}
                />
              ))}
            </ul>
          </section>
        ))}
      </div>
    );
  }

  const years = [current - 1, current, current + 1, current + 2].map((value) => ({ value: String(value), label: String(value) }));
  return (
    <>
      <PageHeader
        title="Holidays"
        description={holidays.data ? `${holidays.data.length} ${holidays.data.length === 1 ? 'holiday' : 'holidays'} in ${year}. Holidays are never counted as leave days.` : 'Public and organisational holidays.'}
        actions={
          <>
            <Select aria-label="Year" className="w-28" options={years} value={String(year)} onValueChange={(value) => setYear(Number(value))} />
            {manage && (
              <Button onClick={() => openDialog(null)}>
                <Plus aria-hidden="true" />
                Add holiday
              </Button>
            )}
          </>
        }
      />
      {body}
      {manage && <HolidayDialog key={editing ? `${editing.id}-${editing.version}` : 'new'} holiday={editing} open={dialogOpen} onOpenChange={setDialogOpen} />}
      <ConfirmDialog
        open={deleting !== null}
        onOpenChange={(open) => !open && setDeleting(null)}
        title={`Delete ${deleting?.name ?? 'holiday'}?`}
        description={
          deleting &&
          `${date(deleting.date)} becomes a working day again. ${RECALCULATION} Leave covering it will use one more day; if that would overdraw a balance, the deletion is refused.`
        }
        confirmLabel="Delete holiday"
        onConfirm={async () => {
          if (!deleting) return;
          await api.del(`/api/holidays/${deleting.id}?version=${deleting.version}`);
          await invalidate();
          toast.success('Holiday deleted', `${deleting.name}, ${date(deleting.date)}`);
        }}
      />
    </>
  );
}
