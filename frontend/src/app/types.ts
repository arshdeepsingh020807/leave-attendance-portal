import type { LucideIcon } from 'lucide-react';
import type { RouteObject } from 'react-router';
import type { PermissionRequirement } from '@/auth/types';

/** Sidebar sections, in display order. */
export const NAV_GROUPS = ['Workspace', 'Team', 'Organisation', 'Administration'] as const;
export type NavGroup = (typeof NAV_GROUPS)[number];

/** A page the command palette can jump to. */
export interface Shortcut {
  label: string;
  to: string;
  icon: LucideIcon;
  permission?: PermissionRequirement;
  /** Extra words the palette matches, for example "leave" for "Time off". */
  keywords?: readonly string[];
}

export interface NavItem extends Shortcut {
  group: NavGroup;
  /** Sort position inside the group; lower comes first. */
  order: number;
  /** Active only on an exact URL match (for "/"). */
  end?: boolean;
}

export interface Feature {
  id: string;
  /** Routes rendered inside the signed-in application shell. */
  routes: RouteObject[];
  /** Sidebar entries; they also appear in the command palette. */
  nav?: readonly NavItem[];
  /** Palette-only shortcuts for pages that are not in the sidebar. */
  shortcuts?: readonly Shortcut[];
}

export interface RouteHandle {
  crumb?: string;
}
