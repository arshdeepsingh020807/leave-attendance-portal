import { useState, type SyntheticEvent } from 'react';
import { Button } from '@/components/ui/Button';
import { FormField } from '@/components/ui/FormField';
import { DateInput } from '@/components/ui/Input';
import { Select } from '@/components/ui/Select';
import { longMonth } from '@/features/dashboard/format';
import { LEAVE_STATUSES, leaveStatus } from '@/features/dashboard/labels';
import { useDepartments, useLeaveTypes, type ReportFilter } from './api';
import { EmployeePicker } from './EmployeePicker';
import { rangeError, yearMonthOf, type Scope } from './params';
import { orgToday, orgYear } from '@/lib/time';

export type FilterChanges = Record<string, string | undefined>;

interface ReportFiltersProps {
  filters: readonly ReportFilter[];
  search: URLSearchParams;
  scope: Scope;
  employeeName: string | undefined;
  onChange: (changes: FilterChanges) => void;
}

const ALL = 'all';

/** The last 24 months and the next one, newest first. */
function monthOptions(): { value: string; label: string }[] {
  const [year = 0, month = 1] = orgToday().split('-').map(Number);
  return Array.from({ length: 25 }, (_, index) => {
    const value = yearMonthOf(new Date(year, month - index, 1));
    return { value, label: longMonth(value) };
  });
}

function PeriodFilter({ search, onChange }: Pick<ReportFiltersProps, 'search' | 'onChange'>) {
  const from = search.get('from') ?? '';
  const to = search.get('to') ?? '';
  const [mode, setMode] = useState<'month' | 'range'>(from && to ? 'range' : 'month');
  const [draft, setDraft] = useState({ from, to });
  const [error, setError] = useState<string | null>(null);

  const apply = (event: SyntheticEvent) => {
    event.preventDefault();
    const problem = rangeError(draft.from, draft.to);
    setError(problem);
    if (!problem) onChange({ from: draft.from, to: draft.to, month: undefined });
  };

  const changeMode = (value: string) => {
    setMode(value === 'range' ? 'range' : 'month');
    setError(null);
    if (value === 'month') onChange({ from: undefined, to: undefined });
  };

  return (
    <>
      <FormField label="Period" className="w-full sm:w-40">
        <Select
          value={mode}
          onValueChange={changeMode}
          options={[
            { value: 'month', label: 'Month' },
            { value: 'range', label: 'Custom range' },
          ]}
        />
      </FormField>
      {mode === 'month' ? (
        <FormField label="Month" className="w-full sm:w-48">
          <Select
            value={search.get('month') ?? orgToday().slice(0, 7)}
            onValueChange={(month) => onChange({ month, from: undefined, to: undefined })}
            options={monthOptions()}
          />
        </FormField>
      ) : (
        <form noValidate onSubmit={apply} className="flex w-full flex-wrap items-start gap-3 sm:w-auto">
          <FormField label="From" error={error ?? undefined} className="flex-1 sm:flex-none">
            <DateInput value={draft.from} onChange={(event) => setDraft({ ...draft, from: event.target.value })} />
          </FormField>
          <FormField label="To" className="flex-1 sm:flex-none">
            <DateInput value={draft.to} onChange={(event) => setDraft({ ...draft, to: event.target.value })} />
          </FormField>
          <Button type="submit" variant="secondary" className="mt-6.5">
            Apply dates
          </Button>
        </form>
      )}
    </>
  );
}

/** Controls for exactly the filters the selected report accepts; every change is written to the URL. */
export function ReportFilters({ filters, search, scope, employeeName, onChange }: ReportFiltersProps) {
  const departments = useDepartments(filters.includes('DEPARTMENT'));
  const leaveTypes = useLeaveTypes(filters.includes('LEAVE_TYPE'));
  const thisYear = orgYear();
  const pick = (key: string) => (value: string) => onChange({ [key]: value === ALL ? undefined : value });

  return (
    <div className="flex flex-wrap items-start gap-3">
      {filters.includes('PERIOD') && <PeriodFilter search={search} onChange={onChange} />}
      {filters.includes('YEAR') && (
        <FormField label="Year" className="w-full sm:w-32">
          <Select
            value={search.get('year') ?? String(thisYear)}
            onValueChange={(year) => onChange({ year })}
            options={Array.from({ length: 6 }, (_, index) => String(thisYear + 1 - index)).map((year) => ({ value: year, label: year }))}
          />
        </FormField>
      )}
      {filters.includes('EMPLOYEE') && (
        <FormField label="Employee" className="w-full sm:w-60">
          <EmployeePicker
            value={search.get('employeeId') ?? undefined}
            selectedName={employeeName}
            scope={scope}
            onChange={(employeeId) => onChange({ employeeId })}
          />
        </FormField>
      )}
      {filters.includes('DEPARTMENT') && (
        <FormField label="Department" className="w-full sm:w-52">
          <Select
            value={search.get('departmentId') ?? ALL}
            onValueChange={pick('departmentId')}
            disabled={!departments.data}
            options={[
              { value: ALL, label: 'All departments' },
              ...(departments.data ?? []).map((department) => ({ value: String(department.id), label: department.name })),
            ]}
          />
        </FormField>
      )}
      {filters.includes('LEAVE_TYPE') && (
        <FormField label="Leave type" className="w-full sm:w-48">
          <Select
            value={search.get('leaveTypeId') ?? ALL}
            onValueChange={pick('leaveTypeId')}
            disabled={!leaveTypes.data}
            options={[
              { value: ALL, label: 'All leave types' },
              ...(leaveTypes.data ?? []).map((type) => ({ value: String(type.id), label: type.name })),
            ]}
          />
        </FormField>
      )}
      {filters.includes('STATUS') && (
        <FormField label="Status" className="w-full sm:w-48">
          <Select
            value={search.get('status') ?? ALL}
            onValueChange={pick('status')}
            options={[{ value: ALL, label: 'Any status' }, ...LEAVE_STATUSES.map((status) => ({ value: status, label: leaveStatus(status).label }))]}
          />
        </FormField>
      )}
    </div>
  );
}
