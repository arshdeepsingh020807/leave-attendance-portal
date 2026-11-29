import { useQuery, useQueryClient } from '@tanstack/react-query';
import { createContext, use, useCallback, useEffect, useMemo, useRef, type ReactNode } from 'react';
import { useLocation, useNavigate } from 'react-router';
import { api, ApiError, onSessionExpired, refreshCsrf } from '@/lib/api';
import { queryKeys } from '@/lib/query';
import { setOrgClock } from '@/lib/time';
import { hasPermission, type MeResponse, type PermissionRequirement } from './types';

interface AuthContextValue {
  user: MeResponse | null;
  isLoading: boolean;
  error: Error | null;
  retry: () => void;
  signIn: (email: string, password: string) => Promise<MeResponse>;
  signOut: () => Promise<void>;
}

const AuthContext = createContext<AuthContextValue | null>(null);

function synchronise(user: MeResponse): MeResponse {
  setOrgClock(user.timezone, user.serverTime);
  return user;
}

async function fetchMe(): Promise<MeResponse | null> {
  try {
    return synchronise(await api.get<MeResponse>('/api/auth/me'));
  } catch (error) {
    if (error instanceof ApiError && error.status === 401) return null;
    throw error;
  }
}

export function AuthProvider({ children }: { children: ReactNode }) {
  const queryClient = useQueryClient();
  const navigate = useNavigate();
  const location = useLocation();
  const locationRef = useRef(location);
  useEffect(() => {
    locationRef.current = location;
  });

  const me = useQuery({ queryKey: queryKeys.me, queryFn: fetchMe, staleTime: Infinity });

  const resetSession = useCallback(() => {
    queryClient.clear();
    queryClient.setQueryData(queryKeys.me, null);
  }, [queryClient]);

  useEffect(
    () =>
      onSessionExpired(() => {
        const { pathname, search } = locationRef.current;
        if (pathname === '/login') return;
        resetSession();
        void navigate(`/login?expired=1&next=${encodeURIComponent(pathname + search)}`, { replace: true });
      }),
    [navigate, resetSession],
  );

  const signIn = useCallback(
    async (email: string, password: string) => {
      await refreshCsrf();
      const user = synchronise(await api.post<MeResponse>('/api/auth/login', { email, password }));
      // The server rotates the CSRF token at sign-in.
      await refreshCsrf();
      queryClient.setQueryData(queryKeys.me, user);
      return user;
    },
    [queryClient],
  );

  const signOut = useCallback(async () => {
    // The local session is cleared even when the server cannot be reached; sign-in fetches a new token anyway.
    await api
      .post('/api/auth/logout')
      .then(refreshCsrf)
      .catch(() => undefined);
    resetSession();
    void navigate('/login', { replace: true });
  }, [navigate, resetSession]);

  const { data, isPending, error, refetch } = me;
  const value = useMemo<AuthContextValue>(
    () => ({
      user: data ?? null,
      isLoading: isPending,
      error,
      retry: () => void refetch(),
      signIn,
      signOut,
    }),
    [data, isPending, error, refetch, signIn, signOut],
  );
  return <AuthContext value={value}>{children}</AuthContext>;
}

export function useAuth(): AuthContextValue {
  const value = use(AuthContext);
  if (!value) throw new Error('useAuth must be used inside AuthProvider');
  return value;
}

/** The signed-in user; only call below RequireAuth. */
export function useCurrentUser(): MeResponse {
  const { user } = useAuth();
  if (!user) throw new Error('useCurrentUser must be used below RequireAuth');
  return user;
}

export function usePermission(required: PermissionRequirement): boolean {
  return hasPermission(useAuth().user, required);
}
