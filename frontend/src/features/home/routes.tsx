import type { Feature } from '@/app/types';
import { homeNav } from './nav';

/** Temporary signed-in landing page until the role dashboards replace it. */
export const homeFeature: Feature = {
  id: 'home',
  routes: [{ index: true, handle: { crumb: 'Home' }, lazy: async () => ({ Component: (await import('./HomePage')).HomePage }) }],
  nav: homeNav,
};
