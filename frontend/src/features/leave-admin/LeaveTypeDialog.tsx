import { useState } from 'react';
import { zodResolver } from '@hookform/resolvers/zod';
import { useQueryClient } from '@tanstack/react-query';
import { Check } from 'lucide-react';
import { Controller, useForm } from 'react-hook-form';
import { z } from 'zod';
import { Button } from '@/components/ui/Button';
import { Switch } from '@/components/ui/Checkbox';
import { Dialog } from '@/components/ui/Dialog';
import { Alert } from '@/components/ui/EmptyState';
import { FormField } from '@/components/ui/FormField';
import { Input, Textarea } from '@/components/ui/Input';
import { useToast } from '@/components/ui/Toast';
import { api, ApiError } from '@/lib/api';
import { applyServerErrors } from '@/lib/forms';
import { queryKeys } from '@/lib/query';
import { cn, useSingleFlight } from '@/lib/utils';
import type { LeaveType } from '@/features/leave/api';

/** Colours with at least 3:1 contrast on white, distinct from one another; includes the seeded leave type colours. */
const PALETTE: readonly { value: string; name: string }[] = [
  { value: '#2563eb', name: 'Blue' },
  { value: '#4f46e5', name: 'Indigo' },
  { value: '#7c3aed', name: 'Violet' },
  { value: '#db2777', name: 'Pink' },
  { value: '#e11d48', name: 'Rose' },
  { value: '#ea580c', name: 'Orange' },
  { value: '#d97706', name: 'Amber' },
  { value: '#4d7c0f', name: 'Olive' },
  { value: '#16a34a', name: 'Green' },
  { value: '#0d9488', name: 'Teal' },
  { value: '#0891b2', name: 'Cyan' },
  { value: '#475569', name: 'Slate' },
];

const whole = (min: number, max: number, message: string) =>
  z.string().trim().refine((value) => /^\d+$/.test(value) && Number(value) >= min && Number(value) <= max, message);

const schema = z.object({
  code: z.string().trim().regex(/^[A-Z][A-Z0-9_]{1,9}$/, 'Use 2 to 10 capital letters, digits or underscores, starting with a letter.'),
  name: z.string().trim().min(1, 'Enter a name.').max(60, 'Use at most 60 characters.'),
  description: z.string().trim().max(300, 'Use at most 300 characters.'),
  color: z.string().regex(/^#[0-9a-fA-F]{6}$/, 'Choose a colour.'),
  paid: z.boolean(),
  requiresBalance: z.boolean(),
  allowHalfDay: z.boolean(),
  compOff: z.boolean(),
  active: z.boolean(),
  maxBackdateDays: whole(0, 90, 'Back-dating must be between 0 and 90 days.'),
  maxConsecutiveDays: z.string().trim().refine((value) => value === '' || (/^\d+$/.test(value) && Number(value) >= 1 && Number(value) <= 365), 'Leave blank for no limit, or enter 1 to 365 days.'),
  sortOrder: whole(0, 999, 'The sort order must be between 0 and 999.'),
});
type Values = z.infer<typeof schema>;
const FIELDS = ['code', 'name', 'description', 'color', 'maxBackdateDays', 'maxConsecutiveDays', 'sortOrder'] as const;

function defaults(type: LeaveType | null, nextSort: number): Values {
  return {
    code: type?.code ?? '',
    name: type?.name ?? '',
    description: type?.description ?? '',
    color: type?.color ?? PALETTE[0]?.value ?? '#2563eb',
    paid: type?.paid ?? true,
    requiresBalance: type?.requiresBalance ?? true,
    allowHalfDay: type?.allowHalfDay ?? true,
    compOff: type?.compOff ?? false,
    active: type?.active ?? true,
    maxBackdateDays: String(type?.maxBackdateDays ?? 0),
    maxConsecutiveDays: type?.maxConsecutiveDays === null || type?.maxConsecutiveDays === undefined ? '' : String(type.maxConsecutiveDays),
    sortOrder: String(type?.sortOrder ?? nextSort),
  };
}

function ColourPicker({ value, onChange, error }: { value: string; onChange: (value: string) => void; error?: string }) {
  const options = PALETTE.some((option) => option.value.toLowerCase() === value.toLowerCase()) ? PALETTE : [...PALETTE, { value, name: 'Current colour' }];
  return (
    <fieldset>
      <legend className="mb-1.5 text-sm font-medium text-text">Colour</legend>
      <div role="radiogroup" aria-label="Colour" className="flex flex-wrap gap-2">
        {options.map((option) => {
          const selected = option.value.toLowerCase() === value.toLowerCase();
          return (
            <button
              key={option.value}
              type="button"
              role="radio"
              aria-checked={selected}
              aria-label={option.name}
              title={option.name}
              onClick={() => onChange(option.value)}
              style={{ backgroundColor: option.value }}
              className={cn('flex size-8 items-center justify-center rounded-full text-accent-fg ring-offset-2 ring-offset-surface transition-shadow', selected && 'ring-2 ring-text')}
            >
              {selected && <Check aria-hidden="true" className="size-4" strokeWidth={3} />}
            </button>
          );
        })}
      </div>
      <p className="mt-1.5 text-sm text-text-muted">Shown beside the name in calendars and balances, never on its own.</p>
      {error && <p className="mt-1 text-sm text-danger-text">{error}</p>}
    </fieldset>
  );
}

interface LeaveTypeDialogProps {
  type: LeaveType | null;
  open: boolean;
  nextSort: number;
  onOpenChange: (open: boolean) => void;
}

export function LeaveTypeDialog({ type, open, nextSort, onOpenChange }: LeaveTypeDialogProps) {
  const toast = useToast();
  const queryClient = useQueryClient();
  const [formError, setFormError] = useState<string | null>(null);
  const form = useForm<Values>({ resolver: zodResolver(schema), defaultValues: defaults(type, nextSort) });
  const { errors, isSubmitting } = form.formState;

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
    const body = {
      ...values,
      name: values.name.trim(),
      description: values.description.trim() || null,
      maxBackdateDays: Number(values.maxBackdateDays),
      maxConsecutiveDays: values.maxConsecutiveDays === '' ? null : Number(values.maxConsecutiveDays),
      sortOrder: Number(values.sortOrder),
      version: type?.version,
    };
    try {
      if (type) await api.put(`/api/leave-types/${type.id}`, body);
      else await api.post('/api/leave-types', body);
      await queryClient.invalidateQueries({ queryKey: queryKeys.leave.all });
      toast.success(type ? 'Leave type updated' : 'Leave type created', body.name);
      close(false);
    } catch (error) {
      if (error instanceof ApiError && error.code === 'STALE_VERSION') {
        await queryClient.invalidateQueries({ queryKey: queryKeys.leave.all });
        setFormError('Someone else changed this leave type. Close the dialog and open it again to see the latest settings.');
      } else {
        setFormError(applyServerErrors(error, form.setError, FIELDS));
      }
    }
  });

  const toggle = (name: 'paid' | 'requiresBalance' | 'allowHalfDay' | 'compOff' | 'active', label: string, description: string) => (
    <Controller
      control={form.control}
      name={name}
      render={({ field }) => <Switch label={label} description={description} checked={field.value} onCheckedChange={field.onChange} />}
    />
  );

  return (
    <Dialog
      open={open}
      onOpenChange={close}
      size="lg"
      title={type ? `Edit ${type.name}` : 'New leave type'}
      description="Changes apply to new requests. Existing requests keep the days they were approved for."
      footer={
        <>
          <Button variant="secondary" disabled={isSubmitting} onClick={() => close(false)}>
            Cancel
          </Button>
          <Button type="submit" form="leave-type-form" loading={isSubmitting}>
            {type ? 'Save changes' : 'Create leave type'}
          </Button>
        </>
      }
    >
      <form id="leave-type-form" noValidate onSubmit={form.handleSubmit(submit)} className="flex flex-col gap-5">
        {formError && <Alert tone="danger">{formError}</Alert>}
        <div className="grid gap-4 sm:grid-cols-[10rem_minmax(0,1fr)]">
          <FormField label="Code" required={!type} error={errors.code?.message} hint={type ? 'Codes cannot be changed.' : 'For example EL.'}>
            <Input
              disabled={Boolean(type)}
              autoCapitalize="characters"
              className="font-mono uppercase"
              {...form.register('code', { setValueAs: (value: string) => value.toUpperCase() })}
            />
          </FormField>
          <FormField label="Name" required error={errors.name?.message}>
            <Input {...form.register('name')} />
          </FormField>
        </div>
        <FormField label="Description" error={errors.description?.message} hint="Shown to employees when they apply.">
          <Textarea rows={2} {...form.register('description')} />
        </FormField>
        <Controller control={form.control} name="color" render={({ field }) => <ColourPicker value={field.value} onChange={field.onChange} error={errors.color?.message} />} />
        <div className="grid gap-4 sm:grid-cols-3">
          <FormField label="Back-dating (days)" required error={errors.maxBackdateDays?.message} hint="0 means no past dates.">
            <Input inputMode="numeric" {...form.register('maxBackdateDays')} />
          </FormField>
          <FormField label="Maximum length (days)" error={errors.maxConsecutiveDays?.message} hint="Blank for no limit.">
            <Input inputMode="numeric" {...form.register('maxConsecutiveDays')} />
          </FormField>
          <FormField label="Sort order" required error={errors.sortOrder?.message} hint="Lower comes first.">
            <Input inputMode="numeric" {...form.register('sortOrder')} />
          </FormField>
        </div>
        <div className="flex flex-col gap-4 rounded-md border border-border p-4">
          {toggle('paid', 'Paid leave', 'Employees are paid for these days.')}
          {toggle('requiresBalance', 'Needs a balance', 'Requests are checked against the employee’s balance. Turn off for unpaid leave.')}
          {toggle('allowHalfDay', 'Half days allowed', 'Single-day requests can be taken as a morning or afternoon.')}
          {toggle('compOff', 'Holds comp-off credits', 'Approved weekend and holiday work is credited here. Only one type can do this.')}
          {toggle('active', 'Active', 'Inactive types cannot be chosen for new requests.')}
        </div>
      </form>
    </Dialog>
  );
}
