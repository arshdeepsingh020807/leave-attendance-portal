import { requirePermission } from '@/app/guards';
import type { Feature } from '@/app/types';
import { leaveAdminNav } from './nav';

export const leaveAdminFeature: Feature = {
  id: 'leave-admin',
  routes: [
    requirePermission('POLICY_MANAGE', [
      { path: 'leave/policies', handle: { crumb: 'Leave policies' }, lazy: async () => ({ Component: (await import('./PoliciesPage')).PoliciesPage }) },
    ]),
  ],
  nav: leaveAdminNav,
};
