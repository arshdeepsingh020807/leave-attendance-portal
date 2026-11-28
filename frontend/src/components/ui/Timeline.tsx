import type { ReactNode } from 'react';
import { cn } from '@/lib/utils';

export interface TimelineItem {
  id: string | number;
  title: ReactNode;
  /** ISO instant; rendered in a <time> element. */
  time: string;
  timeLabel: string;
  description?: ReactNode;
  /** Badge or icon shown next to the title, for example the new status. */
  meta?: ReactNode;
  tone?: 'neutral' | 'accent' | 'success' | 'danger';
}

const dots = {
  neutral: 'bg-border-strong',
  accent: 'bg-accent',
  success: 'bg-success',
  danger: 'bg-danger',
};

/** Vertical history, oldest first, for example the approval trail of a leave request. */
export function Timeline({ items, className }: { items: readonly TimelineItem[]; className?: string }) {
  return (
    <ol className={cn('relative', className)}>
      {items.map((item, index) => (
        <li key={item.id} className="relative flex gap-3 pb-5 last:pb-0">
          {index < items.length - 1 && (
            <span aria-hidden="true" className="absolute top-4 bottom-0 left-[5px] w-px bg-border" />
          )}
          <span aria-hidden="true" className={cn('mt-1.5 size-[11px] shrink-0 rounded-full ring-4 ring-surface', dots[item.tone ?? 'neutral'])} />
          <div className="min-w-0 flex-1">
            <div className="flex flex-wrap items-center gap-x-2 gap-y-1">
              <p className="text-base font-medium text-text">{item.title}</p>
              {item.meta}
            </div>
            <time dateTime={item.time} className="text-sm text-text-muted">
              {item.timeLabel}
            </time>
            {item.description && <div className="mt-1.5 text-base text-text-muted">{item.description}</div>}
          </div>
        </li>
      ))}
    </ol>
  );
}

interface StatCardProps {
  label: string;
  value: ReactNode;
  /** Short comparison, for example "+2 vs last month". */
  delta?: { label: string; trend: 'up' | 'down' | 'flat' };
  hint?: ReactNode;
  /** Slot for a small chart such as a sparkline. */
  chart?: ReactNode;
  className?: string;
}

const trends = { up: 'text-success-text', down: 'text-danger-text', flat: 'text-text-muted' };

export function StatCard({ label, value, delta, hint, chart, className }: StatCardProps) {
  return (
    <div className={cn('rounded-lg border border-border bg-surface p-4 shadow-1', className)}>
      <p className="text-sm font-medium text-text-muted">{label}</p>
      <div className="mt-1.5 flex items-end justify-between gap-3">
        <div className="min-w-0">
          <p className="text-xl font-semibold tracking-tight text-text tabular-nums">{value}</p>
          {(delta || hint) && (
            <p className="mt-0.5 text-sm text-text-muted">
              {delta && <span className={cn('font-medium', trends[delta.trend])}>{delta.label}</span>}
              {delta && hint && ' · '}
              {hint}
            </p>
          )}
        </div>
        {chart && <div className="h-10 w-24 shrink-0">{chart}</div>}
      </div>
    </div>
  );
}
