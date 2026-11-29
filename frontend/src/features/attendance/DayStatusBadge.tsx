import {
  BriefcaseBusiness,
  CalendarClock,
  CalendarDays,
  CalendarMinus,
  CircleDashed,
  CircleSlash,
  ClockAlert,
  Hourglass,
  LogIn,
  Timer,
  TreePalm,
  UserCheck,
  UserX,
  type LucideIcon,
} from 'lucide-react';
import { cn } from '@/lib/utils';
import type { DayStatus } from './api';

interface StatusStyle {
  label: string;
  icon: LucideIcon;
  /** Background/text token pair; every pair is covered by check:contrast. */
  colours: string;
  /** Solid marker used in the calendar view. */
  marker: string;
}

/** Colour, icon and text together, so a status never depends on colour alone (WCAG 1.4.1). */
export const DAY_STATUS: Record<DayStatus, StatusStyle> = {
  PRESENT: { label: 'Present', icon: UserCheck, colours: 'bg-status-present-bg text-status-present-fg', marker: 'bg-success' },
  HALF_DAY: { label: 'Half day', icon: CircleDashed, colours: 'bg-status-pending-bg text-status-pending-fg', marker: 'bg-warning' },
  SHORT_DAY: { label: 'Short day', icon: Hourglass, colours: 'bg-status-late-bg text-status-late-fg', marker: 'bg-warning' },
  WORKED_HOLIDAY: { label: 'Worked holiday', icon: BriefcaseBusiness, colours: 'bg-status-holiday-bg text-status-holiday-fg', marker: 'bg-info' },
  MISSING_CHECKOUT: { label: 'Missing check-out', icon: ClockAlert, colours: 'bg-status-rejected-bg text-status-rejected-fg', marker: 'bg-danger' },
  IN_PROGRESS: { label: 'In progress', icon: Timer, colours: 'bg-accent-soft text-accent-soft-text', marker: 'bg-accent' },
  ABSENT: { label: 'Absent', icon: UserX, colours: 'bg-status-absent-bg text-status-absent-fg', marker: 'bg-danger' },
  ON_LEAVE: { label: 'On leave', icon: CalendarMinus, colours: 'bg-status-leave-bg text-status-leave-fg', marker: 'bg-status-leave-fg' },
  HALF_DAY_LEAVE: { label: 'Half-day leave', icon: CalendarMinus, colours: 'bg-status-leave-bg text-status-leave-fg', marker: 'bg-status-leave-fg' },
  HOLIDAY: { label: 'Holiday', icon: TreePalm, colours: 'bg-status-holiday-bg text-status-holiday-fg', marker: 'bg-info' },
  WEEKEND: { label: 'Weekend', icon: CalendarDays, colours: 'bg-status-weekend-bg text-status-weekend-fg', marker: 'bg-border-strong' },
  NOT_CHECKED_IN: { label: 'Not checked in', icon: LogIn, colours: 'bg-info-soft text-info-text', marker: 'bg-info' },
  UPCOMING: { label: 'Upcoming', icon: CalendarClock, colours: 'bg-status-cancelled-bg text-status-cancelled-fg', marker: 'bg-border' },
  NOT_JOINED: { label: 'Not employed', icon: CircleSlash, colours: 'bg-status-cancelled-bg text-status-cancelled-fg', marker: 'bg-border' },
};

export function DayStatusBadge({ status, className }: { status: DayStatus; className?: string }) {
  const { label, icon: Icon, colours } = DAY_STATUS[status];
  return (
    <span
      className={cn(
        'inline-flex h-5.5 items-center gap-1 rounded-md px-1.5 text-xs font-medium whitespace-nowrap',
        colours,
        className,
      )}
    >
      <Icon aria-hidden="true" className="size-3.5" />
      {label}
    </span>
  );
}

/** Late arrival and early departure flags shown next to a status. */
export function TimeFlags({ late, earlyDeparture }: { late: boolean; earlyDeparture?: boolean }) {
  if (!late && !earlyDeparture) return null;
  return (
    <span className="inline-flex flex-wrap gap-1">
      {late && (
        <span className="inline-flex h-5.5 items-center rounded-md border border-warning/40 px-1.5 text-xs font-medium text-warning-text">
          Late
        </span>
      )}
      {earlyDeparture && (
        <span className="inline-flex h-5.5 items-center rounded-md border border-warning/40 px-1.5 text-xs font-medium text-warning-text">
          Left early
        </span>
      )}
    </span>
  );
}
