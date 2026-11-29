import type { ReactNode } from 'react';
import { ArrowRight, TreePalm } from 'lucide-react';
import { Link } from 'react-router';
import { Skeleton } from '@/components/ui/Card';
import { EmptyState } from '@/components/ui/EmptyState';
import { cn } from '@/lib/utils';
import type { Holiday, TeamSummary } from './api';
import { formatNumber, formatPercent, shortMonth, weekday } from './format';
import { holidayType } from './labels';

/** "View all"-style link for a card header. */
export function CardLink({ to, children }: { to: string; children: ReactNode }) {
  return (
    <Link
      to={to}
      className="group inline-flex items-center gap-1 rounded-sm text-sm font-medium text-accent-text hover:underline"
    >
      {children}
      <ArrowRight aria-hidden="true" className="size-3.5 transition-transform group-hover:translate-x-0.5" />
    </Link>
  );
}

export interface Kpi {
  label: string;
  /** Numbers are formatted; text (for example "–") is shown as given. */
  value: number | string;
  hint?: ReactNode;
  to?: string;
  /** Draws attention to a figure that needs action. */
  attention?: boolean;
}

/**
 * One band of headline figures sharing a single surface, so they read as a summary rather than separate cards.
 * Cells wrap to fill each row, whatever the count.
 */
export function KpiStrip({ items, label, size = 'lg' }: { items: readonly Kpi[]; label: string; size?: 'md' | 'lg' }) {
  return (
    <div className="overflow-hidden rounded-lg border border-border bg-surface shadow-1">
      <ul aria-label={label} className="-mr-px -mb-px flex flex-wrap">
        {items.map((item) => {
          const body = (
            <>
              <span className="flex items-center gap-1.5 text-sm text-text-muted">
                {item.attention && <span aria-hidden="true" className="size-1.5 shrink-0 rounded-full bg-warning" />}
                {item.label}
              </span>
              <span className={cn('mt-1 block font-semibold tracking-tight text-text', size === 'lg' ? 'text-xl' : 'text-lg')}>
                {typeof item.value === 'number' ? formatNumber(item.value) : item.value}
              </span>
              {item.hint && <span className="mt-0.5 block text-sm text-text-muted">{item.hint}</span>}
            </>
          );
          const padding = size === 'lg' ? 'p-4' : 'px-4 py-3';
          return (
            <li key={item.label} className="flex min-w-36 flex-1 basis-40 border-r border-b border-border">
              {item.to ? (
                <Link to={item.to} className={cn('flex-1 transition-colors hover:bg-subtle', padding)}>
                  {body}
                </Link>
              ) : (
                <div className={cn('flex-1', padding)}>{body}</div>
              )}
            </li>
          );
        })}
      </ul>
    </div>
  );
}

export interface Segment {
  key: string;
  label: string;
  value: number;
  color: string;
}

/** Today's head counts in the status colours; "late" is part of "present", so it is reported beside the meter. */
export function teamSegments(today: TeamSummary): Segment[] {
  return [
    { key: 'present', label: 'Present', value: today.present, color: 'var(--success)' },
    { key: 'onLeave', label: 'On leave', value: today.onLeave, color: 'var(--info)' },
    { key: 'absent', label: 'Absent', value: today.absent, color: 'var(--danger)' },
    { key: 'notCheckedIn', label: 'Not checked in', value: today.notCheckedIn, color: 'var(--border-strong)' },
  ];
}

export function segmentSummary(segments: readonly Segment[]): string {
  return segments.map((segment) => `${segment.label} ${formatNumber(segment.value)}`).join(', ');
}

/** A thin part-to-whole bar. Parts at zero draw nothing; 2px surface gaps separate the rest. */
export function SegmentedBar({ segments, label, className }: { segments: readonly Segment[]; label: string; className?: string }) {
  const total = segments.reduce((sum, segment) => sum + segment.value, 0);
  return (
    <div role="img" aria-label={`${label}: ${segmentSummary(segments)}`} className={cn('flex h-2 gap-0.5', className)}>
      {total === 0 ? (
        <span className="flex-1 rounded-full bg-subtle" />
      ) : (
        segments
          .filter((segment) => segment.value > 0)
          .map((segment) => (
            <span
              key={segment.key}
              className="rounded-full"
              style={{ flexGrow: segment.value, flexBasis: 0, background: segment.color }}
            />
          ))
      )}
    </div>
  );
}

/** Segmented bar with a legend that carries every count, so nothing depends on colour or hover. */
export function SegmentedMeter({ segments, label }: { segments: readonly Segment[]; label: string }) {
  const total = segments.reduce((sum, segment) => sum + segment.value, 0);
  return (
    <div className="flex flex-col gap-3">
      <SegmentedBar segments={segments} label={label} className="h-2.5" />
      <ul className="grid grid-cols-2 gap-x-4 gap-y-2 sm:grid-cols-4">
        {segments.map((segment) => (
          <li key={segment.key} className="flex flex-col">
            <span className="flex items-center gap-1.5 text-sm text-text-muted">
              <span aria-hidden="true" className="size-2.5 rounded-sm" style={{ background: segment.color }} />
              {segment.label}
            </span>
            <span className="mt-0.5 text-md font-semibold text-text">
              {formatNumber(segment.value)}
              {total > 0 && (
                <span className="ml-1.5 text-sm font-normal text-text-muted">{formatPercent(segment.value / total)}</span>
              )}
            </span>
          </li>
        ))}
      </ul>
    </div>
  );
}

export interface BarItem {
  key: string | number;
  label: ReactNode;
  value: number;
  display: string;
  color?: string;
  hint?: ReactNode;
}

/** Horizontal bars with the label above and the value at the end; scaled to the largest value or `max`. */
export function BarList({ items, max, label, inline = false }: { items: readonly BarItem[]; max?: number; label: string; inline?: boolean }) {
  const scale = max ?? Math.max(...items.map((item) => item.value), 0);
  const width = (item: BarItem) => `${scale > 0 ? Math.max((item.value / scale) * 100, item.value > 0 ? 2 : 0) : 0}%`;
  if (inline) {
    return (
      <ul aria-label={label} className="flex flex-col gap-2.5">
        {items.map((item) => (
          <li key={item.key} className="grid grid-cols-[minmax(0,9rem)_1fr_auto] items-center gap-3 text-sm sm:grid-cols-[minmax(0,12rem)_1fr_auto]">
            <span className="truncate text-text">{item.label}</span>
            <span aria-hidden="true" className="h-2 rounded-full bg-subtle">
              <span className="block h-full rounded-full" style={{ width: width(item), background: item.color ?? 'var(--accent)' }} />
            </span>
            <span className="w-14 text-right font-medium text-text tabular-nums">{item.display}</span>
          </li>
        ))}
      </ul>
    );
  }
  return (
    <ul aria-label={label} className="flex flex-col gap-3.5">
      {items.map((item) => (
        <li key={item.key}>
          <div className="flex items-baseline justify-between gap-3 text-sm">
            <span className="min-w-0 truncate text-text">{item.label}</span>
            <span className="shrink-0 font-medium text-text tabular-nums">{item.display}</span>
          </div>
          <div aria-hidden="true" className="mt-1.5 h-2 rounded-full bg-subtle">
            <div
              className="h-full rounded-full"
              style={{
                width: width(item),
                background: item.color ?? 'var(--accent)',
              }}
            />
          </div>
          {item.hint && <p className="mt-1 text-xs text-text-muted">{item.hint}</p>}
        </li>
      ))}
    </ul>
  );
}

export function HolidayList({ holidays }: { holidays: readonly Holiday[] }) {
  if (holidays.length === 0) {
    return (
      <EmptyState
        icon={TreePalm}
        title="No upcoming holidays"
        description="Holidays HR adds to the calendar will appear here."
        className="py-8"
      />
    );
  }
  return (
    <ul className="divide-y divide-border">
      {holidays.map((holiday) => (
        <li key={`${holiday.date}-${holiday.name}`} className="flex items-center gap-3 py-2.5 first:pt-0 last:pb-0">
          <time
            dateTime={holiday.date}
            className="flex w-11 shrink-0 flex-col items-center rounded-md border border-border py-1 leading-none"
          >
            <span className="text-[0.6875rem] font-medium text-text-muted uppercase">{shortMonth(holiday.date.slice(0, 7))}</span>
            <span className="mt-0.5 text-md font-semibold text-text">{Number(holiday.date.slice(8))}</span>
          </time>
          <div className="min-w-0">
            <p className="truncate text-base font-medium text-text">{holiday.name}</p>
            <p className="text-sm text-text-muted">
              {weekday(holiday.date)} · {holidayType(holiday.type)}
            </p>
          </div>
        </li>
      ))}
    </ul>
  );
}

/** Placeholder blocks in the rough shape of a view while it loads. */
export function ViewSkeleton({ blocks }: { blocks: readonly string[] }) {
  return (
    <div aria-busy="true" className="grid gap-5 lg:grid-cols-12">
      <span className="sr-only" role="status">
        Loading dashboard…
      </span>
      {blocks.map((className, index) => (
        <Skeleton key={index} className={cn('rounded-lg', className)} />
      ))}
    </div>
  );
}
