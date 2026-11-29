import { requirePermission } from '@/app/guards';
import type { Feature } from '@/app/types';
import { calendarNav, calendarShortcuts } from './nav';

const page = () => import('./CalendarPage');

export const calendarFeature: Feature = {
  id: 'calendar',
  routes: [
    {
      path: 'calendar',
      handle: { crumb: 'Calendar' },
      children: [
        { index: true, lazy: async () => ({ Component: (await page()).MyCalendarPage }) },
        requirePermission('TEAM_VIEW', [
          { path: 'team', handle: { crumb: 'Team' }, lazy: async () => ({ Component: (await page()).TeamCalendarPage }) },
        ]),
        requirePermission('LEAVE_VIEW_ALL', [
          { path: 'organisation', handle: { crumb: 'Organisation' }, lazy: async () => ({ Component: (await page()).OrganisationCalendarPage }) },
        ]),
      ],
    },
  ],
  nav: calendarNav,
  shortcuts: calendarShortcuts,
};
