import { QueryClient } from '@tanstack/react-query';
import { ApiError } from './api';

/** Client errors (4xx) are final; network failures and 5xx get one more attempt. */
function shouldRetry(failureCount: number, error: unknown): boolean {
  if (error instanceof ApiError && error.status >= 400 && error.status < 500) return false;
  return failureCount < 1;
}

export function createQueryClient(): QueryClient {
  return new QueryClient({
    defaultOptions: {
      queries: { retry: shouldRetry, staleTime: 30_000, gcTime: 5 * 60_000 },
      mutations: { retry: false },
    },
  });
}

export interface NotificationListParams {
  page: number;
  size: number;
  unreadOnly?: boolean;
}

/** Every query key in the app comes from here, so invalidation stays consistent. */
export const queryKeys = {
  me: ['auth', 'me'] as const,
  authConfig: ['auth', 'config'] as const,
  profile: ['me', 'profile'] as const,
  search: (term: string) => ['search', term] as const,
  notifications: {
    all: ['notifications'] as const,
    unreadCount: ['notifications', 'unread-count'] as const,
    list: (params: NotificationListParams) => ['notifications', 'list', params] as const,
  },
  lookups: ['lookups'] as const,
  /** Requests, balances, quotes, approvals, policies and comp-off: one prefix, invalidated together after changes. */
  leave: {
    all: ['leave'] as const,
    types: (includeInactive: boolean) => ['leave', 'types', includeInactive] as const,
    balances: (employeeId: number, year: number) => ['leave', 'balances', employeeId, year] as const,
    ledger: (balanceId: number) => ['leave', 'ledger', balanceId] as const,
    requests: (params: object) => ['leave', 'requests', params] as const,
    request: (id: number) => ['leave', 'request', id] as const,
    quote: (body: object) => ['leave', 'quote', body] as const,
    queue: ['leave', 'approvals'] as const,
    policies: ['leave', 'policies'] as const,
    compOff: (list: 'mine' | 'queue', params: object) => ['leave', 'comp-off', list, params] as const,
  },
  calendar: {
    all: ['calendar'] as const,
    month: (params: object) => ['calendar', params] as const,
  },
  holidays: {
    all: ['holidays'] as const,
    year: (year: number) => ['holidays', year] as const,
  },
  attendance: {
    all: ['attendance'] as const,
    today: ['attendance', 'today'] as const,
    myMonth: (month: string | undefined) => ['attendance', 'me', month ?? 'current'] as const,
    employeeMonth: (employeeId: number, month: string | undefined) =>
      ['attendance', 'employee', employeeId, month ?? 'current'] as const,
    team: (params: KeyParams) => ['attendance', 'team', params] as const,
    register: (params: KeyParams) => ['attendance', 'register', params] as const,
  },
  corrections: {
    all: ['corrections'] as const,
    mine: (params: KeyParams) => ['corrections', 'mine', params] as const,
    queue: (params: KeyParams) => ['corrections', 'queue', params] as const,
  },
  employees: {
    all: ['employees'] as const,
    list: (params: KeyParams) => ['employees', 'list', params] as const,
    detail: (id: number) => ['employees', 'detail', id] as const,
  },
  leaveBalances: (employeeId: number) => ['leave', 'balance-summary', employeeId] as const,
  departments: ['departments'] as const,
  users: { all: ['users'] as const, list: (params: KeyParams) => ['users', 'list', params] as const },
  roles: ['roles'] as const,
  settings: ['settings'] as const,
  schedules: ['work-schedules'] as const,
  audit: (params: KeyParams) => ['audit', params] as const,
  dashboard: {
    all: ['dashboard'] as const,
    view: (view: 'employee' | 'manager' | 'hr' | 'admin') => ['dashboard', view] as const,
  },
  reports: {
    available: ['reports', 'available'] as const,
    preview: (type: string, params: Record<string, string | number>) => ['reports', 'preview', type, params] as const,
    lookups: ['reports', 'lookups'] as const,
    leaveTypes: ['reports', 'leave-types'] as const,
    employees: (params: Record<string, string | number>) => ['reports', 'employees', params] as const,
  },
};

/** Filter values that become part of a list's query key. */
type KeyParams = Readonly<Record<string, string | number | boolean | undefined>>;
