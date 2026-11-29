import { useState } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { CircleCheck, UserPlus } from 'lucide-react';
import { Link, useNavigate, useParams } from 'react-router';
import { recordPaths } from '@/app/navigation';
import { usePermission } from '@/auth/AuthProvider';
import { Button } from '@/components/ui/Button';
import { Card, PageHeader, Skeleton } from '@/components/ui/Card';
import { ErrorState } from '@/components/ui/EmptyState';
import { useToast } from '@/components/ui/Toast';
import { api } from '@/lib/api';
import { queryKeys } from '@/lib/query';
import { useEmployee, type CreatedEmployee, type EmployeeView } from './api';
import { EmployeeForm, toRequest } from './EmployeeForm';
import { OneTimeLink } from './OneTimeLink';

function useInvalidatePeople() {
  const queryClient = useQueryClient();
  return () =>
    Promise.all(
      [queryKeys.employees.all, queryKeys.lookups, queryKeys.departments].map((queryKey) => queryClient.invalidateQueries({ queryKey })),
    );
}

function SetupPanel({ created, onAnother }: { created: CreatedEmployee; onAnother: () => void }) {
  const { employee } = created;
  return (
    <Card>
      <div className="flex flex-col gap-5">
        <div className="flex items-start gap-3">
          <span className="flex size-9 shrink-0 items-center justify-center rounded-full bg-success-soft text-success-text">
            <CircleCheck aria-hidden="true" className="size-5" />
          </span>
          <div>
            <h2 className="text-md font-semibold text-text">{employee.name} has been added</h2>
            <p className="mt-0.5 text-base text-text-muted">
              Their account has no password yet. They choose one with the setup link below, then sign in with {employee.email}.
            </p>
          </div>
        </div>
        <OneTimeLink label="Account setup link" url={created.setupUrl} expiresAt={created.setupExpiresAt} recipient={employee.firstName} />
        <div className="flex flex-wrap justify-end gap-2 border-t border-border pt-4">
          <Button variant="secondary" onClick={onAnother}>
            <UserPlus aria-hidden="true" />
            Add another employee
          </Button>
          <Button asChild>
            <Link to={recordPaths.employee(employee.id)}>View profile</Link>
          </Button>
        </div>
      </div>
    </Card>
  );
}

export function NewEmployeePage() {
  const navigate = useNavigate();
  const canAssignRoles = usePermission('ROLE_ASSIGN');
  const invalidate = useInvalidatePeople();
  const [created, setCreated] = useState<CreatedEmployee | null>(null);
  const [formKey, setFormKey] = useState(0);

  return (
    <div className="mx-auto max-w-3xl">
      <PageHeader title="Add employee" description="Creates the employee record and their sign-in account together." />
      {created ? (
        <SetupPanel
          created={created}
          onAnother={() => {
            setCreated(null);
            setFormKey((key) => key + 1);
          }}
        />
      ) : (
        <EmployeeForm
          key={formKey}
          canAssignRoles={canAssignRoles}
          submitLabel="Create employee"
          onCancel={() => void navigate('/employees')}
          onSubmit={async (values) => {
            const result = await api.post<CreatedEmployee>('/api/employees', {
              ...toRequest(values),
              roles: canAssignRoles ? ['EMPLOYEE', ...values.roles] : undefined,
            });
            await invalidate();
            setCreated(result);
          }}
        />
      )}
    </div>
  );
}

export function EditEmployeePage() {
  const id = Number(useParams().employeeId);
  const navigate = useNavigate();
  const toast = useToast();
  const queryClient = useQueryClient();
  const invalidate = useInvalidatePeople();
  const employee = useEmployee(id);

  if (employee.isPending) return <Skeleton className="mx-auto h-[36rem] max-w-3xl" />;
  if (employee.isError) {
    return (
      <Card className="mx-auto max-w-3xl">
        <ErrorState message={employee.error.message} onRetry={() => void employee.refetch()} />
      </Card>
    );
  }
  const current = employee.data;
  return (
    <div className="mx-auto max-w-3xl">
      <PageHeader title={`Edit ${current.name}`} description="Changes are audited. A new manager takes over pending leave approvals." />
      <EmployeeForm
        key={current.version}
        employee={current}
        submitLabel="Save changes"
        onCancel={() => void navigate(recordPaths.employee(id))}
        onStale={() => void employee.refetch()}
        onSubmit={async (values) => {
          const updated = await api.put<EmployeeView>(`/api/employees/${id}`, { ...toRequest(values), version: current.version });
          queryClient.setQueryData(queryKeys.employees.detail(id), updated);
          await invalidate();
          toast.success('Employee updated', `${updated.name}'s record was saved.`);
          void navigate(recordPaths.employee(id));
        }}
      />
    </div>
  );
}
