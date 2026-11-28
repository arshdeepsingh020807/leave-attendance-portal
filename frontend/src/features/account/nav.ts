import { KeyRound, Palette, UserRound } from 'lucide-react';
import type { Shortcut } from '@/app/types';

/** Account pages live in the profile menu, so they are palette shortcuts rather than sidebar entries. */
export const accountShortcuts: Shortcut[] = [
  { label: 'My profile', to: '/account', icon: UserRound, keywords: ['account', 'personal details', 'phone'] },
  { label: 'Change password', to: '/account/password', icon: KeyRound, keywords: ['security'] },
  { label: 'Appearance', to: '/account/appearance', icon: Palette, keywords: ['theme', 'dark mode'] },
];
