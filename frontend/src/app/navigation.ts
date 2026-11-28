import { hasPermission, type MeResponse } from '@/auth/types';
import { NAV_GROUPS, type Feature, type NavGroup, type NavItem, type Shortcut } from './types';

export interface NavSection {
  group: NavGroup;
  items: NavItem[];
}

/** Sidebar sections the user may see, in group order, each sorted by `order`. Empty groups are left out. */
export function visibleNav(features: readonly Feature[], user: MeResponse): NavSection[] {
  const items = features.flatMap((feature) => feature.nav ?? []).filter((item) => hasPermission(user, item.permission));
  return NAV_GROUPS.map((group) => ({
    group,
    items: items.filter((item) => item.group === group).sort((a, b) => a.order - b.order),
  })).filter((section) => section.items.length > 0);
}

/** Command palette page shortcuts: sidebar entries plus palette-only pages, filtered by permission. */
export function visibleShortcuts(features: readonly Feature[], user: MeResponse): Shortcut[] {
  return [
    ...visibleNav(features, user).flatMap((section) => section.items),
    ...features.flatMap((feature) => feature.shortcuts ?? []).filter((item) => hasPermission(user, item.permission)),
  ];
}

/** Where search results open. Owned by the employee and department features once they exist. */
export const recordPaths = {
  employee: (id: number) => `/employees/${id}`,
  department: (id: number) => `/departments/${id}`,
};
