import { ChartNoAxesCombined } from 'lucide-react';
import type { Feature } from '@/app/types';

/** Reports for everyone: the server lists only the reports, and the data, each caller may see (REQ-RPT-12). */
export const reportsFeature: Feature = {
  id: 'reports',
  routes: [
    {
      path: 'reports',
      handle: { crumb: 'Reports & analytics' },
      lazy: async () => ({ Component: (await import('./ReportsPage')).ReportsPage }),
    },
  ],
  nav: [
    {
      label: 'Reports & analytics',
      to: '/reports',
      icon: ChartNoAxesCombined,
      group: 'Organisation',
      order: 50,
      keywords: ['report', 'export', 'csv', 'pdf', 'analytics'],
    },
  ],
};
