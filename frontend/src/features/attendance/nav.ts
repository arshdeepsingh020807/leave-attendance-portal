import { CalendarCheck, ClipboardList, FilePenLine, UsersRound } from 'lucide-react';
import type { NavItem, Shortcut } from '@/app/types';

export const attendanceNav: NavItem[] = [
  {
    label: 'My attendance',
    to: '/attendance',
    icon: CalendarCheck,
    group: 'Workspace',
    order: 20,
    end: true,
    permission: 'SELF_SERVICE',
    keywords: ['check in', 'check out', 'clock in', 'timesheet'],
  },
  {
    label: 'Team attendance',
    to: '/attendance/team',
    icon: UsersRound,
    group: 'Team',
    order: 20,
    permission: ['TEAM_VIEW', 'ATTENDANCE_MANAGE'],
    keywords: ['who is in', 'present', 'absent'],
  },
  {
    label: 'Attendance register',
    to: '/attendance/records',
    icon: ClipboardList,
    group: 'Organisation',
    order: 30,
    permission: 'ATTENDANCE_MANAGE',
    keywords: ['attendance records', 'edit attendance'],
  },
  {
    label: 'Corrections review',
    to: '/attendance/corrections?tab=review',
    icon: FilePenLine,
    group: 'Organisation',
    order: 31,
    permission: 'ATTENDANCE_MANAGE',
    keywords: ['attendance corrections', 'missing check-out', 'approve'],
  },
];

export const attendanceShortcuts: Shortcut[] = [
  {
    label: 'My correction requests',
    to: '/attendance/corrections',
    icon: FilePenLine,
    permission: 'SELF_SERVICE',
    keywords: ['fix attendance', 'forgot to check out'],
  },
];
