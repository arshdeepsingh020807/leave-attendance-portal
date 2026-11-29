import { useState } from 'react';
import { Button } from '@/components/ui/Button';
import { Dialog } from '@/components/ui/Dialog';
import { Alert } from '@/components/ui/EmptyState';
import { FormField } from '@/components/ui/FormField';
import { DateInput, Textarea } from '@/components/ui/Input';
import { ApiError } from '@/lib/api';
import { useSingleFlight } from '@/lib/utils';
import type { LeaveActionBody } from './api';
import { formatRange } from './display';

export type ActionKind = LeaveActionBody['action'];

interface Copy {
  title: string;
  description: string;
  confirm: string;
  remarks: string;
  required: boolean;
  tone: 'primary' | 'danger';
}

const COPY: Record<ActionKind, Copy> = {
  approve: {
    title: 'Approve leave',
    description: 'The request moves to the next stage, and the employee is notified.',
    confirm: 'Approve',
    remarks: 'Remarks',
    required: false,
    tone: 'primary',
  },
  reject: {
    title: 'Reject leave',
    description: 'Reserved days go back to the balance. The employee sees your remarks.',
    confirm: 'Reject',
    remarks: 'Reason for rejecting',
    required: true,
    tone: 'danger',
  },
  cancel: {
    title: 'Cancel this leave request?',
    description: 'The days go back to the balance and approvers are told. This cannot be undone.',
    confirm: 'Cancel request',
    remarks: 'Reason',
    required: false,
    tone: 'danger',
  },
  curtail: {
    title: 'Shorten leave',
    description: 'The leave ends earlier than approved. The days after the new end date are returned to the balance.',
    confirm: 'Shorten leave',
    remarks: 'Reason for shortening',
    required: true,
    tone: 'primary',
  },
};

interface ActionDialogProps {
  kind: ActionKind | null;
  /** The request being acted on, for the curtail date limits and the dialog subtitle. */
  request: { employeeName: string; typeName: string; startDate: string; endDate: string };
  onOpenChange: (open: boolean) => void;
  onSubmit: (body: LeaveActionBody) => Promise<unknown>;
  /** Called instead of showing the error when the request changed since it was loaded. */
  onStale: (message: string) => void;
}

function dayBefore(iso: string): string {
  const date = new Date(`${iso}T00:00:00Z`);
  date.setUTCDate(date.getUTCDate() - 1);
  return date.toISOString().slice(0, 10);
}

export function isStale(error: unknown): error is ApiError {
  return error instanceof ApiError && (error.code === 'STALE_VERSION' || error.code === 'INVALID_TRANSITION');
}

/** Approve, reject, cancel and curtail share one dialog: remarks (required for reject and curtail), plus a date for curtail. */
export function ActionDialog({ kind, request, onOpenChange, onSubmit, onStale }: ActionDialogProps) {
  const [remarks, setRemarks] = useState('');
  const [endDate, setEndDate] = useState('');
  const [errors, setErrors] = useState<{ remarks?: string; endDate?: string; form?: string }>({});
  const [pending, setPending] = useState(false);
  const copy = kind ? COPY[kind] : COPY.approve;
  const latestEnd = dayBefore(request.endDate);

  const change = (open: boolean) => {
    if (pending) return;
    if (!open) {
      setRemarks('');
      setEndDate('');
      setErrors({});
    }
    onOpenChange(open);
  };

  const submit = useSingleFlight(async () => {
    if (!kind) return;
    const text = remarks.trim();
    const found: typeof errors = {};
    if (copy.required && text.length < 3) found.remarks = kind === 'reject' ? 'Enter the reason for rejecting (at least 3 characters).' : 'Enter the reason (at least 3 characters).';
    if (text.length > 1000) found.remarks = 'Remarks can be at most 1000 characters.';
    if (kind === 'curtail' && (!endDate || endDate < request.startDate || endDate > latestEnd)) {
      found.endDate = `Choose a date from ${formatRange(request.startDate, request.startDate)} to ${formatRange(latestEnd, latestEnd)}.`;
    }
    setErrors(found);
    if (Object.keys(found).length > 0) return;
    const body: LeaveActionBody =
      kind === 'curtail'
        ? { action: kind, remarks: text, newEndDate: endDate }
        : kind === 'reject'
          ? { action: kind, remarks: text }
          : { action: kind, remarks: text || undefined };
    setPending(true);
    try {
      await onSubmit(body);
      setPending(false);
      change(false);
    } catch (error) {
      setPending(false);
      if (isStale(error)) {
        change(false);
        onStale(error.message);
      } else if (error instanceof ApiError) {
        setErrors({ remarks: error.fieldErrors.remarks, endDate: error.fieldErrors.newEndDate, form: error.message });
      } else {
        setErrors({ form: 'Something went wrong. Try again.' });
      }
    }
  });

  return (
    <Dialog
      open={kind !== null}
      onOpenChange={change}
      title={copy.title}
      description={`${request.employeeName} · ${request.typeName}, ${formatRange(request.startDate, request.endDate)}. ${copy.description}`}
      footer={
        <>
          <Button variant="secondary" disabled={pending} onClick={() => change(false)}>
            {kind === 'cancel' ? 'Keep request' : 'Back'}
          </Button>
          <Button variant={copy.tone} loading={pending} onClick={() => void submit()}>
            {copy.confirm}
          </Button>
        </>
      }
    >
      <form
        noValidate
        className="flex flex-col gap-4"
        onSubmit={(event) => {
          event.preventDefault();
          void submit();
        }}
      >
        {errors.form && <Alert tone="danger">{errors.form}</Alert>}
        {kind === 'curtail' && (
          <FormField label="New end date" required error={errors.endDate} hint={`Currently ends ${formatRange(request.endDate, request.endDate)}.`}>
            <DateInput value={endDate} min={request.startDate} max={latestEnd} onChange={(event) => setEndDate(event.target.value)} />
          </FormField>
        )}
        <FormField label={copy.remarks} required={copy.required} error={errors.remarks} hint={copy.required ? undefined : 'Optional'}>
          <Textarea rows={3} value={remarks} onChange={(event) => setRemarks(event.target.value)} />
        </FormField>
      </form>
    </Dialog>
  );
}
