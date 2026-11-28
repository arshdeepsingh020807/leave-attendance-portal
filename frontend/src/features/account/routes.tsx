import type { Feature } from '@/app/types';
import { accountShortcuts } from './nav';

export const accountFeature: Feature = {
  id: 'account',
  routes: [
    {
      path: 'account',
      handle: { crumb: 'Account settings' },
      lazy: async () => ({ Component: (await import('./AccountLayout')).AccountLayout }),
      children: [
        { index: true, handle: { crumb: 'Profile' }, lazy: async () => ({ Component: (await import('./ProfilePage')).ProfilePage }) },
        { path: 'password', handle: { crumb: 'Password' }, lazy: async () => ({ Component: (await import('./PasswordPage')).PasswordPage }) },
        { path: 'appearance', handle: { crumb: 'Appearance' }, lazy: async () => ({ Component: (await import('./AppearancePage')).AppearancePage }) },
      ],
    },
  ],
  shortcuts: accountShortcuts,
};
