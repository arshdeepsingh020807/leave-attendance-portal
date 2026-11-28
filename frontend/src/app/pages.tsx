import type { ReactNode } from 'react';
import { FileQuestionMark, LoaderCircle, ShieldX, TriangleExclamationPoint, type LucideIcon } from 'lucide-react';
import { isRouteErrorResponse, Link, useRouteError } from 'react-router';
import { Button } from '@/components/ui/Button';

interface StatusPageProps {
  code: string;
  icon: LucideIcon;
  title: string;
  description: ReactNode;
  actions: ReactNode;
}

function StatusPage({ code, icon: Icon, title, description, actions }: StatusPageProps) {
  return (
    <div className="flex min-h-[60dvh] items-center justify-center px-4 py-16">
      <title>{`${title} · LeaveDesk`}</title>
      <div className="flex max-w-md flex-col items-center text-center">
        <span className="mb-4 flex size-11 items-center justify-center rounded-lg border border-border bg-surface text-text-muted shadow-1">
          <Icon aria-hidden="true" className="size-5" />
        </span>
        <p className="text-sm font-medium text-accent-text">{code}</p>
        <h1 className="mt-1 text-xl font-semibold tracking-tight text-text">{title}</h1>
        <p className="mt-2 text-base text-text-muted">{description}</p>
        <div className="mt-6 flex flex-wrap justify-center gap-2">{actions}</div>
      </div>
    </div>
  );
}

function HomeLink() {
  return (
    <Button asChild>
      <Link to="/">Go to home</Link>
    </Button>
  );
}

export function NotFoundPage() {
  return (
    <StatusPage
      code="Error 404"
      icon={FileQuestionMark}
      title="Page not found"
      description="The page you are looking for does not exist or has moved. Check the address or go back to the home page."
      actions={<HomeLink />}
    />
  );
}

export function UnauthorizedPage() {
  return (
    <StatusPage
      code="Error 403"
      icon={ShieldX}
      title="You do not have access to this page"
      description="Your role does not include permission for this page. If you need access, ask your HR team or an administrator."
      actions={<HomeLink />}
    />
  );
}

export function AppErrorPage() {
  const error = useRouteError();
  if (isRouteErrorResponse(error) && error.status === 404) return <NotFoundPage />;
  // A failed dynamic import usually means a new version was deployed while the tab was open.
  const staleBundle = error instanceof TypeError && /dynamically imported module|import/i.test(error.message);
  return (
    <StatusPage
      code="Application error"
      icon={TriangleExclamationPoint}
      title={staleBundle ? 'A new version is available' : 'Something went wrong'}
      description={
        staleBundle
          ? 'LeaveDesk was updated while this page was open. Reload to continue.'
          : 'An unexpected error stopped this page from loading. Reload the page, and if the problem continues, contact your administrator.'
      }
      actions={
        <>
          <Button onClick={() => window.location.reload()}>Reload page</Button>
          {!staleBundle && (
            <Button variant="secondary" asChild>
              <a href="/">Go to home</a>
            </Button>
          )}
        </>
      }
    />
  );
}

export function FullPageLoader() {
  return (
    <div className="flex min-h-dvh items-center justify-center" role="status">
      <LoaderCircle aria-hidden="true" className="size-6 animate-spin text-text-muted" />
      <span className="sr-only">Loading…</span>
    </div>
  );
}
