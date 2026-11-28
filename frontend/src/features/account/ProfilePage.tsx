import { useState, type ReactNode } from 'react';
import { zodResolver } from '@hookform/resolvers/zod';
import { useQuery, useQueryClient } from '@tanstack/react-query';
import { useForm } from 'react-hook-form';
import { z } from 'zod';
import { Button } from '@/components/ui/Button';
import { Card, Skeleton } from '@/components/ui/Card';
import { Alert, ErrorState } from '@/components/ui/EmptyState';
import { FormField } from '@/components/ui/FormField';
import { DateInput, Input, Textarea } from '@/components/ui/Input';
import { useToast } from '@/components/ui/Toast';
import { api, ApiError } from '@/lib/api';
import { formatDate } from '@/lib/format';
import { applyServerErrors } from '@/lib/forms';
import { queryKeys } from '@/lib/query';
import { useSingleFlight } from '@/lib/utils';

interface Profile {
  employeeId: number;
  employeeCode: string;
  firstName: string;
  lastName: string;
  email: string;
  designation: string;
  department: string;
  managerName: string | null;
  joiningDate: string;
  employmentType: string;
  phone: string | null;
  dateOfBirth: string | null;
  address: string | null;
  emergencyContactName: string | null;
  emergencyContactPhone: string | null;
  version: number;
}

/** Same rule as the server: an optional + and 7 to 19 digits, spaces, hyphens or brackets. */
const PHONE = /^\+?[0-9][0-9 ()-]{5,17}[0-9]$/;
const phone = z
  .string()
  .trim()
  .refine((value) => value === '' || PHONE.test(value), 'Enter a valid phone number, such as +91 98765 43210.');

function today(): string {
  const now = new Date();
  return new Date(now.getTime() - now.getTimezoneOffset() * 60_000).toISOString().slice(0, 10);
}

const schema = z.object({
  phone,
  dateOfBirth: z.string().refine((value) => value === '' || value < today(), 'Enter a date in the past.'),
  address: z.string().trim().max(300, 'Use no more than 300 characters.'),
  emergencyContactName: z.string().trim().max(100, 'Use no more than 100 characters.'),
  emergencyContactPhone: phone,
});

type Values = z.infer<typeof schema>;
const editable = ['phone', 'dateOfBirth', 'address', 'emergencyContactName', 'emergencyContactPhone'] as const;

function toValues(profile: Profile): Values {
  return Object.fromEntries(editable.map((field) => [field, profile[field] ?? ''])) as Values;
}

function humanise(value: string): string {
  const text = value.replaceAll('_', ' ').toLowerCase();
  return text.charAt(0).toUpperCase() + text.slice(1);
}

function ReadOnly({ label, children }: { label: string; children: ReactNode }) {
  return (
    <div className="min-w-0">
      <dt className="text-sm text-text-muted">{label}</dt>
      <dd className="mt-0.5 truncate text-base text-text">{children}</dd>
    </div>
  );
}

function ProfileForm({ profile, onReload }: { profile: Profile; onReload: () => void }) {
  const queryClient = useQueryClient();
  const toast = useToast();
  const [formError, setFormError] = useState<string | null>(null);
  const [stale, setStale] = useState(false);
  const form = useForm<Values>({ resolver: zodResolver(schema), defaultValues: toValues(profile) });
  const { errors, isSubmitting, isDirty } = form.formState;

  const submit = useSingleFlight(async (values: Values) => {
    setFormError(null);
    const body = {
      ...Object.fromEntries(editable.map((field) => [field, values[field] || null])),
      version: profile.version,
    };
    try {
      const updated = await api.put<Profile | undefined>('/api/me/profile', body);
      if (updated) queryClient.setQueryData(queryKeys.profile, updated);
      else await queryClient.invalidateQueries({ queryKey: queryKeys.profile });
      toast.success('Profile updated');
    } catch (error) {
      if (error instanceof ApiError && error.code === 'STALE_VERSION') setStale(true);
      else setFormError(applyServerErrors(error, form.setError, editable));
    }
  });

  return (
    <form noValidate onSubmit={form.handleSubmit(submit)} className="flex flex-col gap-6">
      <Card title="Employment details" description="These details are managed by HR. Contact HR if anything is wrong.">
        <dl className="grid gap-x-6 gap-y-4 sm:grid-cols-2 lg:grid-cols-3">
          <ReadOnly label="Name">{`${profile.firstName} ${profile.lastName}`}</ReadOnly>
          <ReadOnly label="Employee ID">{profile.employeeCode}</ReadOnly>
          <ReadOnly label="Work email">{profile.email}</ReadOnly>
          <ReadOnly label="Designation">{profile.designation}</ReadOnly>
          <ReadOnly label="Department">{profile.department}</ReadOnly>
          <ReadOnly label="Reporting manager">{profile.managerName ?? 'Not assigned'}</ReadOnly>
          <ReadOnly label="Joining date">{formatDate(profile.joiningDate)}</ReadOnly>
          <ReadOnly label="Employment type">{humanise(profile.employmentType)}</ReadOnly>
        </dl>
      </Card>

      <Card title="Personal details" description="You can keep these up to date yourself.">
        {stale && (
          <Alert tone="warning" className="mb-5">
            <span className="flex flex-wrap items-center justify-between gap-2">
              Your profile was changed elsewhere. Reload to see the latest details, then make your changes again.
              <Button size="sm" variant="secondary" onClick={onReload}>
                Reload profile
              </Button>
            </span>
          </Alert>
        )}
        {formError && (
          <Alert tone="danger" className="mb-5">
            {formError}
          </Alert>
        )}
        <div className="grid gap-x-6 gap-y-4 sm:grid-cols-2">
          <FormField label="Phone" error={errors.phone?.message}>
            <Input type="tel" autoComplete="tel" {...form.register('phone')} />
          </FormField>
          <FormField label="Date of birth" error={errors.dateOfBirth?.message}>
            <DateInput max={today()} {...form.register('dateOfBirth')} />
          </FormField>
          <FormField label="Address" error={errors.address?.message} className="sm:col-span-2">
            <Textarea autoComplete="street-address" {...form.register('address')} />
          </FormField>
          <FormField label="Emergency contact name" error={errors.emergencyContactName?.message}>
            <Input autoComplete="off" {...form.register('emergencyContactName')} />
          </FormField>
          <FormField label="Emergency contact phone" error={errors.emergencyContactPhone?.message}>
            <Input type="tel" autoComplete="off" {...form.register('emergencyContactPhone')} />
          </FormField>
        </div>
        <div className="mt-6 flex flex-wrap justify-end gap-2 border-t border-border pt-4">
          <Button variant="secondary" disabled={!isDirty || isSubmitting} onClick={() => form.reset()}>
            Discard changes
          </Button>
          <Button type="submit" loading={isSubmitting} disabled={!isDirty}>
            Save changes
          </Button>
        </div>
      </Card>
    </form>
  );
}

export function ProfilePage() {
  const profile = useQuery({ queryKey: queryKeys.profile, queryFn: () => api.get<Profile>('/api/me/profile') });

  if (profile.isPending) {
    return (
      <div className="flex flex-col gap-6" aria-busy="true">
        <Skeleton className="h-40" />
        <Skeleton className="h-72" />
      </div>
    );
  }
  if (profile.isError) {
    return (
      <Card>
        <ErrorState message={profile.error.message} onRetry={() => void profile.refetch()} />
      </Card>
    );
  }
  return (
    <ProfileForm
      key={profile.data.version}
      profile={profile.data}
      onReload={() => void profile.refetch()}
    />
  );
}
