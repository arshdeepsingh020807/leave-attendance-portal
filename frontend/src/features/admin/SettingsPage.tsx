import { useMemo, useState } from 'react';
import { zodResolver } from '@hookform/resolvers/zod';
import { useQuery, useQueryClient } from '@tanstack/react-query';
import { CalendarClock } from 'lucide-react';
import { Controller, useForm, useWatch } from 'react-hook-form';
import { Link } from 'react-router';
import { z } from 'zod';
import { Button } from '@/components/ui/Button';
import { Card, PageHeader, Skeleton } from '@/components/ui/Card';
import { Switch } from '@/components/ui/Checkbox';
import { Alert, ErrorState } from '@/components/ui/EmptyState';
import { FormField } from '@/components/ui/FormField';
import { Input, Textarea } from '@/components/ui/Input';
import { useToast } from '@/components/ui/Toast';
import { api, ApiError } from '@/lib/api';
import { applyServerErrors } from '@/lib/forms';
import { queryKeys } from '@/lib/query';
import { useSingleFlight } from '@/lib/utils';
import { Combobox, type ComboOption } from '@/features/people/Combobox';

interface Settings {
  name: string;
  address: string | null;
  timezone: string;
  holidayReminderDays: number;
  correctionWindowDays: number;
  compOffValidityDays: number;
  recalcOnHolidayChange: boolean;
  version: number;
}

const range = (min: number, max: number, unit: string) =>
  z.number({ error: `Enter ${min} to ${max} ${unit}.` }).int(`Enter a whole number of ${unit}.`).min(min, `Enter ${min} to ${max} ${unit}.`).max(max, `Enter ${min} to ${max} ${unit}.`);

const schema = z.object({
  name: z.string().trim().min(1, 'Enter the organisation name.').max(120, 'Use no more than 120 characters.'),
  address: z.string().trim().max(300, 'Use no more than 300 characters.'),
  timezone: z.string().min(1, 'Choose a time zone.'),
  holidayReminderDays: range(0, 30, 'days'),
  correctionWindowDays: range(1, 90, 'days'),
  compOffValidityDays: range(1, 365, 'days'),
  recalcOnHolidayChange: z.boolean(),
});
type Values = z.infer<typeof schema>;
const FIELDS = ['name', 'address', 'timezone', 'holidayReminderDays', 'correctionWindowDays', 'compOffValidityDays'] as const;

function offsetOf(zone: string): string {
  try {
    const part = new Intl.DateTimeFormat('en-GB', { timeZone: zone, timeZoneName: 'shortOffset' })
      .formatToParts(new Date())
      .find((item) => item.type === 'timeZoneName');
    return part?.value.replace('GMT', 'UTC') ?? '';
  } catch {
    return '';
  }
}

/** Every IANA zone the browser knows, plus UTC and the saved zone in case the browser's list lacks them. */
export function timeZoneOptions(current: string): ComboOption[] {
  const zones = new Set([...Intl.supportedValuesOf('timeZone'), 'UTC', current]);
  return [...zones]
    .sort((a, b) => a.localeCompare(b))
    .map((zone) => ({ value: zone, label: zone.replaceAll('_', ' '), detail: offsetOf(zone) }));
}

function SettingsForm({ settings, onReload }: { settings: Settings; onReload: () => void }) {
  const toast = useToast();
  const queryClient = useQueryClient();
  const [formError, setFormError] = useState<string | null>(null);
  const [stale, setStale] = useState(false);
  const zones = useMemo(() => timeZoneOptions(settings.timezone), [settings.timezone]);
  const form = useForm<Values>({ resolver: zodResolver(schema), defaultValues: { ...settings, address: settings.address ?? '' } });
  const { errors, isSubmitting, isDirty } = form.formState;
  const zoneChanged = useWatch({ control: form.control, name: 'timezone' }) !== settings.timezone;

  const submit = useSingleFlight(async (values: Values) => {
    setFormError(null);
    try {
      const saved = await api.put<Settings>('/api/settings', {
        ...values,
        name: values.name.trim(),
        address: values.address.trim() || null,
        version: settings.version,
      });
      queryClient.setQueryData(queryKeys.settings, saved);
      await queryClient.invalidateQueries({ queryKey: queryKeys.authConfig });
      toast.success('Settings saved', zoneChanged ? 'The new time zone applies to attendance recorded from now on.' : undefined);
    } catch (error) {
      if (error instanceof ApiError && error.code === 'STALE_VERSION') setStale(true);
      else setFormError(applyServerErrors(error, form.setError, FIELDS));
    }
  });

  const number = { valueAsNumber: true } as const;
  return (
    <form noValidate onSubmit={form.handleSubmit(submit)} className="flex flex-col gap-6">
      {stale && (
        <Alert tone="warning">
          <span className="flex flex-wrap items-center justify-between gap-2">
            Someone else saved the settings while you were editing. Reload to see their changes, then make yours again.
            <Button size="sm" variant="secondary" onClick={onReload}>
              Reload settings
            </Button>
          </span>
        </Alert>
      )}
      {formError && <Alert tone="danger">{formError}</Alert>}
      <Card title="Organisation" description="Shown on the sign-in page, in emails and on exported reports.">
        <div className="grid gap-x-6 gap-y-4 sm:grid-cols-2">
          <FormField label="Organisation name" required error={errors.name?.message}>
            <Input autoComplete="organization" {...form.register('name')} />
          </FormField>
          <FormField
            label="Time zone"
            required
            error={errors.timezone?.message}
            hint={zoneChanged ? 'Changing the zone affects only attendance recorded after you save. Past records keep their dates.' : 'Work dates and check-in times follow this zone.'}
          >
            <Controller
              control={form.control}
              name="timezone"
              render={({ field }) => (
                <Combobox
                  options={zones}
                  value={field.value}
                  onValueChange={(value) => field.onChange(value)}
                  searchPlaceholder="Search time zones"
                  emptyMessage="No time zone matches."
                />
              )}
            />
          </FormField>
          <FormField label="Address" error={errors.address?.message} className="sm:col-span-2">
            <Textarea maxLength={300} autoComplete="street-address" {...form.register('address')} />
          </FormField>
        </div>
      </Card>
      <Card title="Rules" description="Defaults that apply to every employee.">
        <div className="grid gap-x-6 gap-y-4 sm:grid-cols-3">
          <FormField label="Holiday reminder" required hint="Days before a holiday to notify everyone; 0 turns reminders off." error={errors.holidayReminderDays?.message}>
            <Input type="number" min={0} max={30} inputMode="numeric" {...form.register('holidayReminderDays', number)} />
          </FormField>
          <FormField label="Correction window" required hint="How many days back employees can request attendance corrections." error={errors.correctionWindowDays?.message}>
            <Input type="number" min={1} max={90} inputMode="numeric" {...form.register('correctionWindowDays', number)} />
          </FormField>
          <FormField label="Comp-off validity" required hint="Days a comp-off credit stays usable before it expires." error={errors.compOffValidityDays?.message}>
            <Input type="number" min={1} max={365} inputMode="numeric" {...form.register('compOffValidityDays', number)} />
          </FormField>
        </div>
        <Controller
          control={form.control}
          name="recalcOnHolidayChange"
          render={({ field }) => (
            <Switch
              className="mt-6 border-t border-border pt-5"
              label="Recalculate leave when holidays change"
              description="Adding or removing a holiday re-quotes pending and future approved leave, and posts the difference to balances."
              checked={field.value}
              onCheckedChange={field.onChange}
            />
          )}
        />
      </Card>
      <div className="flex flex-wrap items-center justify-between gap-3">
        <Link to="/admin/schedules" className="inline-flex items-center gap-1.5 text-base text-accent-text hover:underline">
          <CalendarClock aria-hidden="true" className="size-4" />
          Manage work schedules
        </Link>
        <div className="flex gap-2">
          <Button variant="secondary" disabled={!isDirty || isSubmitting} onClick={() => form.reset()}>
            Discard changes
          </Button>
          <Button type="submit" loading={isSubmitting} disabled={!isDirty}>
            Save settings
          </Button>
        </div>
      </div>
    </form>
  );
}

export function SettingsPage() {
  const settings = useQuery({ queryKey: queryKeys.settings, queryFn: ({ signal }) => api.get<Settings>('/api/settings', undefined, signal) });
  return (
    <div className="mx-auto max-w-4xl">
      <PageHeader title="Organisation settings" description="Name, time zone and the rules that apply across the organisation." />
      {settings.isPending ? (
        <div className="flex flex-col gap-6" aria-busy="true">
          <Skeleton className="h-64" />
          <Skeleton className="h-56" />
        </div>
      ) : settings.isError ? (
        <Card>
          <ErrorState message={settings.error.message} onRetry={() => void settings.refetch()} />
        </Card>
      ) : (
        <SettingsForm key={settings.data.version} settings={settings.data} onReload={() => void settings.refetch()} />
      )}
    </div>
  );
}
