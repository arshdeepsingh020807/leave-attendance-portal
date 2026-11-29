import { FileStack } from 'lucide-react';
import type { NavItem } from '@/app/types';

export const leaveAdminNav: NavItem[] = [
  {
    label: 'Leave policies',
    to: '/leave/policies',
    icon: FileStack,
    group: 'Organisation',
    order: 20,
    permission: 'POLICY_MANAGE',
    keywords: ['leave types', 'quota', 'accrual', 'carry forward', 'entitlement'],
  },
];
