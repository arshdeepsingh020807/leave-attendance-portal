import type { ReactNode } from 'react';
import { Logo } from '@/components/Logo';
import { useAuthConfig } from '@/auth/useAuthConfig';

interface AuthLayoutProps {
  title: string;
  description?: ReactNode;
  children: ReactNode;
}

/** Shared frame for the signed-out pages: sign in, forgot password and reset password. */
export function AuthLayout({ title, description, children }: AuthLayoutProps) {
  const config = useAuthConfig();
  const organisation = config.data?.organizationName;
  return (
    <div className="flex min-h-dvh flex-col items-center justify-center px-4 py-10">
      <title>{`${title} · LeaveDesk`}</title>
      <main className="w-full max-w-[25rem]">
        <div className="mb-6 flex items-center gap-3">
          <Logo />
          <div className="min-w-0">
            <p className="text-md font-semibold tracking-tight text-text">LeaveDesk</p>
            <p className="truncate text-sm text-text-muted">{organisation ?? 'Leave and attendance'}</p>
          </div>
        </div>
        <div className="rounded-lg border border-border bg-surface p-6 shadow-1 sm:p-8">
          <h1 className="text-lg font-semibold tracking-tight text-text">{title}</h1>
          {description && <p className="mt-1 text-base text-text-muted">{description}</p>}
          <div className="mt-6">{children}</div>
        </div>
      </main>
    </div>
  );
}
