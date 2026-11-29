import { useState } from 'react';
import { zodResolver } from '@hookform/resolvers/zod';
import { useQueryClient } from '@tanstack/react-query';
import { useForm } from 'react-hook-form';
import { z } from 'zod';
import { Button } from '@/components/ui/Button';
import { Dialog } from '@/components/ui/Dialog';
import { Alert } from '@/components/ui/EmptyState';
import { FormField } from '@/components/ui/FormField';
import { DateInput, Input, Textarea } from '@/components/ui/Input';
import { useToast } from '@/components/ui/Toast';
import { api } from '@/lib/api';
import { formatDate } from '@/lib/format';
import { applyServerErrors } from '@/lib/forms';
import { queryKeys } from '@/lib/query';
import { useSingleFlight } from '@/lib/utils';
import { addDays } from './time';

export const TIME = /^([01]\d|2[0-3]):[0-5]\d$/;

/** Check-in and check-out as "HH:mm" with check-out later, plus a 5–1000 character reason, as the server requires. */
export const timesAndReason = {
  checkIn: z.string().regex(TIME, 'Enter the check-in time.'),
  checkOut: z.string().regex(TIME, 'Enter the check-out time.'),
  reason: z.string().trim().min(5, 'The reason must be 5 to 1000 characters.').max(1000, 'The reason must be 5 to 1000 characters.'),
};

export const checkOutAfterCheckIn = (values: { checkIn: string; checkOut: string }) =>
  !TIME.test(values.checkIn) || !TIME.test(values.checkOut) || values.checkOut > values.checkIn;

const outAfterIn = { message: 'Check-out must be later than check-in.', path: ['checkOut'] };

function schemaFor(today: string | undefined) {
  return z
    .object({
      workDate: z
        .string()
        .min(1, 'Enter the date to correct.')
        .refine((value) => !today || value < today, 'Corrections are only for past days. Use check-in and check-out for today.'),
      ...timesAndReason,
    })
    .refine(checkOutAfterCheckIn, outAfterIn);
}

type Values = z.infer<ReturnType<typeof schemaFor>>;
const fields = ['workDate', 'checkIn', 'checkOut', 'reason'] as const;

export interface CorrectionDefaults {
  workDate?: string;
  checkIn?: string;
  checkOut?: string;
}

interface CorrectionDialogProps {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  /** The organisation's current date; corrections are for earlier days. */
  today: string | undefined;
  defaults?: CorrectionDefaults;
}

function CorrectionForm({ today, defaults, onDone }: { today: string | undefined; defaults?: CorrectionDefaults; onDone: () => void }) {
  const queryClient = useQueryClient();
  const toast = useToast();
  const [formError, setFormError] = useState<string | null>(null);
  const form = useForm<Values>({
    resolver: zodResolver(schemaFor(today)),
    defaultValues: { workDate: defaults?.workDate ?? '', checkIn: defaults?.checkIn ?? '', checkOut: defaults?.checkOut ?? '', reason: '' },
  });
  const { errors, isSubmitting } = form.formState;

  const submit = useSingleFlight(async (values: Values) => {
    setFormError(null);
    try {
      await api.post('/api/attendance-corrections', { ...values, reason: values.reason.trim() });
      await Promise.all([
        queryClient.invalidateQueries({ queryKey: queryKeys.corrections.all }),
        queryClient.invalidateQueries({ queryKey: queryKeys.attendance.all }),
      ]);
      toast.success('Correction requested', `HR will review your times for ${formatDate(values.workDate)}.`);
      onDone();
    } catch (error) {
      setFormError(applyServerErrors(error, form.setError, fields));
    }
  });

  return (
    <form id="correction-form" noValidate onSubmit={form.handleSubmit(submit)} className="flex flex-col gap-4">
      <Alert tone="info">
        Ask for a correction when you forgot to check out or your times are wrong. Corrections are for past days within
        your organisation&apos;s correction window, and HR reviews each one.
      </Alert>
      {formError && <Alert tone="danger">{formError}</Alert>}
      <FormField label="Date" required error={errors.workDate?.message}>
        <DateInput max={today ? addDays(today, -1) : undefined} {...form.register('workDate')} />
      </FormField>
      <div className="grid gap-4 sm:grid-cols-2">
        <FormField label="Check-in time" required error={errors.checkIn?.message}>
          <Input type="time" className="tabular-nums" {...form.register('checkIn')} />
        </FormField>
        <FormField label="Check-out time" required error={errors.checkOut?.message}>
          <Input type="time" className="tabular-nums" {...form.register('checkOut')} />
        </FormField>
      </div>
      <FormField label="Reason" required hint="For example: forgot to check out after the client visit." error={errors.reason?.message}>
        <Textarea maxLength={1000} {...form.register('reason')} />
      </FormField>
      <div className="-mx-5 -mb-5 flex flex-wrap justify-end gap-2 border-t border-border px-5 py-3">
        <Button variant="secondary" disabled={isSubmitting} onClick={onDone}>
          Cancel
        </Button>
        <Button type="submit" loading={isSubmitting}>
          Submit request
        </Button>
      </div>
    </form>
  );
}

export function CorrectionDialog({ open, onOpenChange, today, defaults }: CorrectionDialogProps) {
  return (
    <Dialog open={open} onOpenChange={onOpenChange} title="Request an attendance correction">
      {open && <CorrectionForm today={today} defaults={defaults} onDone={() => onOpenChange(false)} />}
    </Dialog>
  );
}
