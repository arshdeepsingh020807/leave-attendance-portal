import type { Feature } from '@/app/types';
import { holidaysNav } from './nav';

export const holidaysFeature: Feature = {
  id: 'holidays',
  routes: [
    { path: 'holidays', handle: { crumb: 'Holidays' }, lazy: async () => ({ Component: (await import('./HolidaysPage')).HolidaysPage }) },
  ],
  nav: holidaysNav,
};
