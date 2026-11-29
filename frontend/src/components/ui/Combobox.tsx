import { useId, useState, type KeyboardEvent, type ReactNode } from 'react';
import { Check, ChevronsUpDown, LoaderCircle, Search } from 'lucide-react';
import { Popover as RadixPopover } from 'radix-ui';
import { useFieldControl } from '@/components/ui/FormField';
import { controlClass } from '@/components/ui/Input';
import { PopoverContent } from '@/components/ui/Menu';
import { cn } from '@/lib/utils';

export interface ComboOption {
  value: string;
  label: string;
  /** Second line, for example an employee ID and department. */
  detail?: string;
  /** Leading visual, such as an avatar. */
  icon?: ReactNode;
}

interface ComboboxProps {
  options: readonly ComboOption[];
  value: string | undefined;
  onValueChange: (value: string, option: ComboOption | undefined) => void;
  /** Text shown on the trigger; defaults to the selected option's label. */
  valueLabel?: string;
  placeholder?: string;
  searchPlaceholder?: string;
  /** Called with the search text when the options come from the server; otherwise options are filtered here. */
  onSearchChange?: (term: string) => void;
  loading?: boolean;
  emptyMessage?: string;
  /** Adds a first option that clears the value, for example "No manager". */
  clearLabel?: string;
  disabled?: boolean;
  'aria-label'?: string;
  className?: string;
}

const MAX_SHOWN = 80;

/** A select with a search box, for long lists such as people or time zones. */
export function Combobox({
  options,
  value,
  onValueChange,
  valueLabel,
  placeholder = 'Select…',
  searchPlaceholder = 'Search…',
  onSearchChange,
  loading = false,
  emptyMessage = 'No matches.',
  clearLabel,
  disabled,
  className,
  ...rest
}: ComboboxProps) {
  const field = useFieldControl();
  const listId = useId();
  const [open, setOpen] = useState(false);
  const [term, setTerm] = useState('');
  const [active, setActive] = useState(0);

  const needle = term.trim().toLowerCase();
  const matching = onSearchChange
    ? options
    : options.filter((option) => `${option.label} ${option.detail ?? ''}`.toLowerCase().includes(needle));
  const shown: ComboOption[] = [
    ...(clearLabel && !needle ? [{ value: '', label: clearLabel }] : []),
    ...matching.slice(0, MAX_SHOWN),
  ];
  const current = Math.min(active, shown.length - 1);
  const selected = options.find((option) => option.value === value);
  const label = valueLabel ?? selected?.label;
  const optionId = (index: number) => `${listId}-${index}`;

  const changeOpen = (next: boolean) => {
    setOpen(next);
    if (next) {
      setTerm('');
      onSearchChange?.('');
      setActive(Math.max(0, shown.findIndex((option) => option.value === (value ?? ''))));
    }
  };

  const choose = (option: ComboOption) => {
    onValueChange(option.value, option.value ? option : undefined);
    setOpen(false);
  };

  const onKeyDown = (event: KeyboardEvent<HTMLInputElement>) => {
    const count = shown.length;
    if (count === 0) return;
    const moves: Record<string, number> = { ArrowDown: (current + 1) % count, ArrowUp: (current - 1 + count) % count };
    const move = moves[event.key];
    if (move !== undefined) {
      event.preventDefault();
      setActive(move);
      document.getElementById(optionId(move))?.scrollIntoView({ block: 'nearest' });
    } else if (event.key === 'Enter') {
      event.preventDefault();
      const option = shown[current];
      if (option) choose(option);
    }
  };

  return (
    <RadixPopover.Root open={open} onOpenChange={changeOpen}>
      <RadixPopover.Trigger asChild disabled={disabled}>
        <button
          type="button"
          role="combobox"
          aria-expanded={open}
          aria-haspopup="listbox"
          aria-controls={open ? listId : undefined}
          {...field}
          aria-label={rest['aria-label']}
          className={cn(controlClass, 'inline-flex h-9 items-center justify-between gap-2 px-3 text-left', className)}
        >
          <span className={cn('truncate', !label && 'text-text-subtle')}>{label ?? placeholder}</span>
          <ChevronsUpDown aria-hidden="true" className="size-4 shrink-0 text-text-muted" />
        </button>
      </RadixPopover.Trigger>
      <PopoverContent align="start" sideOffset={4} className="w-(--radix-popover-trigger-width) min-w-64 p-0">
        <div className="flex items-center gap-2 border-b border-border px-3">
          {loading ? (
            <LoaderCircle aria-hidden="true" className="size-4 shrink-0 animate-spin text-text-subtle" />
          ) : (
            <Search aria-hidden="true" className="size-4 shrink-0 text-text-subtle" />
          )}
          <input
            type="search"
            aria-label={searchPlaceholder}
            aria-controls={listId}
            aria-activedescendant={shown[current] ? optionId(current) : undefined}
            placeholder={searchPlaceholder}
            autoComplete="off"
            spellCheck={false}
            value={term}
            onChange={(event) => {
              setTerm(event.target.value);
              setActive(0);
              onSearchChange?.(event.target.value);
            }}
            onKeyDown={onKeyDown}
            className="h-10 min-w-0 flex-1 bg-transparent text-base text-text outline-none placeholder:text-text-subtle"
          />
        </div>
        <ul id={listId} role="listbox" aria-label={rest['aria-label'] ?? placeholder} className="max-h-64 overflow-y-auto p-1">
          {shown.map((option, index) => {
            const isSelected = option.value === (value ?? '');
            return (
              <li
                key={option.value || 'none'}
                id={optionId(index)}
                role="option"
                aria-selected={isSelected}
                onMouseMove={() => setActive(index)}
                onClick={() => choose(option)}
                className={cn(
                  'flex min-h-8 cursor-default items-center gap-2.5 rounded-md py-1.5 pr-8 pl-2.5 text-base text-text select-none relative',
                  index === current && 'bg-hover',
                )}
              >
                {option.icon}
                <span className="min-w-0 flex-1">
                  <span className={cn('block truncate', !option.value && 'text-text-muted')}>{option.label}</span>
                  {option.detail && <span className="block truncate text-sm text-text-muted">{option.detail}</span>}
                </span>
                {isSelected && <Check aria-hidden="true" className="absolute right-2 size-4 text-accent-text" />}
              </li>
            );
          })}
        </ul>
        {shown.length === 0 && (
          <p role="status" className="px-3 pb-3 text-sm text-text-muted">
            {loading ? 'Searching…' : emptyMessage}
          </p>
        )}
      </PopoverContent>
    </RadixPopover.Root>
  );
}
