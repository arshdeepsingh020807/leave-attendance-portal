import { useState } from 'react';
import { Check, ChevronDown, LoaderCircle, Search } from 'lucide-react';
import { useCurrentUser } from '@/auth/AuthProvider';
import { Avatar } from '@/components/ui/Avatar';
import { Input, controlClass } from '@/components/ui/Input';
import { Popover, PopoverContent, PopoverTrigger } from '@/components/ui/Menu';
import { ApiError } from '@/lib/api';
import { cn, useDebouncedValue } from '@/lib/utils';
import { useEmployeeSearch, type ReportParams } from './api';
import type { Scope } from './params';

interface EmployeePickerProps {
  value: string | undefined;
  /** Name of the selected employee as the report printed it, when known. */
  selectedName: string | undefined;
  scope: Scope;
  onChange: (employeeId: string | undefined) => void;
}

const optionClass =
  'flex w-full items-center gap-2.5 rounded-md px-2.5 py-1.5 text-left text-base text-text hover:bg-hover focus-visible:bg-hover';

/** Searchable employee filter. Managers search their direct reports; HR and administrators everyone. */
export function EmployeePicker({ value, selectedName, scope, onChange }: EmployeePickerProps) {
  const user = useCurrentUser();
  const [open, setOpen] = useState(false);
  const [term, setTerm] = useState('');
  const q = useDebouncedValue(term.trim(), 250);
  const params: ReportParams = { page: 0, size: 8 };
  if (q) params.q = q;
  if (scope === 'team') params.managerId = user.employeeId;
  const search = useEmployeeSearch(params, open);
  const forbidden = search.error instanceof ApiError && search.error.status === 403;

  const choose = (id: string | undefined) => {
    onChange(id);
    setOpen(false);
    setTerm('');
  };

  const label = !value ? 'All employees' : value === String(user.employeeId) ? user.displayName : (selectedName ?? 'Selected employee');

  return (
    <Popover open={open} onOpenChange={setOpen}>
      <PopoverTrigger asChild>
        <button
          type="button"
          aria-label={`Employee: ${label}`}
          className={cn(controlClass, 'inline-flex h-9 items-center justify-between gap-2 px-3 text-left')}
        >
          <span className="truncate">{label}</span>
          <ChevronDown aria-hidden="true" className="size-4 shrink-0 text-text-muted" />
        </button>
      </PopoverTrigger>
      <PopoverContent align="start" className="w-(--radix-popover-trigger-width) min-w-72 p-1.5">
        <div className="relative mb-1">
          <Search aria-hidden="true" className="pointer-events-none absolute top-1/2 left-2.5 size-4 -translate-y-1/2 text-text-subtle" />
          <Input
            autoFocus
            type="search"
            aria-label="Search employees"
            placeholder={scope === 'team' ? 'Search your team' : 'Search by name or ID'}
            value={term}
            onChange={(event) => setTerm(event.target.value)}
            className="pl-8"
          />
        </div>
        <ul aria-label="Employees" className="max-h-72 overflow-y-auto">
          <li>
            <button type="button" className={optionClass} onClick={() => choose(undefined)}>
              <span className="flex-1">{scope === 'team' ? 'Me and my team' : 'All employees'}</span>
              {!value && <Check aria-hidden="true" className="size-4 text-accent-text" />}
            </button>
          </li>
          {scope === 'team' && !q && (
            <li>
              <button type="button" className={optionClass} onClick={() => choose(String(user.employeeId))}>
                <Avatar name={user.displayName} size="sm" />
                <span className="flex-1 truncate">{user.displayName} (me)</span>
                {value === String(user.employeeId) && <Check aria-hidden="true" className="size-4 text-accent-text" />}
              </button>
            </li>
          )}
          {search.data?.items.map((employee) => (
            <li key={employee.id}>
              <button type="button" className={optionClass} onClick={() => choose(String(employee.id))}>
                <Avatar name={employee.name} size="sm" />
                <span className="min-w-0 flex-1">
                  <span className="block truncate">{employee.name}</span>
                  <span className="block truncate text-xs text-text-muted">
                    {employee.employeeCode} · {employee.department?.name ?? employee.designation}
                  </span>
                </span>
                {value === String(employee.id) && <Check aria-hidden="true" className="size-4 text-accent-text" />}
              </button>
            </li>
          ))}
        </ul>
        <div aria-live="polite" className="px-2.5 text-sm text-text-muted">
          {search.isFetching && !search.data && (
            <p className="flex items-center gap-2 py-2">
              <LoaderCircle aria-hidden="true" className="size-4 animate-spin" /> Searching…
            </p>
          )}
          {forbidden && <p className="py-2">You cannot search the employee directory. Reports cover your own records.</p>}
          {search.isError && !forbidden && <p className="py-2">Employees could not be loaded. {search.error.message}</p>}
          {search.data?.items.length === 0 && <p className="py-2">No employees match “{q}”.</p>}
        </div>
      </PopoverContent>
    </Popover>
  );
}
