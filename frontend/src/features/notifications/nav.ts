import { Bell } from 'lucide-react';
import type { NavItem } from '@/app/types';

export const notificationsNav: NavItem[] = [
  { label: 'Notifications', to: '/notifications', icon: Bell, group: 'Workspace', order: 90, keywords: ['inbox', 'alerts'] },
];
