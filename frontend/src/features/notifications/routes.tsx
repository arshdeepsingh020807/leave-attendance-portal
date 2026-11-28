import type { Feature } from '@/app/types';
import { notificationsNav } from './nav';

export const notificationsFeature: Feature = {
  id: 'notifications',
  routes: [
    {
      path: 'notifications',
      handle: { crumb: 'Notifications' },
      lazy: async () => ({ Component: (await import('./NotificationsPage')).NotificationsPage }),
    },
  ],
  nav: notificationsNav,
};
