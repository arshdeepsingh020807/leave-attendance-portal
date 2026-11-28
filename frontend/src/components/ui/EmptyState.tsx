import type { ReactNode } from 'react';
import { RotateCw, TriangleExclamationPoint, type LucideIcon } from 'lucide-react';
import { cn } from '@/lib/utils';
import { Button } from './Button';

interface EmptyStateProps {
  title: string;
  description?: ReactNode;
  icon?: LucideIcon;
  action?: ReactNode;
  className?: string;
}

export function EmptyState({ title, description, icon: Icon, action, className }: EmptyStateProps) {
  return (
    <div className={cn('flex flex-col items-center px-6 py-12 text-center', className)}>
      {Icon && (
        <span className="mb-3 flex size-10 items-center justify-center rounded-lg bg-subtle text-text-muted">
          <Icon aria-hidden="true" className="size-5" />
        </span>
      )}
      <p className="text-md font-semibold text-text">{title}</p>
      {description && <p className="mt-1 max-w-sm text-base text-text-muted">{description}</p>}
      {action && <div className="mt-4">{action}</div>}
    </div>
  );
}

interface ErrorStateProps {
  title?: string;
  message?: string;
  onRetry?: () => void;
  className?: string;
}

export function ErrorState({
  title = 'Something went wrong',
  message = 'The information could not be loaded.',
  onRetry,
  className,
}: ErrorStateProps) {
  return (
    <div role="alert" className={cn('flex flex-col items-center px-6 py-12 text-center', className)}>
      <span className="mb-3 flex size-10 items-center justify-center rounded-lg bg-danger-soft text-danger-text">
        <TriangleExclamationPoint aria-hidden="true" className="size-5" />
      </span>
      <p className="text-md font-semibold text-text">{title}</p>
      <p className="mt-1 max-w-sm text-base text-text-muted">{message}</p>
      {onRetry && (
        <Button variant="secondary" size="sm" className="mt-4" onClick={onRetry}>
          <RotateCw aria-hidden="true" />
          Try again
        </Button>
      )}
    </div>
  );
}

type AlertTone = 'info' | 'success' | 'warning' | 'danger';

const alertTones: Record<AlertTone, string> = {
  info: 'border-info/30 bg-info-soft text-info-text',
  success: 'border-success/30 bg-success-soft text-success-text',
  warning: 'border-warning/30 bg-warning-soft text-warning-text',
  danger: 'border-danger/30 bg-danger-soft text-danger-text',
};

/** Inline message for form-level errors and notices. Danger alerts are announced immediately. */
export function Alert({ tone = 'info', children, className }: { tone?: AlertTone; children: ReactNode; className?: string }) {
  return (
    <div
      role={tone === 'danger' ? 'alert' : 'status'}
      className={cn('rounded-md border px-3 py-2.5 text-sm', alertTones[tone], className)}
    >
      {children}
    </div>
  );
}
