import { ClipboardCheck } from 'lucide-react';
import type { NavItem } from '@/app/types';
import type { Permission } from '@/auth/types';

/**
 * Who can have requests to decide: managers, HR, and administrators, who act as HR when no other HR user is
 * eligible. Roles are not permissions, so administrators are recognised by ROLE_ASSIGN, which only they hold.
 */
export const APPROVER: readonly Permission[] = ['LEAVE_APPROVE_MANAGER', 'LEAVE_APPROVE_HR', 'ROLE_ASSIGN'];

export const approvalsNav: NavItem[] = [
  {
    label: 'Approvals',
    to: '/approvals',
    icon: ClipboardCheck,
    group: 'Team',
    order: 0,
    permission: APPROVER,
    keywords: ['approve leave', 'reject leave', 'queue', 'pending requests'],
  },
];
