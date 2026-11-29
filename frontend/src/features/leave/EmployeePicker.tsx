import { useId, useState, type KeyboardEvent } from 'react';
import { useQuery } from '@tanstack/react-query';
import { ChevronsUpDown, LoaderCircle, Search } from 'lucide-react';
import { Avatar } from '@/components/ui/Avatar';
import { Popover, PopoverContent, PopoverTrigger } from '@/components/ui/Menu';
import { controlClass } from '@/components/ui/Input';
import { api, type PageResponse } from '@/lib/api';
import { queryKeys } from '@/lib/query';
import { cn, useDebouncedValue } from '@/lib/utils';

export interface PickedEmployee {
  id: number;
  name: string;
  employeeCode: string;
  designation: string;
  department: { id: number; name: string };
}

interface EmployeePickerProps {
  value: PickedEmployee | null;
  onChange: (employee: PickedEmployee) => void;
  label: string;
  className?: string;
}

/** Searchable employee combobox over the directory (visible to every employee). */
export function EmployeePicker({ value, onChange, label, className }: EmployeePickerProps) {
  const [open, setOpen] = useState(false);
  const [term, setTerm] = useState('');
  const [active, setActive] = useState(0);
  const listId = useId();
  const search = useDebouncedValue(term.trim(), 250);
  const results = useQuery({
    queryKey: queryKeys.leave.employeeSearch(search),
    queryFn: ({ signal }) => api.get<PageResponse<PickedEmployee>>('/api/employees', { q: search || undefined, size: 8, sort: 'name,asc' }, signal),
    enabled: open,
  });
  const items = results.data?.items ?? [];

  const pick = (employee: PickedEmployee) => {
    onChange(employee);
    setOpen(false);
    setTerm('');
  };

  const onKeyDown = (event: KeyboardEvent) => {
    if (event.key === 'ArrowDown' || event.key === 'ArrowUp') {
      event.preventDefault();
      const step = event.key === 'ArrowDown' ? 1 : -1;
      setActive((index) => (items.length ? (index + step + items.length) % items.length : 0));
    } else if (event.key === 'Enter') {
      event.preventDefault();
      const employee = items[active];
      if (employee) pick(employee);
    }
  };

  return (
    <Popover open={open} onOpenChange={setOpen}>
      <PopoverTrigger
        aria-label={`${label}: ${value?.name ?? 'none chosen'}`}
        className={cn(controlClass, 'inline-flex h-9 items-center justify-between gap-2 px-3 text-left', className)}
      >
        <span className="flex min-w-0 items-center gap-2">
          {value && <Avatar name={value.name} size="sm" />}
          <span className={cn('truncate', !value && 'text-text-subtle')}>{value?.name ?? 'Choose an employee'}</span>
        </span>
        <ChevronsUpDown aria-hidden="true" className="size-4 shrink-0 text-text-muted" />
      </PopoverTrigger>
      <PopoverContent align="start" className="w-(--radix-popover-trigger-width) min-w-72 p-0">
        <div className="relative border-b border-border">
          <Search aria-hidden="true" className="pointer-events-none absolute top-1/2 left-3 size-4 -translate-y-1/2 text-text-subtle" />
          <input
            role="combobox"
            aria-label="Search employees"
            aria-expanded="true"
            aria-controls={listId}
            aria-activedescendant={items[active] ? `${listId}-${items[active].id}` : undefined}
            autoComplete="off"
            value={term}
            onChange={(event) => {
              setTerm(event.target.value);
              setActive(0);
            }}
            onKeyDown={onKeyDown}
            placeholder="Search by name or employee ID"
            className="h-10 w-full bg-transparent pr-3 pl-9 text-base text-text outline-none placeholder:text-text-subtle"
          />
        </div>
        <ul id={listId} role="listbox" aria-label="Employees" className="max-h-72 overflow-y-auto p-1">
          {results.isFetching && items.length === 0 && (
            <li className="flex items-center gap-2 px-2.5 py-2 text-sm text-text-muted">
              <LoaderCircle aria-hidden="true" className="size-4 animate-spin" />
              Searching…
            </li>
          )}
          {results.isError && <li className="px-2.5 py-2 text-sm text-danger-text">{results.error.message}</li>}
          {!results.isFetching && !results.isError && items.length === 0 && (
            <li className="px-2.5 py-2 text-sm text-text-muted">No employees match “{term}”.</li>
          )}
          {items.map((employee, index) => (
            <li
              key={employee.id}
              id={`${listId}-${employee.id}`}
              role="option"
              aria-selected={index === active}
              onMouseEnter={() => setActive(index)}
              onClick={() => pick(employee)}
              className={cn('flex cursor-default items-center gap-2.5 rounded-md px-2.5 py-1.5', index === active && 'bg-hover')}
            >
              <Avatar name={employee.name} size="sm" />
              <span className="min-w-0">
                <span className="block truncate text-base text-text">{employee.name}</span>
                <span className="block truncate text-xs text-text-muted">
                  {employee.employeeCode} · {employee.department.name}
                </span>
              </span>
            </li>
          ))}
        </ul>
      </PopoverContent>
    </Popover>
  );
}
