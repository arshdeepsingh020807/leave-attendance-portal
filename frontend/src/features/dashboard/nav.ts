import { House } from 'lucide-react';
import type { NavItem } from '@/app/types';

export const dashboardNav: NavItem[] = [
  { label: 'Home', to: '/', icon: House, group: 'Workspace', order: 0, end: true, keywords: ['dashboard', 'start', 'today'] },
];
