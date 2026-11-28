import { createContext, use, useId, type ReactNode } from 'react';
import { CircleExclamationPoint } from 'lucide-react';
import { cn } from '@/lib/utils';

interface FieldControl {
  id: string;
  'aria-describedby'?: string;
  'aria-invalid'?: true;
  'aria-required'?: true;
}

const FieldContext = createContext<FieldControl | null>(null);

/** Accessibility attributes for the control inside a FormField (id, description, invalid and required state). */
export function useFieldControl(): FieldControl | null {
  return use(FieldContext);
}

interface FormFieldProps {
  label: ReactNode;
  children: ReactNode;
  hint?: ReactNode;
  error?: string;
  required?: boolean;
  /** Content aligned with the label, such as a "Forgot password?" link. */
  labelAction?: ReactNode;
  className?: string;
}

export function FormField({ label, children, hint, error, required, labelAction, className }: FormFieldProps) {
  const id = useId();
  const hintId = hint ? `${id}-hint` : undefined;
  const errorId = error ? `${id}-error` : undefined;
  const describedBy = [errorId, hintId].filter(Boolean).join(' ') || undefined;
  const control: FieldControl = {
    id,
    ...(describedBy && { 'aria-describedby': describedBy }),
    ...(error && { 'aria-invalid': true as const }),
    ...(required && { 'aria-required': true as const }),
  };

  return (
    <div className={cn('flex flex-col gap-1.5', className)}>
      <div className="flex items-center justify-between gap-2">
        <label htmlFor={id} className="text-sm font-medium text-text">
          {label}
          {required && (
            <>
              {' '}
              <span aria-hidden="true" className="text-danger-text">
                *
              </span>
              <span className="sr-only">(required)</span>
            </>
          )}
        </label>
        {labelAction}
      </div>
      <FieldContext value={control}>{children}</FieldContext>
      {hint && (
        <div id={hintId} className="text-sm text-text-muted">
          {hint}
        </div>
      )}
      {error && (
        <p id={errorId} className="flex items-start gap-1.5 text-sm text-danger-text">
          <CircleExclamationPoint aria-hidden="true" className="mt-0.5 size-3.5 shrink-0" />
          {error}
        </p>
      )}
    </div>
  );
}
