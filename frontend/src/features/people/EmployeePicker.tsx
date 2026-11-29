import { useState } from 'react';
import { Avatar } from '@/components/ui/Avatar';
import { useDebouncedValue } from '@/lib/utils';
import { useDirectory, type DirectoryEntry, type NamedRef } from './api';
import { Combobox } from '@/components/ui/Combobox';

interface EmployeePickerProps {
  value: NamedRef | null;
  /** Receives the full directory entry, so callers can show the designation and department. */
  onChange: (employee: DirectoryEntry | null) => void;
  placeholder?: string;
  /** Adds an option that clears the choice, for example "Any employee". */
  clearLabel?: string;
  'aria-label'?: string;
  className?: string;
}

/** Searches active employees in the directory by name, email or employee ID. */
export function EmployeePicker({ value, onChange, placeholder = 'Choose an employee', clearLabel, className, ...rest }: EmployeePickerProps) {
  const [term, setTerm] = useState('');
  const q = useDebouncedValue(term.trim(), 250);
  const results = useDirectory({ q: q || undefined, page: 0, size: 8, sort: 'name,asc' });
  const items = results.data?.items ?? [];
  const options = items.map((employee) => ({
    value: String(employee.id),
    label: employee.name,
    detail: `${employee.employeeCode} · ${employee.department.name}`,
    icon: <Avatar name={employee.name} size="sm" />,
  }));

  return (
    <Combobox
      options={options}
      value={value ? String(value.id) : undefined}
      valueLabel={value?.name}
      onValueChange={(id) => onChange(items.find((employee) => String(employee.id) === id) ?? null)}
      onSearchChange={setTerm}
      loading={results.isFetching}
      placeholder={placeholder}
      searchPlaceholder="Search by name, email or ID"
      emptyMessage={results.isError ? 'People search is unavailable. Try again.' : 'No employees match.'}
      clearLabel={clearLabel}
      aria-label={rest['aria-label']}
      className={className}
    />
  );
}
