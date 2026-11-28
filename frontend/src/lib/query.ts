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
};
