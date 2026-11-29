import { useState } from 'react';
import { useQuery } from '@tanstack/react-query';
import { FileStack, Pencil, Plus, Users } from 'lucide-react';
import { Badge } from '@/components/ui/Badge';
import { Button } from '@/components/ui/Button';
import { Card, PageHeader, Skeleton } from '@/components/ui/Card';
import { DataTable, type Column } from '@/components/ui/DataTable';
import { EmptyState, ErrorState } from '@/components/ui/EmptyState';
import { Tabs, TabsContent, TabsList, TabsTrigger } from '@/components/ui/Tabs';
import { api } from '@/lib/api';
import { queryKeys } from '@/lib/query';
import { useLeaveTypes, type LeaveType } from '@/features/leave/api';
import { formatNumber, formatRange, todayIso, TypeDot } from '@/features/leave/display';
import { LeaveTypeDialog } from './LeaveTypeDialog';
import { ACCRUAL_LABELS, PolicyDialog, RuleDialog, type Policy, type PolicyRule } from './PolicyDialogs';

const yesNo = (value: boolean) => (value ? 'Yes' : 'No');

function TypesTab() {
  const types = useLeaveTypes(true);
  const [editing, setEditing] = useState<LeaveType | null>(null);
  const [open, setOpen] = useState(false);
  const show = (type: LeaveType | null) => {
    setEditing(type);
    setOpen(true);
  };
  const columns: Column<LeaveType>[] = [
    {
      id: 'name',
      header: 'Leave type',
      cell: (row) => (
        <span className="flex min-w-44 items-center gap-2.5">
          <TypeDot color={row.color} />
          <span>
            <span className="block font-medium">{row.name}</span>
            <span className="block font-mono text-xs text-text-muted">{row.code}</span>
          </span>
        </span>
      ),
    },
    { id: 'paid', header: 'Paid', cell: (row) => yesNo(row.paid) },
    { id: 'balance', header: 'Needs balance', cell: (row) => yesNo(row.requiresBalance) },
    { id: 'half', header: 'Half days', cell: (row) => yesNo(row.allowHalfDay) },
    { id: 'backdate', header: 'Back-dating', className: 'whitespace-nowrap', cell: (row) => (row.maxBackdateDays === 0 ? 'Not allowed' : `Up to ${row.maxBackdateDays} days`) },
    { id: 'max', header: 'Maximum length', className: 'whitespace-nowrap', cell: (row) => (row.maxConsecutiveDays === null ? 'No limit' : `${row.maxConsecutiveDays} days`) },
    {
      id: 'status',
      header: 'Status',
      cell: (row) => (
        <span className="flex flex-wrap gap-1.5">
          <Badge tone={row.active ? 'success' : 'neutral'}>{row.active ? 'Active' : 'Inactive'}</Badge>
          {row.compOff && <Badge tone="info">Comp-off</Badge>}
        </span>
      ),
    },
    {
      id: 'edit',
      header: 'Actions',
      align: 'right',
      className: '[&>span]:sr-only',
      cell: (row) => (
        <Button variant="ghost" size="sm" onClick={() => show(row)} aria-label={`Edit ${row.name}`}>
          <Pencil aria-hidden="true" />
          Edit
        </Button>
      ),
    },
  ];
  const nextSort = Math.max(0, ...(types.data ?? []).map((type) => type.sortOrder)) + 1;
  return (
    <>
      <div className="mb-3 flex flex-wrap items-center justify-between gap-3">
        <p className="text-base text-text-muted">What employees can apply for, and the rules each request is checked against.</p>
        <Button onClick={() => show(null)}>
          <Plus aria-hidden="true" />
          New leave type
        </Button>
      </div>
      <DataTable
        caption="Leave types"
        columns={columns}
        rows={types.data}
        rowKey={(row) => row.id}
        loading={types.isFetching}
        error={types.error}
        onRetry={() => void types.refetch()}
        empty={{ title: 'No leave types yet', description: 'Create the first leave type to let employees apply.' }}
      />
      <LeaveTypeDialog key={editing ? `${editing.id}-${editing.version}` : 'new'} type={editing} open={open} nextSort={nextSort} onOpenChange={setOpen} />
    </>
  );
}

function RulesTable({ rules }: { rules: PolicyRule[] }) {
  const today = todayIso();
  if (rules.length === 0) return <p className="px-5 py-6 text-base text-text-muted">No rules yet. Add a rule version for each leave type this policy grants.</p>;
  return (
    <div role="region" aria-label="Rules" tabIndex={0} className="relative overflow-x-auto">
      <table className="w-full min-w-[40rem] table-fixed text-base">
        <colgroup>
          <col className="w-[24%]" />
          <col className="w-[15%]" />
          <col className="w-[25%]" />
          <col className="w-[18%]" />
          <col className="w-[18%]" />
        </colgroup>
        <thead>
          <tr className="border-y border-border bg-subtle text-left text-sm text-text-muted">
            <th scope="col" className="h-9 px-5 font-medium">Leave type</th>
            <th scope="col" className="h-9 px-4 text-right font-medium">Annual quota</th>
            <th scope="col" className="h-9 px-4 font-medium">Accrual</th>
            <th scope="col" className="h-9 px-4 text-right font-medium">Carry-forward cap</th>
            <th scope="col" className="h-9 px-5 font-medium">Effective from</th>
          </tr>
        </thead>
        <tbody>
          {rules.map((rule) => (
            <tr key={rule.id} className="border-b border-border last:border-0">
              <td className="h-11 truncate px-5 font-medium text-text">{rule.leaveTypeName}</td>
              <td className="px-4 text-right tabular-nums">{formatNumber(rule.annualQuota)} days</td>
              <td className="px-4 whitespace-nowrap text-text-muted">{ACCRUAL_LABELS[rule.accrual]}</td>
              <td className="px-4 text-right tabular-nums">{formatNumber(rule.carryForwardCap)} days</td>
              <td className="px-5 whitespace-nowrap">
                {formatRange(rule.effectiveFrom, rule.effectiveFrom)}
                {rule.effectiveFrom > today && (
                  <Badge tone="warning" className="ml-2">
                    Scheduled
                  </Badge>
                )}
              </td>
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  );
}

function PoliciesTab() {
  const policies = useQuery({ queryKey: queryKeys.leave.policies, queryFn: () => api.get<Policy[]>('/api/leave-policies') });
  const types = useLeaveTypes();
  const [editing, setEditing] = useState<Policy | null>(null);
  const [policyOpen, setPolicyOpen] = useState(false);
  const [ruleFor, setRuleFor] = useState<Policy | null>(null);
  const showPolicy = (policy: Policy | null) => {
    setEditing(policy);
    setPolicyOpen(true);
  };

  let body;
  if (policies.isPending) body = <Skeleton className="h-72" />;
  else if (policies.isError) {
    body = (
      <Card>
        <ErrorState message={policies.error.message} onRetry={() => void policies.refetch()} />
      </Card>
    );
  } else if (policies.data.length === 0) {
    body = (
      <Card>
        <EmptyState icon={FileStack} title="No leave policies yet" description="A policy sets how many days of each leave type employees get." />
      </Card>
    );
  } else {
    body = (
      <div className="flex flex-col gap-4">
        {policies.data.map((policy) => (
          <Card
            key={policy.id}
            flush
            title={
              <span className="flex flex-wrap items-center gap-2">
                {policy.name}
                {policy.isDefault && <Badge tone="accent">Default</Badge>}
                {!policy.active && <Badge>Inactive</Badge>}
              </span>
            }
            description={
              <span className="flex flex-wrap items-center gap-x-3 gap-y-1">
                <span className="inline-flex items-center gap-1">
                  <Users aria-hidden="true" className="size-3.5" />
                  {policy.employeeCount === 1 ? '1 active employee' : `${policy.employeeCount} active employees`}
                </span>
                {policy.description && <span>{policy.description}</span>}
              </span>
            }
            actions={
              <>
                <Button variant="ghost" size="sm" onClick={() => showPolicy(policy)} aria-label={`Edit ${policy.name}`}>
                  <Pencil aria-hidden="true" />
                  Edit
                </Button>
                <Button variant="secondary" size="sm" onClick={() => setRuleFor(policy)}>
                  <Plus aria-hidden="true" />
                  Add rule version
                </Button>
              </>
            }
          >
            <RulesTable rules={policy.rules} />
          </Card>
        ))}
      </div>
    );
  }

  return (
    <>
      <div className="mb-3 flex flex-wrap items-center justify-between gap-3">
        <p className="text-base text-text-muted">Rules in force today and any scheduled to start later. Past versions stay on record.</p>
        <Button onClick={() => showPolicy(null)}>
          <Plus aria-hidden="true" />
          New policy
        </Button>
      </div>
      {body}
      <PolicyDialog key={editing ? `${editing.id}-${editing.version}` : 'new'} policy={editing} open={policyOpen} onOpenChange={setPolicyOpen} />
      {ruleFor && (
        <RuleDialog key={ruleFor.id} policy={ruleFor} types={types.data ?? []} open onOpenChange={(open) => !open && setRuleFor(null)} />
      )}
    </>
  );
}

export function PoliciesPage() {
  const [tab, setTab] = useState('types');
  return (
    <>
      <PageHeader title="Leave policies" description="Leave types and the policies that grant them." />
      <Tabs value={tab} onValueChange={setTab}>
        <TabsList aria-label="Leave configuration" className="mb-1">
          <TabsTrigger value="types">Leave types</TabsTrigger>
          <TabsTrigger value="policies">Policies</TabsTrigger>
        </TabsList>
        <TabsContent value="types">
          <TypesTab />
        </TabsContent>
        <TabsContent value="policies">
          <PoliciesTab />
        </TabsContent>
      </Tabs>
    </>
  );
}
