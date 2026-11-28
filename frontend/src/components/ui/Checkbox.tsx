import { useId, type ReactNode } from 'react';
import { Check, Minus } from 'lucide-react';
import { Checkbox as RadixCheckbox, Switch as RadixSwitch } from 'radix-ui';
import { cn } from '@/lib/utils';

interface ToggleProps {
  label: ReactNode;
  description?: ReactNode;
  disabled?: boolean;
  name?: string;
  className?: string;
}

interface CheckboxProps extends ToggleProps {
  checked: boolean | 'indeterminate';
  onCheckedChange: (checked: boolean) => void;
}

function ToggleLabel({ id, label, description }: { id: string; label: ReactNode; description?: ReactNode }) {
  return (
    <span className="flex flex-col">
      <label htmlFor={id} className="text-base text-text">
        {label}
      </label>
      {description && (
        <span id={`${id}-description`} className="text-sm text-text-muted">
          {description}
        </span>
      )}
    </span>
  );
}

export function Checkbox({ label, description, checked, onCheckedChange, disabled, name, className }: CheckboxProps) {
  const id = useId();
  return (
    <div className={cn('flex items-start gap-2.5', className)}>
      {/* The ::before overlay gives the 16px box a 24px hit area (WCAG 2.5.8). */}
      <span className="flex size-6 shrink-0 items-center justify-center">
        <RadixCheckbox.Root
          id={id}
          name={name}
          checked={checked}
          disabled={disabled}
          aria-describedby={description ? `${id}-description` : undefined}
          onCheckedChange={(value) => onCheckedChange(value === true)}
          className="relative flex size-4 items-center before:absolute before:-inset-1 justify-center rounded-sm border border-border-strong bg-surface text-accent-fg transition-colors hover:border-text-subtle disabled:opacity-55 data-[state=checked]:border-accent data-[state=checked]:bg-accent data-[state=indeterminate]:border-accent data-[state=indeterminate]:bg-accent"
        >
          <RadixCheckbox.Indicator>
            {checked === 'indeterminate' ? (
              <Minus aria-hidden="true" className="size-3" strokeWidth={3} />
            ) : (
              <Check aria-hidden="true" className="size-3" strokeWidth={3} />
            )}
          </RadixCheckbox.Indicator>
        </RadixCheckbox.Root>
      </span>
      <span className="pt-0.5">
        <ToggleLabel id={id} label={label} description={description} />
      </span>
    </div>
  );
}

interface SwitchProps extends ToggleProps {
  checked: boolean;
  onCheckedChange: (checked: boolean) => void;
}

export function Switch({ label, description, checked, onCheckedChange, disabled, name, className }: SwitchProps) {
  const id = useId();
  return (
    <div className={cn('flex items-start justify-between gap-4', className)}>
      <ToggleLabel id={id} label={label} description={description} />
      <RadixSwitch.Root
        id={id}
        name={name}
        checked={checked}
        disabled={disabled}
        onCheckedChange={onCheckedChange}
        aria-describedby={description ? `${id}-description` : undefined}
        className="relative inline-flex h-6 w-10 shrink-0 items-center rounded-full border border-border-strong bg-subtle transition-colors disabled:opacity-55 data-[state=checked]:border-accent data-[state=checked]:bg-accent"
      >
        <RadixSwitch.Thumb className="block size-4.5 translate-x-0.5 rounded-full bg-surface shadow-1 ring-1 ring-border-strong transition-transform data-[state=checked]:translate-x-[18px] data-[state=checked]:ring-accent" />
      </RadixSwitch.Root>
    </div>
  );
}
