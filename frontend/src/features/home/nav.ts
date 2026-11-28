import { House } from 'lucide-react';
import type { NavItem } from '@/app/types';

export const homeNav: NavItem[] = [
  { label: 'Home', to: '/', icon: House, group: 'Workspace', order: 0, end: true, keywords: ['dashboard', 'start'] },
];
