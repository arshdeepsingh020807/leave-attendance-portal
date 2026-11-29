import { useState } from 'react';
import { zodResolver } from '@hookform/resolvers/zod';
import { useQuery, useQueryClient } from '@tanstack/react-query';
import { CalendarClock, Pencil, Plus } from 'lucide-react';
import { Controller, useForm, useWatch } from 'react-hook-form';
import { z } from 'zod';
import { Badge } from '@/components/ui/Badge';
import { Button } from '@/components/ui/Button';
import { Card, PageHeader, Skeleton } from '@/components/ui/Card';
import { Switch } from '@/components/ui/Checkbox';
import { Dialog } from '@/components/ui/Dialog';
import { Alert, EmptyState, ErrorState } from '@/components/ui/EmptyState';
import { FormField } from '@/components/ui/FormField';
import { Input } from '@/components/ui/Input';
import { useToast } from '@/components/ui/Toast';
import { api, ApiError } from '@/lib/api';
import { applyServerErrors } from '@/lib/forms';
import { queryKeys } from '@/lib/query';
import { cn, useSingleFlight } from '@/lib/utils';
import { TIME } from '@/features/attendance/CorrectionDialog';
import { formatMinutes, hhmm } from '@/features/attendance/time';

const DAYS = ['MONDAY', 'TUESDAY', 'WEDNESDAY', 'THURSDAY', 'FRIDAY', 'SATURDAY', 'SUNDAY'] as const;
type Day = (typeof DAYS)[number];
const dayLabel = (day: Day) => day.charAt(0) + day.slice(1, 3).toLowerCase();

interface Schedule {
  id: number;
  name: string;
  startTime: string;
  endTime: string;
  graceMinutes: number;
  halfDayMinutes: number;
  fullDayMinutes: number;
  workingDays: Day[];
  isDefault: boolean;
  version: number;
}

const minutes = (min: number, max: number, message: string) =>
  z.number({ error: message }).int(message).min(min, message).max(max, message);

const schema = z
  .object({
    name: z.string().trim().min(1, 'Enter a schedule name.').max(80, 'Use no more than 80 characters.'),
    startTime: z.string().regex(TIME, 'Enter a start time.'),
    endTime: z.string().regex(TIME, 'Enter an end time.'),
    graceMinutes: minutes(0, 120, 'Enter 0 to 120 minutes.'),
    halfDayMinutes: minutes(1, 1440, 'Enter 1 to 1440 minutes.'),
    fullDayMinutes: minutes(1, 1440, 'Enter 1 to 1440 minutes.'),
    workingDays: z.array(z.enum(DAYS)).min(1, 'Choose at least one working day.'),
    isDefault: z.boolean(),
  })
  .refine((values) => values.endTime > values.startTime, { message: 'The end time must be after the start time.', path: ['endTime'] })
  .refine((values) => values.fullDayMinutes > values.halfDayMinutes, {
    message: 'The full-day minimum must be longer than the half-day minimum.',
    path: ['fullDayMinutes'],
  });
type Values = z.infer<typeof schema>;
const FIELDS = ['name', 'startTime', 'endTime', 'graceMinutes', 'halfDayMinutes', 'fullDayMinutes', 'workingDays'] as const;

const blank: Values = {
  name: '',
  startTime: '09:30',
  endTime: '18:30',
  graceMinutes: 15,
  halfDayMinutes: 240,
  fullDayMinutes: 480,
  workingDays: ['MONDAY', 'TUESDAY', 'WEDNESDAY', 'THURSDAY', 'FRIDAY'],
  isDefault: false,
};

function ScheduleForm({ schedule, onDone }: { schedule: Schedule | null; onDone: () => void }) {
  const toast = useToast();
  const queryClient = useQueryClient();
  const [message, setMessage] = useState<string | null>(null);
  const form = useForm<Values>({
    resolver: zodResolver(schema),
    defaultValues: schedule ? { ...schedule, startTime: hhmm(schedule.startTime), endTime: hhmm(schedule.endTime) } : blank,
  });
  const { errors, isSubmitting } = form.formState;
  const number = { valueAsNumber: true } as const;

  const submit = useSingleFlight(async (values: Values) => {
    setMessage(null);
    const body = { ...values, name: values.name.trim(), version: schedule?.version };
    try {
      if (schedule) await api.put(`/api/work-schedules/${schedule.id}`, body);
      else await api.post('/api/work-schedules', body);
      await Promise.all([queryKeys.schedules, queryKeys.lookups].map((queryKey) => queryClient.invalidateQueries({ queryKey })));
      toast.success(schedule ? 'Schedule updated' : 'Schedule created', body.name);
      onDone();
    } catch (error) {
      if (error instanceof ApiError && error.code === 'DUPLICATE') {
        form.setError('name', { type: 'server', message: error.message }, { shouldFocus: true });
      } else if (error instanceof ApiError && error.code === 'STALE_VERSION') {
        await queryClient.invalidateQueries({ queryKey: queryKeys.schedules });
        setMessage('Someone else changed this schedule. Close the dialog to load the latest version, then try again.');
      } else {
        setMessage(applyServerErrors(error, form.setError, FIELDS));
      }
    }
  });

  const half = useWatch({ control: form.control, name: 'halfDayMinutes' });
  const full = useWatch({ control: form.control, name: 'fullDayMinutes' });
  return (
    <form noValidate onSubmit={form.handleSubmit(submit)} className="flex flex-col gap-4">
      {message && <Alert tone="danger">{message}</Alert>}
      <FormField label="Name" required error={errors.name?.message}>
        <Input autoComplete="off" {...form.register('name')} />
      </FormField>
      <div className="grid gap-4 sm:grid-cols-3">
        <FormField label="Start time" required error={errors.startTime?.message}>
          <Input type="time" className="tabular-nums" {...form.register('startTime')} />
        </FormField>
        <FormField label="End time" required error={errors.endTime?.message}>
          <Input type="time" className="tabular-nums" {...form.register('endTime')} />
        </FormField>
        <FormField label="Grace period" required hint="Minutes after the start before a check-in is late." error={errors.graceMinutes?.message}>
          <Input type="number" min={0} max={120} inputMode="numeric" {...form.register('graceMinutes', number)} />
        </FormField>
      </div>
      <div className="grid gap-4 sm:grid-cols-2">
        <FormField label="Half-day minimum" required hint={Number.isFinite(half) ? `${formatMinutes(half)} of work` : 'In minutes'} error={errors.halfDayMinutes?.message}>
          <Input type="number" min={1} max={1440} inputMode="numeric" {...form.register('halfDayMinutes', number)} />
        </FormField>
        <FormField label="Full-day minimum" required hint={Number.isFinite(full) ? `${formatMinutes(full)} of work` : 'In minutes'} error={errors.fullDayMinutes?.message}>
          <Input type="number" min={1} max={1440} inputMode="numeric" {...form.register('fullDayMinutes', number)} />
        </FormField>
      </div>
      <Controller
        control={form.control}
        name="workingDays"
        render={({ field }) => (
          <fieldset className="flex flex-col gap-1.5" aria-describedby={errors.workingDays ? 'working-days-error' : undefined}>
            <legend className="mb-1.5 text-sm font-medium text-text">
              Working days <span aria-hidden="true" className="text-danger-text">*</span>
              <span className="sr-only">(required)</span>
            </legend>
            <div className="flex flex-wrap gap-1.5">
              {DAYS.map((day) => {
                const on = field.value.includes(day);
                return (
                  <button
                    key={day}
                    type="button"
                    aria-pressed={on}
                    aria-label={day.charAt(0) + day.slice(1).toLowerCase()}
                    onClick={() => field.onChange(on ? field.value.filter((item) => item !== day) : DAYS.filter((item) => item === day || field.value.includes(item)))}
                    className={cn(
                      'h-9 min-w-12 rounded-md border px-2.5 text-sm font-medium transition-colors',
                      on ? 'border-accent bg-accent text-accent-fg' : 'border-border-strong bg-surface text-text-muted hover:bg-hover',
                    )}
                  >
                    {dayLabel(day)}
                  </button>
                );
              })}
            </div>
            {errors.workingDays && (
              <p id="working-days-error" className="text-sm text-danger-text">
                {errors.workingDays.message}
              </p>
            )}
          </fieldset>
        )}
      />
      <Controller
        control={form.control}
        name="isDefault"
        render={({ field }) => (
          <Switch
            label="Default schedule"
            description={
              schedule?.isDefault
                ? 'This is the default. To change it, make another schedule the default.'
                : 'New employees get the default schedule unless HR chooses another.'
            }
            checked={field.value}
            disabled={schedule?.isDefault}
            onCheckedChange={field.onChange}
          />
        )}
      />
      {schedule && <Alert tone="info">Changes apply to attendance recorded from now on for everyone on this schedule.</Alert>}
      <div className="-mx-5 -mb-5 flex flex-wrap justify-end gap-2 border-t border-border px-5 py-3">
        <Button variant="secondary" disabled={isSubmitting} onClick={onDone}>
          Cancel
        </Button>
        <Button type="submit" loading={isSubmitting}>
          {schedule ? 'Save changes' : 'Create schedule'}
        </Button>
      </div>
    </form>
  );
}

export function SchedulesPage() {
  const schedules = useQuery({ queryKey: queryKeys.schedules, queryFn: ({ signal }) => api.get<Schedule[]>('/api/work-schedules', undefined, signal) });
  const [editing, setEditing] = useState<Schedule | 'new' | null>(null);

  let body;
  if (schedules.isPending) {
    body = (
      <div className="grid gap-3 md:grid-cols-2" aria-busy="true">
        <Skeleton className="h-44" />
        <Skeleton className="h-44" />
      </div>
    );
  } else if (schedules.isError) {
    body = (
      <Card>
        <ErrorState message={schedules.error.message} onRetry={() => void schedules.refetch()} />
      </Card>
    );
  } else if (schedules.data.length === 0) {
    body = (
      <Card>
        <EmptyState icon={CalendarClock} title="No work schedules" description="Create a schedule to set working hours and days." />
      </Card>
    );
  } else {
    body = (
      <ul className="grid gap-3 md:grid-cols-2">
        {schedules.data.map((schedule) => (
          <li key={schedule.id} className="flex flex-col gap-4 rounded-lg border border-border bg-surface p-5 shadow-1">
            <div className="flex items-start justify-between gap-3">
              <div className="min-w-0">
                <h2 className="flex flex-wrap items-center gap-2 text-md font-semibold text-text">
                  {schedule.name}
                  {schedule.isDefault && <Badge tone="accent">Default</Badge>}
                </h2>
                <p className="mt-0.5 text-lg font-semibold text-text tabular-nums">
                  {hhmm(schedule.startTime)}–{hhmm(schedule.endTime)}
                </p>
              </div>
              <Button variant="ghost" size="sm" aria-label={`Edit ${schedule.name}`} onClick={() => setEditing(schedule)}>
                <Pencil aria-hidden="true" />
                Edit
              </Button>
            </div>
            <ul aria-label="Working days" className="flex flex-wrap gap-1">
              {DAYS.map((day) => {
                const on = schedule.workingDays.includes(day);
                return (
                  <li
                    key={day}
                    className={cn(
                      'inline-flex h-6 min-w-10 items-center justify-center rounded-md px-1.5 text-xs font-medium',
                      on ? 'bg-accent-soft text-accent-soft-text' : 'bg-subtle text-text-subtle line-through',
                    )}
                  >
                    {dayLabel(day)}
                    <span className="sr-only">{on ? ' working' : ' off'}</span>
                  </li>
                );
              })}
            </ul>
            <dl className="grid grid-cols-3 gap-3 border-t border-border pt-3">
              {(
                [
                  ['Grace', `${schedule.graceMinutes} min`],
                  ['Half day', formatMinutes(schedule.halfDayMinutes)],
                  ['Full day', formatMinutes(schedule.fullDayMinutes)],
                ] as const
              ).map(([label, value]) => (
                <div key={label}>
                  <dt className="text-sm text-text-muted">{label}</dt>
                  <dd className="text-base font-medium text-text tabular-nums">{value}</dd>
                </div>
              ))}
            </dl>
          </li>
        ))}
      </ul>
    );
  }

  return (
    <>
      <PageHeader
        title="Work schedules"
        description="Working hours, grace periods and day thresholds used to judge attendance."
        actions={
          <Button onClick={() => setEditing('new')}>
            <Plus aria-hidden="true" />
            New schedule
          </Button>
        }
      />
      {body}
      <Dialog open={editing !== null} onOpenChange={(open) => !open && setEditing(null)} size="lg" title={editing === 'new' ? 'New work schedule' : 'Edit work schedule'}>
        {editing !== null && <ScheduleForm schedule={editing === 'new' ? null : editing} onDone={() => setEditing(null)} />}
      </Dialog>
    </>
  );
}
