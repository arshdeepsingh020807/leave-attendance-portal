import { useQuery } from '@tanstack/react-query';
import { Check, Lock, Minus } from 'lucide-react';
import { Link } from 'react-router';
import { usePermission } from '@/auth/AuthProvider';
import { Card, PageHeader, Skeleton } from '@/components/ui/Card';
import { Alert, ErrorState } from '@/components/ui/EmptyState';
import { api } from '@/lib/api';
import { queryKeys } from '@/lib/query';

interface PermissionView {
  code: string;
  description: string;
}

interface RolesResponse {
  roles: { code: string; name: string; description: string; permissions: PermissionView[]; userCount: number }[];
  permissions: PermissionView[];
}

const people = new Intl.PluralRules('en-IN');

export function RolesPage() {
  const canManageUsers = usePermission('USER_MANAGE');
  const roles = useQuery({ queryKey: queryKeys.roles, queryFn: ({ signal }) => api.get<RolesResponse>('/api/roles', undefined, signal) });

  return (
    <>
      <PageHeader title="Roles & permissions" description="What each role can do, and how many active people hold it." />
      <Alert tone="info" className="mb-6">
        <span className="flex items-start gap-2">
          <Lock aria-hidden="true" className="mt-0.5 size-4 shrink-0" />
          <span>
            Roles are fixed by design. Editing the permission matrix is not offered because it would let an administrator grant
            themselves, or anyone, access the organisation never approved.{' '}
            {canManageUsers && (
              <>
                To change what someone can do, assign roles in{' '}
                <Link to="/admin/users" className="font-medium underline">
                  Users &amp; access
                </Link>
                .
              </>
            )}
          </span>
        </span>
      </Alert>
      {roles.isPending ? (
        <div className="flex flex-col gap-4" aria-busy="true">
          <div className="grid gap-3 sm:grid-cols-2 lg:grid-cols-4">
            {Array.from({ length: 4 }, (_, index) => (
              <Skeleton key={index} className="h-28" />
            ))}
          </div>
          <Skeleton className="h-96" />
        </div>
      ) : roles.isError ? (
        <Card>
          <ErrorState message={roles.error.message} onRetry={() => void roles.refetch()} />
        </Card>
      ) : (
        <div className="flex flex-col gap-6">
          <ul className="grid gap-3 sm:grid-cols-2 lg:grid-cols-4">
            {roles.data.roles.map((role) => (
              <li key={role.code} className="flex flex-col rounded-lg border border-border bg-surface p-4 shadow-1">
                <div className="flex items-baseline justify-between gap-2">
                  <h2 className="text-md font-semibold text-text">{role.name}</h2>
                  <span className="text-sm text-text-muted tabular-nums">
                    {role.userCount} {people.select(role.userCount) === 'one' ? 'person' : 'people'}
                  </span>
                </div>
                <p className="mt-1 flex-1 text-sm text-text-muted">{role.description}</p>
                <p className="mt-3 text-xs font-medium text-text-subtle">
                  {role.permissions.length} {role.permissions.length === 1 ? 'permission' : 'permissions'}
                </p>
              </li>
            ))}
          </ul>
          <Card title="Permission matrix" description="A person holds every permission of each of their roles." flush>
            <div role="region" aria-label="Permission matrix" tabIndex={0} className="relative overflow-x-auto">
              <table className="w-full border-collapse text-base">
                <caption className="sr-only">Permissions granted by each role</caption>
                <thead>
                  <tr className="border-b border-border bg-subtle text-sm text-text-muted">
                    <th scope="col" className="sticky left-0 z-10 h-10 min-w-44 bg-subtle sm:min-w-64 px-5 text-left font-medium">
                      Permission
                    </th>
                    {roles.data.roles.map((role) => (
                      <th key={role.code} scope="col" className="h-10 min-w-24 px-3 text-center font-medium">
                        {role.name}
                      </th>
                    ))}
                  </tr>
                </thead>
                <tbody>
                  {roles.data.permissions.map((permission) => (
                    <tr key={permission.code} className="border-b border-border last:border-0 hover:bg-subtle">
                      <th scope="row" className="sticky left-0 z-10 bg-surface px-5 py-2.5 text-left font-normal">
                        <span className="block text-base text-text">{permission.description}</span>
                        <code className="font-mono text-xs text-text-subtle">{permission.code}</code>
                      </th>
                      {roles.data.roles.map((role) => {
                        const granted = role.permissions.some((item) => item.code === permission.code);
                        return (
                          <td key={role.code} className="px-3 text-center">
                            {granted ? (
                              <span className="inline-flex size-6 items-center justify-center rounded-full bg-success-soft text-success-text">
                                <Check aria-hidden="true" className="size-3.5" strokeWidth={3} />
                                <span className="sr-only">Granted</span>
                              </span>
                            ) : (
                              <span className="inline-flex size-6 items-center justify-center text-text-subtle">
                                <Minus aria-hidden="true" className="size-3.5" />
                                <span className="sr-only">Not granted</span>
                              </span>
                            )}
                          </td>
                        );
                      })}
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          </Card>
        </div>
      )}
    </>
  );
}
