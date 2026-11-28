import { useState, type ComponentProps } from 'react';
import { Eye, EyeOff } from 'lucide-react';
import { cn } from '@/lib/utils';
import { useFieldControl } from './FormField';

export const controlClass =
  'w-full rounded-md border border-border-strong bg-surface text-base text-text shadow-1 transition-colors ' +
  'placeholder:text-text-subtle hover:border-text-subtle focus-visible:border-accent ' +
  'disabled:cursor-not-allowed disabled:bg-subtle disabled:text-text-subtle ' +
  'aria-invalid:border-danger';

export function Input({ className, ...props }: ComponentProps<'input'>) {
  const field = useFieldControl();
  return <input {...field} {...props} className={cn(controlClass, 'h-9 px-3', className)} />;
}

export function Textarea({ className, rows = 3, ...props }: ComponentProps<'textarea'>) {
  const field = useFieldControl();
  return <textarea rows={rows} {...field} {...props} className={cn(controlClass, 'min-h-20 px-3 py-2', className)} />;
}

/** Native date picker: keyboard accessible and localised by the browser. `min`/`max` take ISO dates (YYYY-MM-DD). */
export function DateInput({ className, ...props }: Omit<ComponentProps<'input'>, 'type'>) {
  return <Input type="date" {...props} className={cn('tabular-nums sm:max-w-48', className)} />;
}

/** Password field with a show/hide toggle. */
export function PasswordInput({ className, ...props }: Omit<ComponentProps<'input'>, 'type'>) {
  const [visible, setVisible] = useState(false);
  return (
    <div className="relative">
      <Input {...props} type={visible ? 'text' : 'password'} className={cn('pr-10', className)} />
      <button
        type="button"
        aria-label={visible ? 'Hide password' : 'Show password'}
        aria-pressed={visible}
        onClick={() => setVisible((value) => !value)}
        className="absolute top-1/2 right-1.5 inline-flex size-7 -translate-y-1/2 items-center justify-center rounded-sm text-text-muted hover:bg-hover hover:text-text"
      >
        {visible ? <EyeOff aria-hidden="true" className="size-4" /> : <Eye aria-hidden="true" className="size-4" />}
      </button>
    </div>
  );
}
