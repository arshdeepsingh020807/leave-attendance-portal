import type { ReactNode } from 'react';
import { Navigate, Outlet, useLocation, type RouteObject } from 'react-router';
import { useAuth } from '@/auth/AuthProvider';
import { hasPermission, type PermissionRequirement } from '@/auth/types';
import { ErrorState } from '@/components/ui/EmptyState';
import { FullPageLoader, UnauthorizedPage } from './pages';

const PASSWORD_CHANGE_PATH = '/account/password';

/** Signed-in area: sends visitors to sign-in (keeping the target) and forces a required password change. */
export function RequireAuth({ children }: { children: ReactNode }) {
  const { user, isLoading, error, retry } = useAuth();
  const { pathname, search } = useLocation();

  if (isLoading) return <FullPageLoader />;
  if (error && !user) {
    return (
      <div className="flex min-h-dvh items-center justify-center">
        <ErrorState title="LeaveDesk could not start" message={error.message} onRetry={retry} />
      </div>
    );
  }
  if (!user) return <Navigate to={`/login?next=${encodeURIComponent(pathname + search)}`} replace />;
  if (user.mustChangePassword && pathname !== PASSWORD_CHANGE_PATH) {
    return <Navigate to={PASSWORD_CHANGE_PATH} replace />;
  }
  return children;
}

function PermissionGate({ permission }: { permission: PermissionRequirement }) {
  const { user } = useAuth();
  return hasPermission(user, permission) ? <Outlet /> : <UnauthorizedPage />;
}

/**
 * Wraps routes that need a permission. Users without it see the Unauthorized page; the server enforces the same
 * rule on every API call.
 */
export function requirePermission(permission: PermissionRequirement, children: RouteObject[]): RouteObject {
  return { element: <PermissionGate permission={permission} />, children };
}
