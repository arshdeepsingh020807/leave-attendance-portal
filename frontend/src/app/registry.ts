import { accountFeature } from '@/features/account/routes';
import { adminFeature } from '@/features/admin/routes';
import { approvalsFeature } from '@/features/approvals/routes';
import { attendanceFeature } from '@/features/attendance/routes';
import { calendarFeature } from '@/features/calendar/routes';
import { dashboardFeature } from '@/features/dashboard/routes';
import { holidaysFeature } from '@/features/holidays/routes';
import { leaveFeature } from '@/features/leave/routes';
import { leaveAdminFeature } from '@/features/leave-admin/routes';
import { notificationsFeature } from '@/features/notifications/routes';
import { peopleFeature } from '@/features/people/routes';
import { reportsFeature } from '@/features/reports/routes';
import type { Feature } from './types';

/**
 * Every signed-in feature. To add one: create src/features/<name>/routes.tsx (exporting a Feature) and nav.ts,
 * then import it here and add it to this list.
 */
export const features: readonly Feature[] = [
  dashboardFeature,
  leaveFeature,
  calendarFeature,
  holidaysFeature,
  approvalsFeature,
  leaveAdminFeature,
  attendanceFeature,
  peopleFeature,
  reportsFeature,
  adminFeature,
  notificationsFeature,
  accountFeature,
];
