import type { ReactNode } from 'react';
import { render } from '@testing-library/react';
import { http, HttpResponse } from 'msw';
import { createMemoryRouter, type RouteObject } from 'react-router';
import { RouterProvider } from 'react-router/dom';
import { Providers } from '@/app/Providers';
import { routes } from '@/app/router';
import type { MeResponse, Permission, Role } from '@/auth/types';
import { createQueryClient } from '@/lib/query';
import { server } from './server';

/** Mirrors the role_permission seed in V2__reference_data.sql. */
const ROLE_PERMISSIONS: Record<Role, Permission[]> = {
  EMPLOYEE: ['SELF_SERVICE'],
  MANAGER: ['TEAM_VIEW', 'LEAVE_APPROVE_MANAGER', 'REPORT_TEAM'],
  HR: [
    'EMPLOYEE_VIEW_ALL',
    'EMPLOYEE_MANAGE',
    'LEAVE_VIEW_ALL',
    'LEAVE_APPROVE_HR',
    'ATTENDANCE_MANAGE',
    'POLICY_MANAGE',
    'BALANCE_ADJUST',
    'HOLIDAY_MANAGE',
    'REPORT_ORG',
    'AUDIT_VIEW',
  ],
  ADMIN: [
    'EMPLOYEE_VIEW_ALL',
    'EMPLOYEE_MANAGE',
    'REPORT_ORG',
    'AUDIT_VIEW',
    'AUDIT_VIEW_ALL',
    'USER_MANAGE',
    'ROLE_ASSIGN',
    'DEPARTMENT_MANAGE',
    'SETTINGS_MANAGE',
  ],
};

/** A signed-in user; every role also holds EMPLOYEE, as in the seed data. */
export function makeUser(role: Role = 'EMPLOYEE', overrides: Partial<MeResponse> = {}): MeResponse {
  const roles: Role[] = role === 'EMPLOYEE' ? ['EMPLOYEE'] : ['EMPLOYEE', role];
  return {
    userId: 7,
    employeeId: 11,
    email: 'priya.sharma@acme.test',
    displayName: 'Priya Sharma',
    designation: 'Senior Analyst',
    department: 'Finance',
    roles,
    permissions: [...new Set(roles.flatMap((r) => ROLE_PERMISSIONS[r]))],
    mustChangePassword: false,
    timezone: 'Asia/Kolkata',
    serverTime: new Date().toISOString(),
    ...overrides,
  };
}

export function signInAs(user: MeResponse) {
  server.use(http.get('/api/auth/me', () => HttpResponse.json(user)));
}

function mount(routeObjects: RouteObject[], path: string) {
  const router = createMemoryRouter(routeObjects, { initialEntries: [path] });
  const result = render(
    <Providers client={createQueryClient()}>
      <RouterProvider router={router} />
    </Providers>,
  );
  return { ...result, router };
}

/** Renders the real route tree at `path`. */
export function renderApp(path: string, user?: MeResponse) {
  if (user) signInAs(user);
  return mount(routes, path);
}

/** Renders a component with the app providers and a router, for components that use links or toasts. */
export function renderUi(ui: ReactNode, path = '/') {
  return mount([{ path: '*', element: ui }], path);
}
