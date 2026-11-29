import { requirePermission } from '@/app/guards';
import type { Feature } from '@/app/types';
import { attendanceNav, attendanceShortcuts } from './nav';

export const attendanceFeature: Feature = {
  id: 'attendance',
  routes: [
    requirePermission('SELF_SERVICE', [
      {
        path: 'attendance',
        handle: { crumb: 'My attendance' },
        lazy: async () => ({ Component: (await import('./MyAttendancePage')).MyAttendancePage }),
      },
      {
        path: 'attendance/corrections',
        handle: { crumb: 'Attendance corrections' },
        lazy: async () => ({ Component: (await import('./CorrectionsPage')).CorrectionsPage }),
      },
    ]),
    requirePermission(['TEAM_VIEW', 'ATTENDANCE_MANAGE'], [
      {
        path: 'attendance/team',
        handle: { crumb: 'Team attendance' },
        lazy: async () => ({ Component: (await import('./TeamAttendancePage')).TeamAttendancePage }),
      },
    ]),
    requirePermission('ATTENDANCE_MANAGE', [
      {
        path: 'attendance/records',
        handle: { crumb: 'Attendance register' },
        lazy: async () => ({ Component: (await import('./RecordsPage')).RecordsPage }),
      },
    ]),
  ],
  nav: attendanceNav,
  shortcuts: attendanceShortcuts,
};
