import { ChevronRight } from 'lucide-react';
import { Link, useMatches } from 'react-router';
import { cn } from '@/lib/utils';
import type { RouteHandle } from '../types';

export interface Crumb {
  label: string;
  to: string;
}

/** Breadcrumb trail from the `crumb` handles of the matched routes. */
export function useCrumbs(): Crumb[] {
  return useMatches().flatMap((match) => {
    const label = (match.handle as RouteHandle | undefined)?.crumb;
    return label ? [{ label, to: match.pathname }] : [];
  });
}

export function Breadcrumbs({ crumbs }: { crumbs: readonly Crumb[] }) {
  return (
    <nav aria-label="Breadcrumb" className="min-w-0">
      <ol className="flex items-center gap-1.5 text-base">
        {crumbs.map((crumb, index) => {
          const last = index === crumbs.length - 1;
          return (
            <li key={index} className={cn('flex min-w-0 items-center gap-1.5', !last && 'hidden sm:flex')}>
              {last ? (
                <span aria-current="page" className="truncate font-medium text-text">
                  {crumb.label}
                </span>
              ) : (
                <>
                  <Link to={crumb.to} className="truncate text-text-muted hover:text-text">
                    {crumb.label}
                  </Link>
                  <ChevronRight aria-hidden="true" className="size-3.5 shrink-0 text-text-subtle" />
                </>
              )}
            </li>
          );
        })}
      </ol>
    </nav>
  );
}
