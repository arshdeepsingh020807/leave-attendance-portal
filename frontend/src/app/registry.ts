import { accountFeature } from '@/features/account/routes';
import { dashboardFeature } from '@/features/dashboard/routes';
import { notificationsFeature } from '@/features/notifications/routes';
import { reportsFeature } from '@/features/reports/routes';
import type { Feature } from './types';

/**
 * Every signed-in feature. To add one: create src/features/<name>/routes.tsx (exporting a Feature) and nav.ts,
 * then import it here and add it to this list.
 */
export const features: readonly Feature[] = [dashboardFeature, notificationsFeature, reportsFeature, accountFeature];
