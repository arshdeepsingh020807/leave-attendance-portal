import type { ReactNode } from 'react';
import {
  AlarmClock,
  Ban,
  CalendarDays,
  CalendarMinus,
  CircleCheck,
  CircleX,
  Clock,
  TreePalm,
  UserCheck,
  UserX,
  type LucideIcon,
} from 'lucide-react';
import { cn } from '@/lib/utils';

type Tone = 'neutral' | 'accent' | 'success' | 'warning' | 'danger' | 'info';

const tones: Record<Tone, string> = {
  neutral: 'bg-subtle text-text-muted',
  accent: 'bg-accent-soft text-accent-soft-text',
  success: 'bg-success-soft text-success-text',
  warning: 'bg-warning-soft text-warning-text',
  danger: 'bg-danger-soft text-danger-text',
  info: 'bg-info-soft text-info-text',
};

const badgeBase = 'inline-flex h-5.5 items-center gap-1 rounded-md px-1.5 text-xs font-medium whitespace-nowrap';

export function Badge({ tone = 'neutral', children, className }: { tone?: Tone; children: ReactNode; className?: string }) {
  return <span className={cn(badgeBase, tones[tone], className)}>{children}</span>;
}

export type Status =
  | 'PENDING'
  | 'APPROVED'
  | 'REJECTED'
  | 'CANCELLED'
  | 'PRESENT'
  | 'ABSENT'
  | 'LATE'
  | 'LEAVE'
  | 'HOLIDAY'
  | 'WEEKEND';

/** Colour, icon and text together, so status never depends on colour alone (WCAG 1.4.1). */
const statuses: Record<Status, { label: string; icon: LucideIcon; className: string }> = {
  PENDING: { label: 'Pending', icon: Clock, className: 'bg-status-pending-bg text-status-pending-fg' },
  APPROVED: { label: 'Approved', icon: CircleCheck, className: 'bg-status-approved-bg text-status-approved-fg' },
  REJECTED: { label: 'Rejected', icon: CircleX, className: 'bg-status-rejected-bg text-status-rejected-fg' },
  CANCELLED: { label: 'Cancelled', icon: Ban, className: 'bg-status-cancelled-bg text-status-cancelled-fg' },
  PRESENT: { label: 'Present', icon: UserCheck, className: 'bg-status-present-bg text-status-present-fg' },
  ABSENT: { label: 'Absent', icon: UserX, className: 'bg-status-absent-bg text-status-absent-fg' },
  LATE: { label: 'Late', icon: AlarmClock, className: 'bg-status-late-bg text-status-late-fg' },
  LEAVE: { label: 'On leave', icon: CalendarMinus, className: 'bg-status-leave-bg text-status-leave-fg' },
  HOLIDAY: { label: 'Holiday', icon: TreePalm, className: 'bg-status-holiday-bg text-status-holiday-fg' },
  WEEKEND: { label: 'Weekend', icon: CalendarDays, className: 'bg-status-weekend-bg text-status-weekend-fg' },
};

interface StatusBadgeProps {
  status: Status;
  /** Overrides the default text, for example "Awaiting HR" for a pending request. */
  label?: string;
  className?: string;
}

export function StatusBadge({ status, label, className }: StatusBadgeProps) {
  const { label: defaultLabel, icon: Icon, className: colours } = statuses[status];
  return (
    <span className={cn(badgeBase, colours, className)}>
      <Icon aria-hidden="true" className="size-3.5" />
      {label ?? defaultLabel}
    </span>
  );
}
