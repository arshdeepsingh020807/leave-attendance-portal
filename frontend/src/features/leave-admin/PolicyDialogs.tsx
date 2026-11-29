import { useState } from 'react';
import { zodResolver } from '@hookform/resolvers/zod';
import { useQueryClient } from '@tanstack/react-query';
import { Controller, useForm, useWatch } from 'react-hook-form';
import { z } from 'zod';
import { Button } from '@/components/ui/Button';
import { Switch } from '@/components/ui/Checkbox';
import { Dialog } from '@/components/ui/Dialog';
import { Alert } from '@/components/ui/EmptyState';
import { FormField } from '@/components/ui/FormField';
import { DateInput, Input, Textarea } from '@/components/ui/Input';
import { Select } from '@/components/ui/Select';
import { useToast } from '@/components/ui/Toast';
import { api, ApiError } from '@/lib/api';
import { applyServerErrors } from '@/lib/forms';
import { queryKeys } from '@/lib/query';
import { useSingleFlight } from '@/lib/utils';
import type { Accrual, LeaveType } from '@/features/leave/api';
import { formatRange, todayIso } from '@/features/leave/display';

export interface PolicyRule {
  id: number;
  leaveTypeId: number;
  leaveTypeName: string;
  annualQuota: number;
  accrual: Accrual;
  carryForwardCap: number;
  effectiveFrom: string;
}

export interface Policy {
  id: number;
  name: string;
  description: string | null;
  isDefault: boolean;
  active: boolean;
  employeeCount: number;
  rules: PolicyRule[];
  version: number;
}

export const ACCRUAL_LABELS: Record<Accrual, string> = {
  ANNUAL: 'Yearly, on 1 January',
  MONTHLY: 'Monthly, one twelfth',
  NONE: 'Not granted automatically',
};

function useSaver(onDone: () => void) {
  const queryClient = useQueryClient();
  const toast = useToast();
  return async (request: () => Promise<unknown>, message: string) => {
    await request();
    await queryClient.invalidateQueries({ queryKey: queryKeys.leave.all });
    toast.success(message);
    onDone();
  };
}

function staleMessage(error: unknown): string | null {
  return error instanceof ApiError && error.code === 'STALE_VERSION'
    ? 'Someone else changed this policy. Close the dialog and open it again to see the latest version.'
    : null;
}

const policySchema = z.object({
  name: z.string().trim().min(1, 'Enter a name.').max(80, 'Use at most 80 characters.'),
  description: z.string().trim().max(300, 'Use at most 300 characters.'),
  isDefault: z.boolean(),
  active: z.boolean(),
});
type PolicyValues = z.infer<typeof policySchema>;

export function PolicyDialog({ policy, open, onOpenChange }: { policy: Policy | null; open: boolean; onOpenChange: (open: boolean) => void }) {
  const [formError, setFormError] = useState<string | null>(null);
  const form = useForm<PolicyValues>({
    resolver: zodResolver(policySchema),
    defaultValues: { name: policy?.name ?? '', description: policy?.description ?? '', isDefault: policy?.isDefault ?? false, active: policy?.active ?? true },
  });
  const { errors, isSubmitting } = form.formState;
  const close = (next: boolean) => {
    if (isSubmitting) return;
    if (!next) {
      setFormError(null);
      form.reset();
    }
    onOpenChange(next);
  };
  const save = useSaver(() => close(false));

  const submit = useSingleFlight(async (values: PolicyValues) => {
    setFormError(null);
    const body = { ...values, name: values.name.trim(), description: values.description.trim() || null, version: policy?.version };
    try {
      await save(() => (policy ? api.put(`/api/leave-policies/${policy.id}`, body) : api.post('/api/leave-policies', body)), policy ? 'Policy updated' : 'Policy created');
    } catch (error) {
      setFormError(staleMessage(error) ?? applyServerErrors(error, form.setError, ['name', 'description']));
    }
  });

  return (
    <Dialog
      open={open}
      onOpenChange={close}
      title={policy ? `Edit ${policy.name}` : 'New leave policy'}
      description={policy ? undefined : 'Create the policy, then add a rule for each leave type it grants.'}
      footer={
        <>
          <Button variant="secondary" disabled={isSubmitting} onClick={() => close(false)}>
            Cancel
          </Button>
          <Button type="submit" form="policy-form" loading={isSubmitting}>
            {policy ? 'Save changes' : 'Create policy'}
          </Button>
        </>
      }
    >
      <form id="policy-form" noValidate onSubmit={form.handleSubmit(submit)} className="flex flex-col gap-4">
        {formError && <Alert tone="danger">{formError}</Alert>}
        <FormField label="Name" required error={errors.name?.message}>
          <Input {...form.register('name')} />
        </FormField>
        <FormField label="Description" error={errors.description?.message}>
          <Textarea rows={2} {...form.register('description')} />
        </FormField>
        <Controller
          control={form.control}
          name="isDefault"
          render={({ field }) => (
            <Switch
              label="Default policy"
              description={policy?.isDefault ? 'To change the default, make another policy the default.' : 'New employees get this policy unless HR chooses another.'}
              checked={field.value}
              disabled={policy?.isDefault}
              onCheckedChange={field.onChange}
            />
          )}
        />
        <Controller
          control={form.control}
          name="active"
          render={({ field }) => <Switch label="Active" description="Inactive policies cannot be assigned to employees." checked={field.value} onCheckedChange={field.onChange} />}
        />
      </form>
    </Dialog>
  );
}

const amount = z
  .string()
  .trim()
  .refine((value) => /^\d{1,3}(\.\d{1,2})?$/.test(value) && Number(value) <= 365, 'Enter 0 to 365 days, with at most two decimal places.');

const ruleSchema = z
  .object({
    leaveTypeId: z.string().min(1, 'Choose a leave type.'),
    annualQuota: amount,
    accrual: z.enum(['ANNUAL', 'MONTHLY', 'NONE']),
    carryForwardCap: amount,
    effectiveFrom: z.string().min(1, 'Enter the date the rule takes effect.'),
  })
  .refine((values) => values.accrual !== 'NONE' || Number(values.annualQuota) === 0, {
    path: ['annualQuota'],
    message: 'Use a quota of 0 when nothing is granted automatically.',
  });
type RuleValues = z.infer<typeof ruleSchema>;

interface RuleDialogProps {
  policy: Policy;
  types: LeaveType[];
  open: boolean;
  onOpenChange: (open: boolean) => void;
}

/** Rules are never edited: a change is a new version that applies from its effective date onwards. */
export function RuleDialog({ policy, types, open, onOpenChange }: RuleDialogProps) {
  const [formError, setFormError] = useState<string | null>(null);
  const form = useForm<RuleValues>({
    resolver: zodResolver(ruleSchema),
    defaultValues: { leaveTypeId: '', annualQuota: '', accrual: 'ANNUAL', carryForwardCap: '0', effectiveFrom: `${new Date().getFullYear() + 1}-01-01` },
  });
  const { errors, isSubmitting } = form.formState;
  const typeId = useWatch({ control: form.control, name: 'leaveTypeId' });
  const latest = policy.rules.filter((rule) => String(rule.leaveTypeId) === typeId).at(-1);
  const close = (next: boolean) => {
    if (isSubmitting) return;
    if (!next) {
      setFormError(null);
      form.reset();
    }
    onOpenChange(next);
  };
  const save = useSaver(() => close(false));

  const submit = useSingleFlight(async (values: RuleValues) => {
    setFormError(null);
    const rule = { ...values, leaveTypeId: Number(values.leaveTypeId), annualQuota: Number(values.annualQuota), carryForwardCap: Number(values.carryForwardCap) };
    try {
      await save(() => api.put(`/api/leave-policies/${policy.id}/rules`, { rules: [rule] }), 'Rule version added');
    } catch (error) {
      setFormError(applyServerErrors(error, form.setError, ['leaveTypeId', 'annualQuota', 'accrual', 'carryForwardCap', 'effectiveFrom']));
    }
  });

  return (
    <Dialog
      open={open}
      onOpenChange={close}
      title="Add rule version"
      description={`${policy.name}. The new rule applies to allocations and accruals from its effective date. Earlier entries are never rewritten.`}
      footer={
        <>
          <Button variant="secondary" disabled={isSubmitting} onClick={() => close(false)}>
            Cancel
          </Button>
          <Button type="submit" form="rule-form" loading={isSubmitting}>
            Add rule version
          </Button>
        </>
      }
    >
      <form id="rule-form" noValidate onSubmit={form.handleSubmit(submit)} className="flex flex-col gap-4">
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
                options={types.map((type) => ({ value: String(type.id), label: type.name }))}
              />
            )}
          />
        </FormField>
        {latest && (
          <p className="rounded-md bg-subtle px-3 py-2 text-sm text-text-muted">
            Latest rule: {latest.annualQuota} days, {ACCRUAL_LABELS[latest.accrual].toLowerCase()}, from {formatRange(latest.effectiveFrom, latest.effectiveFrom)}.
            The new version must start after that date.
          </p>
        )}
        <div className="grid gap-4 sm:grid-cols-2">
          <FormField label="Annual quota (days)" required error={errors.annualQuota?.message}>
            <Input inputMode="decimal" {...form.register('annualQuota')} />
          </FormField>
          <FormField label="Accrual" required error={errors.accrual?.message}>
            <Controller
              control={form.control}
              name="accrual"
              render={({ field }) => (
                <Select
                  value={field.value}
                  onValueChange={field.onChange}
                  options={(Object.keys(ACCRUAL_LABELS) as Accrual[]).map((value) => ({ value, label: ACCRUAL_LABELS[value] }))}
                />
              )}
            />
          </FormField>
          <FormField label="Carry-forward cap (days)" required error={errors.carryForwardCap?.message} hint="Unused days kept at year end; the rest lapse.">
            <Input inputMode="decimal" {...form.register('carryForwardCap')} />
          </FormField>
          <FormField label="Effective from" required error={errors.effectiveFrom?.message} hint={`Today is ${formatRange(todayIso(), todayIso())}.`}>
            <DateInput className="sm:max-w-none" {...form.register('effectiveFrom')} />
          </FormField>
        </div>
      </form>
    </Dialog>
  );
}
