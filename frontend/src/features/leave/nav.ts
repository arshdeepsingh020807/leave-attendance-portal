import { CalendarPlus, CalendarRange, ClockArrowUp, Scale, TimerReset } from 'lucide-react';
import type { NavItem, Shortcut } from '@/app/types';
import { leavePaths } from './paths';

export const leaveNav: NavItem[] = [
  { label: 'Apply for leave', to: leavePaths.apply, icon: CalendarPlus, group: 'Workspace', order: 10, keywords: ['time off', 'request leave', 'vacation', 'holiday request'] },
  { label: 'My leave', to: leavePaths.mine, icon: CalendarRange, group: 'Workspace', order: 11, end: true, keywords: ['time off', 'requests', 'cancel leave'] },
  { label: 'Comp-off review', to: leavePaths.compOffReview, icon: ClockArrowUp, group: 'Organisation', order: 30, permission: 'ATTENDANCE_MANAGE', keywords: ['compensatory', 'weekend work', 'holiday work'] },
];

export const leaveShortcuts: Shortcut[] = [
  { label: 'Leave balances', to: leavePaths.balances, icon: Scale, keywords: ['remaining leave', 'ledger', 'adjust balance', 'days left'] },
  { label: 'Comp-off', to: leavePaths.compOff, icon: TimerReset, keywords: ['compensatory leave', 'weekend work', 'holiday work'] },
];
