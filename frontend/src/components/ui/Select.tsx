import { Check, ChevronDown } from 'lucide-react';
import { Select as RadixSelect } from 'radix-ui';
import { cn } from '@/lib/utils';
import { useFieldControl } from './FormField';
import { controlClass } from './Input';

interface SelectOption {
  value: string;
  label: string;
  disabled?: boolean;
}

interface SelectProps {
  options: readonly SelectOption[];
  value: string | undefined;
  onValueChange: (value: string) => void;
  placeholder?: string;
  disabled?: boolean;
  name?: string;
  /** Needed when the select is not inside a FormField (for example a table filter). */
  'aria-label'?: string;
  className?: string;
}

export function Select({ options, value, onValueChange, placeholder = 'Select…', disabled, name, className, ...rest }: SelectProps) {
  const field = useFieldControl();
  return (
    <RadixSelect.Root value={value ?? ''} onValueChange={onValueChange} disabled={disabled} name={name}>
      <RadixSelect.Trigger
        {...field}
        aria-label={rest['aria-label']}
        className={cn(
          controlClass,
          'inline-flex h-9 items-center justify-between gap-2 px-3 text-left data-placeholder:text-text-subtle',
          className,
        )}
      >
        <span className="truncate">
          <RadixSelect.Value placeholder={placeholder} />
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
            {options.map((option) => (
              <RadixSelect.Item
                key={option.value}
                value={option.value}
                disabled={option.disabled}
                className="relative flex h-8 cursor-default items-center rounded-md pr-8 pl-2.5 text-base text-text outline-none select-none data-disabled:text-text-subtle data-highlighted:bg-hover"
              >
                <RadixSelect.ItemText>{option.label}</RadixSelect.ItemText>
                <RadixSelect.ItemIndicator className="absolute right-2 inline-flex">
                  <Check aria-hidden="true" className="size-4 text-accent-text" />
                </RadixSelect.ItemIndicator>
              </RadixSelect.Item>
            ))}
          </RadixSelect.Viewport>
        </RadixSelect.Content>
      </RadixSelect.Portal>
    </RadixSelect.Root>
  );
}
