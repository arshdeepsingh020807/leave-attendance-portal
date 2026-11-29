import { requirePermission } from '@/app/guards';
import type { Feature } from '@/app/types';
import { APPROVER, approvalsNav } from './nav';

export const approvalsFeature: Feature = {
  id: 'approvals',
  routes: [
    requirePermission(APPROVER, [
      { path: 'approvals', handle: { crumb: 'Approvals' }, lazy: async () => ({ Component: (await import('./ApprovalsPage')).ApprovalsPage }) },
    ]),
  ],
  nav: approvalsNav,
};
