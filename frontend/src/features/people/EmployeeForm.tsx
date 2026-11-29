import { useState } from 'react';
import { zodResolver } from '@hookform/resolvers/zod';
import { Controller, useForm, type Path } from 'react-hook-form';
import { z } from 'zod';
import type { Role } from '@/auth/types';
import { Button } from '@/components/ui/Button';
import { Card, Skeleton } from '@/components/ui/Card';
import { Checkbox } from '@/components/ui/Checkbox';
import { Alert, ErrorState } from '@/components/ui/EmptyState';
import { FormField } from '@/components/ui/FormField';
import { DateInput, Input } from '@/components/ui/Input';
import { Select } from '@/components/ui/Select';
import { ApiError } from '@/lib/api';
import { applyServerErrors } from '@/lib/forms';
import { useSingleFlight } from '@/lib/utils';
import { EMPLOYMENT_TYPES, useLookups, type EmployeeView, type EmploymentType } from './api';
import { Combobox } from '@/components/ui/Combobox';

const DEFAULT = 'default';

const schema = z.object({
  firstName: z.string().trim().min(1, 'Enter a first name.').max(60, 'Use no more than 60 characters.'),
  lastName: z.string().trim().min(1, 'Enter a last name.').max(60, 'Use no more than 60 characters.'),
  email: z.string().trim().min(1, 'Enter an email.').max(254, 'Use no more than 254 characters.').pipe(z.email('Enter a valid email.')),
  employeeCode: z.string().trim().regex(/^[A-Za-z0-9-]{3,20}$/, 'Use 3 to 20 letters, digits or hyphens.'),
  designation: z.string().trim().min(1, 'Enter a designation.').max(80, 'Use no more than 80 characters.'),
  departmentId: z.string().min(1, 'Choose a department.'),
  managerId: z.string(),
  joiningDate: z.string().min(1, 'Enter a joining date.'),
  employmentType: z.enum(['FULL_TIME', 'PART_TIME', 'CONTRACT', 'INTERN'], { error: 'Choose an employment type.' }),
  leavePolicyId: z.string(),
  workScheduleId: z.string(),
  roles: z.array(z.enum(['MANAGER', 'HR', 'ADMIN'])),
});

export type EmployeeFormValues = z.infer<typeof schema>;
const FIELDS: Path<EmployeeFormValues>[] = [
  'firstName',
  'lastName',
  'email',
  'employeeCode',
  'designation',
  'departmentId',
  'managerId',
  'joiningDate',
  'employmentType',
  'leavePolicyId',
  'workScheduleId',
];

/** Business-rule refusals arrive without a field; these phrases say which input they are about. */
const RULE_FIELDS: [RegExp, Path<EmployeeFormValues>][] = [
  [/manager/i, 'managerId'],
  [/employee ID/i, 'employeeCode'],
  [/email/i, 'email'],
  [/department/i, 'departmentId'],
  [/leave policy/i, 'leavePolicyId'],
  [/work schedule/i, 'workScheduleId'],
  [/joining date/i, 'joiningDate'],
];

const ROLE_OPTIONS: { value: Exclude<Role, 'EMPLOYEE'>; label: string; description: string }[] = [
  { value: 'MANAGER', label: 'Manager', description: 'Approves leave and sees attendance of direct reports.' },
  { value: 'HR', label: 'HR', description: 'Manages employees, attendance, leave policies and HR approvals.' },
  { value: 'ADMIN', label: 'Administrator', description: 'Manages users, roles, departments and settings.' },
];

/** The request body shared by create and update; empty optional choices become null. */
export function toRequest(values: EmployeeFormValues) {
  const id = (value: string) => (value && value !== DEFAULT ? Number(value) : null);
  return {
    firstName: values.firstName.trim(),
    lastName: values.lastName.trim(),
    email: values.email.trim(),
    employeeCode: values.employeeCode.trim(),
    designation: values.designation.trim(),
    departmentId: Number(values.departmentId),
    managerId: id(values.managerId),
    joiningDate: values.joiningDate,
    employmentType: values.employmentType,
    leavePolicyId: id(values.leavePolicyId),
    workScheduleId: id(values.workScheduleId),
  };
}

function initialValues(employee?: EmployeeView): EmployeeFormValues {
  return {
    firstName: employee?.firstName ?? '',
    lastName: employee?.lastName ?? '',
    email: employee?.email ?? '',
    employeeCode: employee?.employeeCode ?? '',
    designation: employee?.designation ?? '',
    departmentId: employee ? String(employee.department.id) : '',
    managerId: employee?.manager ? String(employee.manager.id) : '',
    joiningDate: employee?.joiningDate ?? '',
    employmentType: employee?.employmentType ?? ('FULL_TIME' satisfies EmploymentType),
    leavePolicyId: employee?.details ? String(employee.details.leavePolicy.id) : DEFAULT,
    workScheduleId: employee?.details ? String(employee.details.workSchedule.id) : DEFAULT,
    roles: [],
  };
}

interface EmployeeFormProps {
  employee?: EmployeeView;
  /** Shows the role choices on the create form; needs ROLE_ASSIGN. */
  canAssignRoles?: boolean;
  submitLabel: string;
  onSubmit: (values: EmployeeFormValues) => Promise<void>;
  onCancel: () => void;
  /** Called when the server reports that someone else changed the record. */
  onStale?: () => void;
}

export function EmployeeForm({ employee, canAssignRoles = false, submitLabel, onSubmit, onCancel, onStale }: EmployeeFormProps) {
  const lookups = useLookups();
  const [formError, setFormError] = useState<string | null>(null);
  const [stale, setStale] = useState(false);
  const form = useForm<EmployeeFormValues>({ resolver: zodResolver(schema), defaultValues: initialValues(employee) });
  const { errors, isSubmitting } = form.formState;
  const editing = Boolean(employee);

  const submit = useSingleFlight(async (values: EmployeeFormValues) => {
    setFormError(null);
    try {
      await onSubmit(values);
    } catch (error) {
      if (error instanceof ApiError && error.code === 'STALE_VERSION') {
        setStale(true);
        return;
      }
      const field = error instanceof ApiError && (error.code === 'BUSINESS_RULE' || error.code === 'DUPLICATE')
        ? RULE_FIELDS.find(([pattern]) => pattern.test(error.message))?.[1]
        : undefined;
      if (field && error instanceof Error) form.setError(field, { type: 'server', message: error.message }, { shouldFocus: true });
      else setFormError(applyServerErrors(error, form.setError, FIELDS));
    }
  });

  if (lookups.isPending) return <Skeleton className="h-[36rem]" />;
  if (lookups.isError) {
    return (
      <Card>
        <ErrorState message={lookups.error.message} onRetry={() => void lookups.refetch()} />
      </Card>
    );
  }
  const { departments, managers, leavePolicies, workSchedules } = lookups.data;
  const managerOptions = managers
    .filter((manager) => manager.id !== employee?.id)
    .map((manager) => ({ value: String(manager.id), label: manager.name }));
  const withDefault = (items: { id: number; name: string }[]) => [
    ...(editing ? [] : [{ value: DEFAULT, label: 'Organisation default' }]),
    ...items.map((item) => ({ value: String(item.id), label: item.name })),
  ];

  return (
    <form noValidate onSubmit={form.handleSubmit(submit)} className="flex flex-col gap-6">
      {stale && (
        <Alert tone="warning">
          <span className="flex flex-wrap items-center justify-between gap-2">
            Someone else changed this employee while you were editing. Reload to see the latest details, then make your
            changes again.
            {onStale && (
              <Button size="sm" variant="secondary" onClick={onStale}>
                Reload employee
              </Button>
            )}
          </span>
        </Alert>
      )}
      {formError && <Alert tone="danger">{formError}</Alert>}
      <Card title="Personal and contact" description="The work email is also the sign-in address.">
        <div className="grid gap-x-6 gap-y-4 sm:grid-cols-2">
          <FormField label="First name" required error={errors.firstName?.message}>
            <Input autoComplete="off" {...form.register('firstName')} />
          </FormField>
          <FormField label="Last name" required error={errors.lastName?.message}>
            <Input autoComplete="off" {...form.register('lastName')} />
          </FormField>
          <FormField label="Work email" required error={errors.email?.message} className="sm:col-span-2">
            <Input type="email" autoComplete="off" {...form.register('email')} />
          </FormField>
        </div>
      </Card>
      <Card title="Employment" description="Leave policy and work schedule decide entitlements and attendance rules.">
        <div className="grid gap-x-6 gap-y-4 sm:grid-cols-2">
          <FormField label="Employee ID" required hint="Letters, digits or hyphens, for example EMP-0042." error={errors.employeeCode?.message}>
            <Input autoComplete="off" className="uppercase" {...form.register('employeeCode')} />
          </FormField>
          <FormField label="Designation" required error={errors.designation?.message}>
            <Input autoComplete="off" {...form.register('designation')} />
          </FormField>
          <FormField label="Department" required error={errors.departmentId?.message}>
            <Controller
              control={form.control}
              name="departmentId"
              render={({ field }) => (
                <Select
                  value={field.value || undefined}
                  onValueChange={field.onChange}
                  placeholder="Choose a department"
                  options={departments.map((item) => ({ value: String(item.id), label: `${item.name} (${item.code})` }))}
                />
              )}
            />
          </FormField>
          <FormField
            label="Reporting manager"
            hint="Only active people with the Manager role can be chosen. Leave requests need a manager."
            error={errors.managerId?.message}
          >
            <Controller
              control={form.control}
              name="managerId"
              render={({ field }) => (
                <Combobox
                  options={managerOptions}
                  value={field.value}
                  onValueChange={(value) => field.onChange(value)}
                  placeholder="No manager"
                  searchPlaceholder="Search managers"
                  clearLabel="No manager"
                  emptyMessage="No managers match."
                />
              )}
            />
          </FormField>
          <FormField label="Joining date" required error={errors.joiningDate?.message}>
            <DateInput {...form.register('joiningDate')} />
          </FormField>
          <FormField label="Employment type" required error={errors.employmentType?.message}>
            <Controller
              control={form.control}
              name="employmentType"
              render={({ field }) => <Select value={field.value} onValueChange={field.onChange} options={EMPLOYMENT_TYPES} />}
            />
          </FormField>
          <FormField label="Leave policy" required={editing} error={errors.leavePolicyId?.message}>
            <Controller
              control={form.control}
              name="leavePolicyId"
              render={({ field }) => <Select value={field.value} onValueChange={field.onChange} options={withDefault(leavePolicies)} />}
            />
          </FormField>
          <FormField label="Work schedule" required={editing} error={errors.workScheduleId?.message}>
            <Controller
              control={form.control}
              name="workScheduleId"
              render={({ field }) => <Select value={field.value} onValueChange={field.onChange} options={withDefault(workSchedules)} />}
            />
          </FormField>
        </div>
      </Card>
      {!editing && canAssignRoles && (
        <Card title="Roles" description="Everyone has the Employee role. Add more only when the person needs them.">
          <Controller
            control={form.control}
            name="roles"
            render={({ field }) => (
              <fieldset className="flex flex-col gap-3">
                <legend className="sr-only">Roles</legend>
                <Checkbox label="Employee" description="Always assigned: self-service leave and attendance." checked disabled onCheckedChange={() => undefined} />
                {ROLE_OPTIONS.map((role) => (
                  <Checkbox
                    key={role.value}
                    label={role.label}
                    description={role.description}
                    checked={field.value.includes(role.value)}
                    onCheckedChange={(checked) =>
                      field.onChange(checked ? [...field.value, role.value] : field.value.filter((value) => value !== role.value))
                    }
                  />
                ))}
              </fieldset>
            )}
          />
        </Card>
      )}
      <div className="flex flex-wrap justify-end gap-2">
        <Button variant="secondary" disabled={isSubmitting} onClick={onCancel}>
          Cancel
        </Button>
        <Button type="submit" loading={isSubmitting}>
          {submitLabel}
        </Button>
      </div>
    </form>
  );
}
