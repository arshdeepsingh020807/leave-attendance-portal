import { CalendarDays, Users } from 'lucide-react';
import type { NavItem, Shortcut } from '@/app/types';
import { calendarPaths } from './paths';

export const calendarNav: NavItem[] = [
  { label: 'Calendar', to: calendarPaths.me, icon: CalendarDays, group: 'Workspace', order: 20, end: true, keywords: ['month', 'my calendar', 'attendance', 'schedule'] },
  { label: 'Team calendar', to: calendarPaths.team, icon: Users, group: 'Team', order: 10, permission: 'TEAM_VIEW', keywords: ['who is away', 'who is off', 'team leave'] },
];

export const calendarShortcuts: Shortcut[] = [
  { label: 'Organisation calendar', to: calendarPaths.org, icon: CalendarDays, permission: 'LEAVE_VIEW_ALL', keywords: ['who is away', 'department leave', 'company calendar'] },
];
