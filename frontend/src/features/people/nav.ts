import { Building2, BookUser, UserPlus } from 'lucide-react';
import type { NavItem, Shortcut } from '@/app/types';

export const peopleNav: NavItem[] = [
  { label: 'Directory', to: '/employees', icon: BookUser, group: 'Organisation', order: 10, keywords: ['employees', 'people', 'colleagues'] },
  { label: 'Departments', to: '/departments', icon: Building2, group: 'Organisation', order: 11, keywords: ['teams', 'org structure'] },
];

export const peopleShortcuts: Shortcut[] = [
  { label: 'Add employee', to: '/employees/new', icon: UserPlus, permission: 'EMPLOYEE_MANAGE', keywords: ['new hire', 'onboard'] },
];
