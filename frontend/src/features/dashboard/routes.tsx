import type { Feature } from '@/app/types';
import { dashboardNav } from './nav';

/** The signed-in home page: role-aware dashboards (REQ-DASH-01..04). */
export const dashboardFeature: Feature = {
  id: 'dashboard',
  routes: [
    {
      index: true,
      handle: { crumb: 'Home' },
      lazy: async () => ({ Component: (await import('./DashboardPage')).DashboardPage }),
    },
  ],
  nav: dashboardNav,
};
