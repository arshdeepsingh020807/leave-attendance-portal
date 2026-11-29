import { Navigate } from 'react-router';
import { requirePermission } from '@/app/guards';
import type { Feature } from '@/app/types';
import { usePermission } from '@/auth/AuthProvider';
import { leaveNav, leaveShortcuts } from './nav';
import { leavePaths } from './paths';

/** Comp-off notifications from the server link to /attendance/comp-off; send each reader to the right tab. */
function CompOffLink() {
  return <Navigate to={usePermission('ATTENDANCE_MANAGE') ? leavePaths.compOffReview : leavePaths.compOff} replace />;
}

export const leaveFeature: Feature = {
  id: 'leave',
  routes: [
    {
      path: 'leave',
      handle: { crumb: 'My leave' },
      children: [
        { index: true, lazy: async () => ({ Component: (await import('./MyLeavePage')).MyLeavePage }) },
        { path: 'apply', handle: { crumb: 'Apply for leave' }, lazy: async () => ({ Component: (await import('./ApplyLeavePage')).ApplyLeavePage }) },
        { path: 'balances', handle: { crumb: 'Balances' }, lazy: async () => ({ Component: (await import('./BalancesPage')).BalancesPage }) },
        {
          path: 'comp-off',
          handle: { crumb: 'Comp-off' },
          children: [
            { index: true, lazy: async () => ({ Component: (await import('./CompOffPage')).MyCompOffPage }) },
            requirePermission('ATTENDANCE_MANAGE', [
              { path: 'review', handle: { crumb: 'Review' }, lazy: async () => ({ Component: (await import('./CompOffPage')).CompOffReviewPage }) },
            ]),
          ],
        },
      ],
    },
    {
      path: 'leave/requests/:id',
      handle: { crumb: 'Leave request' },
      lazy: async () => ({ Component: (await import('./LeaveRequestPage')).LeaveRequestPage }),
    },
    { path: 'attendance/comp-off', element: <CompOffLink /> },
  ],
  nav: leaveNav,
  shortcuts: leaveShortcuts,
};
