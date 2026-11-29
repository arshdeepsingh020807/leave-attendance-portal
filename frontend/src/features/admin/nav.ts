import { CalendarClock, History, Settings, ShieldCheck, UserCog } from 'lucide-react';
import type { NavItem } from '@/app/types';

export const adminNav: NavItem[] = [
  { label: 'Users & access', to: '/admin/users', icon: UserCog, group: 'Administration', order: 10, permission: 'USER_MANAGE', keywords: ['accounts', 'deactivate', 'reset password', 'sign-in'] },
  { label: 'Roles & permissions', to: '/admin/roles', icon: ShieldCheck, group: 'Administration', order: 20, permission: ['USER_MANAGE', 'ROLE_ASSIGN'], keywords: ['access matrix', 'rbac'] },
  { label: 'Organisation settings', to: '/admin/settings', icon: Settings, group: 'Administration', order: 30, permission: 'SETTINGS_MANAGE', keywords: ['time zone', 'correction window', 'comp-off'] },
  { label: 'Work schedules', to: '/admin/schedules', icon: CalendarClock, group: 'Administration', order: 40, permission: 'SETTINGS_MANAGE', keywords: ['shifts', 'working hours', 'grace period'] },
  { label: 'Audit log', to: '/admin/audit', icon: History, group: 'Administration', order: 50, permission: ['AUDIT_VIEW', 'AUDIT_VIEW_ALL'], keywords: ['history', 'changes', 'activity'] },
];
