import { Check, ChevronDown } from 'lucide-react';
import { Select as RadixSelect } from 'radix-ui';
import { useFieldControl } from '@/components/ui/FormField';
import { controlClass } from '@/components/ui/Input';
import { cn } from '@/lib/utils';
import type { Balance, LeaveType } from './api';
import { formatDays, TypeDot } from './display';

interface LeaveTypeSelectProps {
  types: readonly LeaveType[];
  balances?: readonly Balance[];
  value: string;
  onValueChange: (value: string) => void;
  disabled?: boolean;
}

function remaining(type: LeaveType, balances: readonly Balance[] | undefined): string | undefined {
  if (!type.requiresBalance) return 'No balance needed';
  const available = balances?.find((balance) => balance.leaveType.id === type.id)?.available;
  return available === undefined || available === null ? undefined : `${formatDays(available)} left`;
}

/**
 * The shared Select shows plain text; leave types also need their colour and remaining balance, so this composes the
 * same Radix primitive with the same control styling.
 */
export function LeaveTypeSelect({ types, balances, value, onValueChange, disabled }: LeaveTypeSelectProps) {
  const field = useFieldControl();
  const selected = types.find((type) => String(type.id) === value);
  return (
    <RadixSelect.Root value={value} onValueChange={onValueChange} disabled={disabled}>
      <RadixSelect.Trigger
        {...field}
        className={cn(controlClass, 'inline-flex h-9 items-center justify-between gap-2 px-3 text-left data-placeholder:text-text-subtle')}
      >
        <span className="flex min-w-0 items-center gap-2">
          {selected && <TypeDot color={selected.color} />}
          <span className="truncate">
            <RadixSelect.Value placeholder="Choose a leave type" />
          </span>
        </span>
        <RadixSelect.Icon>
          <ChevronDown aria-hidden="true" className="size-4 text-text-muted" />
        </RadixSelect.Icon>
      </RadixSelect.Trigger>
      <RadixSelect.Portal>
        <RadixSelect.Content
          position="popper"
          sideOffset={4}
          className="z-50 max-h-(--radix-select-content-available-height) min-w-(--radix-select-trigger-width) overflow-hidden rounded-lg border border-border bg-surface shadow-2 animate-pop-in"
        >
          <RadixSelect.Viewport className="p-1">
            {types.map((type) => {
              const hint = remaining(type, balances);
              return (
                <RadixSelect.Item
                  key={type.id}
                  value={String(type.id)}
                  className="relative flex min-h-9 cursor-default items-center gap-2.5 rounded-md py-1.5 pr-8 pl-2.5 text-base text-text outline-none select-none data-highlighted:bg-hover"
                >
                  <TypeDot color={type.color} />
                  <span className="min-w-0 flex-1">
                    <RadixSelect.ItemText>{type.name}</RadixSelect.ItemText>
                  </span>
                  {hint && <span className="shrink-0 text-sm text-text-muted tabular-nums">{hint}</span>}
                  <RadixSelect.ItemIndicator className="absolute right-2 inline-flex">
                    <Check aria-hidden="true" className="size-4 text-accent-text" />
                  </RadixSelect.ItemIndicator>
                </RadixSelect.Item>
              );
            })}
          </RadixSelect.Viewport>
        </RadixSelect.Content>
      </RadixSelect.Portal>
    </RadixSelect.Root>
  );
}
