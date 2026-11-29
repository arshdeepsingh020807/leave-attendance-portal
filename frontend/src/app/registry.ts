import { adminFeature } from '@/features/admin/routes';
import { attendanceFeature } from '@/features/attendance/routes';
import { accountFeature } from '@/features/account/routes';
import { homeFeature } from '@/features/home/routes';
import { notificationsFeature } from '@/features/notifications/routes';
import { peopleFeature } from '@/features/people/routes';
import type { Feature } from './types';

/**
 * Every signed-in feature. To add one: create src/features/<name>/routes.tsx (exporting a Feature) and nav.ts,
 * then import it here and add it to this list.
 */
export const features: readonly Feature[] = [homeFeature, attendanceFeature, peopleFeature, adminFeature, notificationsFeature, accountFeature];
