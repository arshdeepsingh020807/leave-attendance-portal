import { TreePalm } from 'lucide-react';
import type { NavItem } from '@/app/types';

export const holidaysNav: NavItem[] = [
  { label: 'Holidays', to: '/holidays', icon: TreePalm, group: 'Workspace', order: 21, keywords: ['public holidays', 'festival', 'office closed'] },
];
