import { useEffect, useId, useState, type KeyboardEvent } from 'react';
import { useQuery } from '@tanstack/react-query';
import { Building, CornerDownLeft, Search, type LucideIcon } from 'lucide-react';
import { useNavigate } from 'react-router';
import { Dialog } from 'radix-ui';
import { Avatar } from '@/components/ui/Avatar';
import { Kbd } from '@/components/ui/Card';
import { useReturnFocus } from '@/components/ui/Dialog';
import { api } from '@/lib/api';
import { queryKeys } from '@/lib/query';
import { cn, useDebouncedValue } from '@/lib/utils';
import { recordPaths } from '../navigation';
import type { Shortcut } from '../types';

interface SearchResults {
  employees: { id: number; name: string; employeeCode: string; designation: string; department: string }[];
  departments: { id: number; name: string; code: string }[];
}

interface Option {
  id: string;
  group: 'Pages' | 'People' | 'Departments';
  label: string;
  detail?: string;
  to: string;
  icon?: LucideIcon;
  person?: string;
}

const MIN_SEARCH = 2;
const DEBOUNCE_MS = 250;

function matches(shortcut: Shortcut, term: string): boolean {
  const needle = term.toLowerCase();
  return [shortcut.label, ...(shortcut.keywords ?? [])].some((text) => text.toLowerCase().includes(needle));
}

interface CommandPaletteProps {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  shortcuts: readonly Shortcut[];
}

/** Global search (⌘K / Ctrl+K): pages the user may open, plus people and departments from the API. */
export function CommandPalette({ open, onOpenChange, shortcuts }: CommandPaletteProps) {
  const navigate = useNavigate();
  const returnFocus = useReturnFocus();
  const listId = useId();
  const [query, setQuery] = useState('');
  const [active, setActive] = useState(0);
  const term = query.trim();
  const debounced = useDebouncedValue(term, DEBOUNCE_MS);
  const searchable = debounced.length >= MIN_SEARCH;

  const search = useQuery({
    queryKey: queryKeys.search(debounced),
    queryFn: ({ signal }) => api.get<SearchResults>('/api/search', { q: debounced }, signal),
    enabled: open && searchable,
    staleTime: 30_000,
  });
  const results = searchable && term === debounced ? search.data : undefined;

  const options: Option[] = [
    ...shortcuts
      .filter((shortcut) => !term || matches(shortcut, term))
      .map((shortcut) => ({ id: `page:${shortcut.to}`, group: 'Pages' as const, label: shortcut.label, to: shortcut.to, icon: shortcut.icon })),
    ...(results?.employees ?? []).map((person) => ({
      id: `employee:${person.id}`,
      group: 'People' as const,
      label: person.name,
      detail: `${person.employeeCode} · ${person.designation}, ${person.department}`,
      to: recordPaths.employee(person.id),
      person: person.name,
    })),
    ...(results?.departments ?? []).map((department) => ({
      id: `department:${department.id}`,
      group: 'Departments' as const,
      label: department.name,
      detail: department.code,
      to: recordPaths.department(department.id),
      icon: Building,
    })),
  ];
  const current = Math.min(active, options.length - 1);
  const activeOption = options[current];
  const optionId = (option: Option) => `${listId}-${option.id}`;

  useEffect(() => {
    if (activeOption) document.getElementById(`${listId}-${activeOption.id}`)?.scrollIntoView({ block: 'nearest' });
  }, [activeOption, listId]);

  const changeOpen = (next: boolean) => {
    if (!next) {
      setQuery('');
      setActive(0);
    }
    onOpenChange(next);
  };

  const choose = (option: Option) => {
    changeOpen(false);
    void navigate(option.to);
  };

  const onKeyDown = (event: KeyboardEvent<HTMLInputElement>) => {
    const count = options.length;
    if (count === 0) return;
    const moves: Record<string, number> = { ArrowDown: (current + 1) % count, ArrowUp: (current - 1 + count) % count, Home: 0, End: count - 1 };
    const move = moves[event.key];
    if (move !== undefined) {
      event.preventDefault();
      setActive(move);
    } else if (event.key === 'Enter' && activeOption) {
      event.preventDefault();
      choose(activeOption);
    }
  };

  let status: string | null = null;
  if (term.length > 0 && term.length < MIN_SEARCH) status = 'Type at least 2 characters to search people and departments.';
  else if (searchable && (term !== debounced || search.isFetching) && !results) status = 'Searching…';
  else if (searchable && search.isError) status = 'People search is unavailable right now. Try again in a moment.';
  else if (term && options.length === 0) status = `No results for “${term}”.`;

  const groups = (['Pages', 'People', 'Departments'] as const).filter((group) => options.some((o) => o.group === group));

  return (
    <Dialog.Root open={open} onOpenChange={changeOpen}>
      <Dialog.Portal>
        <Dialog.Overlay className="fixed inset-0 z-40 bg-overlay/50 animate-fade-in" />
        <Dialog.Content
          {...returnFocus}
          aria-describedby={undefined}
          className="fixed top-[12dvh] left-1/2 z-50 flex max-h-[min(32rem,76dvh)] w-[calc(100%-2rem)] max-w-xl -translate-x-1/2 flex-col overflow-hidden rounded-lg border border-border bg-surface shadow-2 animate-pop-in"
        >
          <Dialog.Title className="sr-only">Search</Dialog.Title>
          <div className="flex items-center gap-2.5 border-b border-border px-4">
            <Search aria-hidden="true" className="size-4 shrink-0 text-text-subtle" />
            <input
              role="combobox"
              aria-expanded="true"
              aria-controls={listId}
              aria-autocomplete="list"
              aria-activedescendant={activeOption ? optionId(activeOption) : undefined}
              aria-label="Search pages, people and departments"
              placeholder="Search pages, people and departments…"
              autoComplete="off"
              spellCheck={false}
              value={query}
              onChange={(event) => {
                setQuery(event.target.value);
                setActive(0);
              }}
              onKeyDown={onKeyDown}
              className="h-12 min-w-0 flex-1 bg-transparent text-md text-text outline-none placeholder:text-text-subtle"
            />
            <Kbd className="hidden sm:inline-flex">Esc</Kbd>
          </div>
          <div id={listId} role="listbox" aria-label="Results" className="flex-1 overflow-y-auto p-2">
            {groups.map((group) => (
              <div key={group} role="group" aria-labelledby={`${listId}-${group}`} className="mb-2 last:mb-0">
                <p id={`${listId}-${group}`} className="px-2.5 pt-1.5 pb-1 text-xs font-medium text-text-subtle">
                  {group}
                </p>
                {options.map((option, index) =>
                  option.group === group ? (
                    <div
                      key={option.id}
                      id={optionId(option)}
                      role="option"
                      aria-selected={index === current}
                      onMouseMove={() => index !== current && setActive(index)}
                      onClick={() => choose(option)}
                      className={cn(
                        'flex min-h-10 cursor-pointer items-center gap-3 rounded-md px-2.5 py-1.5',
                        index === current ? 'bg-hover' : undefined,
                      )}
                    >
                      {option.person ? (
                        <Avatar name={option.person} size="sm" />
                      ) : (
                        option.icon && <option.icon aria-hidden="true" className="size-4 shrink-0 text-text-muted" />
                      )}
                      <span className="min-w-0 flex-1">
                        <span className="block truncate text-base text-text">{option.label}</span>
                        {option.detail && <span className="block truncate text-sm text-text-muted">{option.detail}</span>}
                      </span>
                      {index === current && <CornerDownLeft aria-hidden="true" className="size-3.5 shrink-0 text-text-subtle" />}
                    </div>
                  ) : null,
                )}
              </div>
            ))}
          </div>
          <p role="status" className={cn('px-4 text-sm text-text-muted', status ? 'py-3' : 'sr-only')}>
            {status ?? `${options.length} ${options.length === 1 ? 'result' : 'results'}`}
          </p>
          <div className="hidden items-center gap-4 border-t border-border px-4 py-2 text-xs text-text-muted sm:flex">
            <span className="flex items-center gap-1.5">
              <Kbd>↑</Kbd>
              <Kbd>↓</Kbd> to move
            </span>
            <span className="flex items-center gap-1.5">
              <Kbd>↵</Kbd> to open
            </span>
          </div>
        </Dialog.Content>
      </Dialog.Portal>
    </Dialog.Root>
  );
}
