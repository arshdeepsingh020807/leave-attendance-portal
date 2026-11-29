import { requirePermission } from '@/app/guards';
import type { Feature } from '@/app/types';
import { adminNav } from './nav';

export const adminFeature: Feature = {
  id: 'admin',
  routes: [
    requirePermission('USER_MANAGE', [
      { path: 'admin/users', handle: { crumb: 'Users & access' }, lazy: async () => ({ Component: (await import('./UsersPage')).UsersPage }) },
    ]),
    requirePermission(['USER_MANAGE', 'ROLE_ASSIGN'], [
      { path: 'admin/roles', handle: { crumb: 'Roles & permissions' }, lazy: async () => ({ Component: (await import('./RolesPage')).RolesPage }) },
    ]),
    requirePermission('SETTINGS_MANAGE', [
      { path: 'admin/settings', handle: { crumb: 'Organisation settings' }, lazy: async () => ({ Component: (await import('./SettingsPage')).SettingsPage }) },
      { path: 'admin/schedules', handle: { crumb: 'Work schedules' }, lazy: async () => ({ Component: (await import('./SchedulesPage')).SchedulesPage }) },
    ]),
    requirePermission(['AUDIT_VIEW', 'AUDIT_VIEW_ALL'], [
      { path: 'admin/audit', handle: { crumb: 'Audit log' }, lazy: async () => ({ Component: (await import('./AuditLogPage')).AuditLogPage }) },
    ]),
  ],
  nav: adminNav,
};
