import { useQuery } from '@tanstack/react-query';
import { api } from '@/lib/api';
import { queryKeys } from '@/lib/query';
import type { AuthConfig } from './types';

/** Public organisation settings: the name shown at sign-in and whether email password reset is available. */
export function useAuthConfig() {
  return useQuery({
    queryKey: queryKeys.authConfig,
    queryFn: () => api.get<AuthConfig>('/api/auth/config'),
    staleTime: 10 * 60_000,
  });
}
