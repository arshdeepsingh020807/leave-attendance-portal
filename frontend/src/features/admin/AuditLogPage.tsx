import { useId, useState } from 'react';
import { ChevronRight, History, Search, X } from 'lucide-react';
import { usePermission } from '@/auth/AuthProvider';
import { Badge } from '@/components/ui/Badge';
import { Button } from '@/components/ui/Button';
import { PageHeader, Skeleton } from '@/components/ui/Card';
import { EmptyState, ErrorState } from '@/components/ui/EmptyState';
import { Input } from '@/components/ui/Input';
import { Pagination } from '@/components/ui/Pagination';
import { Select } from '@/components/ui/Select';
import { formatDateTime, formatRelative } from '@/lib/format';
import { queryKeys } from '@/lib/query';
import { cn, useDebouncedValue } from '@/lib/utils';
import { usePagedList } from '@/features/attendance/api';
import { DateFilter } from '@/features/attendance/DateFilter';

type Json = string | number | boolean | null | Json[] | { [key: string]: Json };

interface AuditEntry {
  id: number;
  actor: { id: number | null; label: string | null };
  action: string;
  category: Category;
  entityType: string;
  entityId: string | null;
  summary: string;
  before: Json;
  after: Json;
  ipAddress: string | null;
  createdAt: string;
}

const CATEGORIES = {
  AUTH: 'Sign-in',
  USER: 'Users',
  EMPLOYEE: 'Employees',
  ORGANIZATION: 'Organisation',
  LEAVE: 'Leave',
  BALANCE: 'Balances',
  ATTENDANCE: 'Attendance',
  POLICY: 'Policies',
  SETTINGS: 'Settings',
} as const;
type Category = keyof typeof CATEGORIES;
/** What AUDIT_VIEW (HR) may read; the rest needs AUDIT_VIEW_ALL. */
const HR_CATEGORIES: Category[] = ['LEAVE', 'BALANCE', 'ATTENDANCE', 'POLICY', 'EMPLOYEE'];

const ENTITY_TYPES: Record<string, string> = {
  AttendanceCorrection: 'Attendance correction',
  AttendanceRecord: 'Attendance record',
  CompOffRequest: 'Comp-off request',
  DEPARTMENT: 'Department',
  EMPLOYEE: 'Employee',
  Holiday: 'Holiday',
  LeaveBalance: 'Leave balance',
  LeavePolicy: 'Leave policy',
  LeaveRequest: 'Leave request',
  LeaveType: 'Leave type',
  ORG_SETTING: 'Organisation settings',
  USER: 'User',
  WORK_SCHEDULE: 'Work schedule',
};
const ANY = 'any';
const PAGE_SIZE = 25;

/** "correctionWindowDays" → "Correction window days"; "LEAVE_APPROVED" → "Leave approved". */
export function humanise(key: string): string {
  const words = key.includes('_') ? key.toLowerCase().replaceAll('_', ' ') : key.replace(/([a-z0-9])([A-Z])/g, '$1 $2').toLowerCase();
  return words.charAt(0).toUpperCase() + words.slice(1);
}

function display(value: Json | undefined): string {
  if (value === undefined || value === null || value === '') return '—';
  if (typeof value === 'boolean') return value ? 'Yes' : 'No';
  if (Array.isArray(value)) return value.length ? value.map((item) => display(item)).join(', ') : 'None';
  if (typeof value === 'object') return JSON.stringify(value);
  return String(value);
}

const asRecord = (value: Json): Record<string, Json> | null =>
  value && typeof value === 'object' && !Array.isArray(value) ? value : null;

/** A field-by-field comparison of the before and after snapshots; changed fields first. */
export function AuditDiff({ before, after }: { before: Json; after: Json }) {
  const old = asRecord(before);
  const next = asRecord(after);
  if (!old && !next) return <p className="text-sm text-text-muted">No field values were recorded for this event.</p>;
  const keys = [...new Set([...Object.keys(old ?? {}), ...Object.keys(next ?? {})])];
  const rows = keys.map((key) => {
    const from = old?.[key];
    const to = next?.[key];
    return { key, from: display(from), to: display(to), changed: JSON.stringify(from) !== JSON.stringify(to) };
  });
  const ordered = [...rows.filter((row) => row.changed), ...rows.filter((row) => !row.changed)];
  const created = !old;
  const deleted = !next;

  return (
    <div role="region" aria-label="Changes" tabIndex={0} className="relative overflow-x-auto rounded-md border border-border">
      <table className="w-full border-collapse text-sm">
        <thead>
          <tr className="border-b border-border bg-subtle text-left text-text-muted">
            <th scope="col" className="h-8 px-3 font-medium">
              Field
            </th>
            {!created && (
              <th scope="col" className="h-8 px-3 font-medium">
                Before
              </th>
            )}
            {!deleted && (
              <th scope="col" className="h-8 px-3 font-medium">
                {created ? 'Value' : 'After'}
              </th>
            )}
          </tr>
        </thead>
        <tbody>
          {ordered.map((row) => {
            const highlight = row.changed && !created && !deleted;
            return (
              <tr key={row.key} className={cn('border-b border-border last:border-0', !highlight && !created && !deleted && 'text-text-muted')}>
                <th scope="row" className="px-3 py-2 text-left font-medium whitespace-nowrap text-text">
                  {humanise(row.key)}
                  {highlight && <span className="sr-only"> (changed)</span>}
                </th>
                {!created && (
                  <td className={cn('px-3 py-2 break-all', highlight && 'bg-danger-soft text-danger-text line-through decoration-1')}>{row.from}</td>
                )}
                {!deleted && <td className={cn('px-3 py-2 break-all', highlight && 'bg-success-soft font-medium text-success-text')}>{row.to}</td>}
              </tr>
            );
          })}
        </tbody>
      </table>
    </div>
  );
}

function EntryRow({ entry, onActor }: { entry: AuditEntry; onActor: (actor: { id: number; label: string }) => void }) {
  const [open, setOpen] = useState(false);
  const panelId = useId();
  const actorId = entry.actor.id;
  const actorLabel = entry.actor.label ?? 'System';
  // Long email addresses may wrap after the @ on narrow screens instead of overflowing.
  const [mailbox, domain] = actorLabel.split('@');
  const actorText = domain === undefined ? actorLabel : <>{mailbox}@<wbr />{domain}</>;
  return (
    <li className="border-b border-border last:border-0">
      <div className="flex items-start gap-3 px-4 py-3 sm:px-5">
        <button
          type="button"
          aria-expanded={open}
          aria-controls={panelId}
          aria-label={`${open ? 'Hide' : 'Show'} changes for ${entry.summary}`}
          onClick={() => setOpen(!open)}
          className="mt-0.5 inline-flex size-7 shrink-0 items-center justify-center rounded-md text-text-muted hover:bg-hover hover:text-text"
        >
          <ChevronRight aria-hidden="true" className={cn('size-4 transition-transform', open && 'rotate-90')} />
        </button>
        <div className="min-w-0 flex-1">
          <p className="text-base text-text">{entry.summary}</p>
          <p className="mt-1 flex flex-wrap items-center gap-x-2 gap-y-1 text-sm text-text-muted">
            <Badge tone="info">{CATEGORIES[entry.category]}</Badge>
            <span>{humanise(entry.action)}</span>
            {/* Each separator stays with the item after it, so a wrapped line never ends with a dangling dot. */}
            <span className="flex min-w-0 items-center gap-2">
              <span aria-hidden="true">·</span>
              {actorId === null ? (
                <span>{actorText}</span>
              ) : (
                <button
                  type="button"
                  onClick={() => onActor({ id: actorId, label: actorLabel })}
                  title="Show only this person's actions"
                  className="rounded-sm text-left font-medium wrap-break-word text-text hover:underline"
                >
                  {actorText}
                </button>
              )}
            </span>
            <span className="flex items-center gap-2">
              <span aria-hidden="true">·</span>
              <span>
                {ENTITY_TYPES[entry.entityType] ?? humanise(entry.entityType)}
                {entry.entityId && ` #${entry.entityId}`}
              </span>
            </span>
          </p>
        </div>
        <time dateTime={entry.createdAt} title={formatDateTime(entry.createdAt)} className="shrink-0 text-sm whitespace-nowrap text-text-muted">
          {formatRelative(entry.createdAt)}
        </time>
      </div>
      {open && (
        <div id={panelId} className="flex flex-col gap-2 px-4 pb-4 sm:pr-5 sm:pl-15">
          <AuditDiff before={entry.before} after={entry.after} />
          <p className="text-xs text-text-subtle">
            {formatDateTime(entry.createdAt)}
            {entry.ipAddress && ` · from ${entry.ipAddress}`} · Event #{entry.id}
          </p>
        </div>
      )}
    </li>
  );
}

export function AuditLogPage() {
  const seesAll = usePermission('AUDIT_VIEW_ALL');
  const categories = (Object.keys(CATEGORIES) as Category[]).filter((category) => seesAll || HR_CATEGORIES.includes(category));
  const [search, setSearch] = useState('');
  const q = useDebouncedValue(search.trim(), 300);
  const [category, setCategory] = useState(ANY);
  const [entityType, setEntityType] = useState(ANY);
  const [entityId, setEntityId] = useState('');
  const entity = useDebouncedValue(entityId.trim(), 300);
  const [from, setFrom] = useState('');
  const [to, setTo] = useState('');
  const [actor, setActor] = useState<{ id: number; label: string } | null>(null);
  const [page, setPage] = useState(0);
  const params = {
    q: q || undefined,
    category: category === ANY ? undefined : category,
    entityType: entityType === ANY ? undefined : entityType,
    entityId: entityType === ANY ? undefined : entity || undefined,
    actorId: actor?.id,
    from: from || undefined,
    to: to || undefined,
    page,
    size: PAGE_SIZE,
  };
  const list = usePagedList<AuditEntry>(queryKeys.audit(params), '/api/audit-logs', params);
  const reset = <T,>(setter: (value: T) => void) => (value: T) => {
    setter(value);
    setPage(0);
  };
  const filtered = Boolean(q || category !== ANY || entityType !== ANY || actor || from || to);
  const clear = () => {
    setSearch('');
    setCategory(ANY);
    setEntityType(ANY);
    setEntityId('');
    setFrom('');
    setTo('');
    setActor(null);
    setPage(0);
  };

  let body;
  if (list.isPending) {
    body = (
      <div className="flex flex-col gap-3 p-5" aria-busy="true">
        {Array.from({ length: 6 }, (_, index) => (
          <Skeleton key={index} className="h-12" />
        ))}
        <span className="sr-only">Loading…</span>
      </div>
    );
  } else if (list.isError) {
    body = <ErrorState message={list.error.message} onRetry={() => void list.refetch()} />;
  } else if (list.data.items.length === 0) {
    body = filtered ? (
      <EmptyState icon={Search} title="No matching events" description="Try a wider date range or fewer filters." action={<Button variant="secondary" size="sm" onClick={clear}>Clear filters</Button>} />
    ) : (
      <EmptyState icon={History} title="No audit events yet" description="Sensitive changes are recorded here as they happen." />
    );
  } else {
    body = (
      <>
        <ul aria-label="Audit events" aria-busy={list.isFetching || undefined} className={cn(list.isFetching && 'opacity-60 transition-opacity')}>
          {list.data.items.map((entry) => (
            <EntryRow key={entry.id} entry={entry} onActor={reset(setActor)} />
          ))}
        </ul>
        <Pagination {...list.data} onPageChange={setPage} className="border-t border-border px-4 py-2.5" />
      </>
    );
  }

  return (
    <>
      <PageHeader
        title="Audit log"
        description={seesAll ? 'Every sensitive change in the organisation, newest first.' : 'Changes to employees, attendance, leave, balances and policies, newest first.'}
      />
      <div className="overflow-hidden rounded-lg border border-border bg-surface shadow-1">
        <div className="flex flex-col gap-2 border-b border-border p-3">
          <div className="grid gap-2 sm:grid-cols-2 lg:grid-cols-[minmax(0,1.5fr)_repeat(2,minmax(0,1fr))_11rem_11rem]">
            <div className="relative">
              <Search aria-hidden="true" className="pointer-events-none absolute top-1/2 left-2.5 size-4 -translate-y-1/2 text-text-subtle" />
              <Input type="search" aria-label="Search summary or actor" placeholder="Search summary or actor" value={search} onChange={(event) => reset(setSearch)(event.target.value)} className="pl-8" />
            </div>
            <Select
              aria-label="Category"
              value={category}
              onValueChange={reset(setCategory)}
              options={[{ value: ANY, label: 'All categories' }, ...categories.map((value) => ({ value, label: CATEGORIES[value] }))]}
            />
            <Select
              aria-label="Record type"
              value={entityType}
              onValueChange={reset(setEntityType)}
              options={[{ value: ANY, label: 'All record types' }, ...Object.entries(ENTITY_TYPES).map(([value, label]) => ({ value, label }))]}
            />
            <DateFilter label="From" value={from} max={to || undefined} onChange={reset(setFrom)} />
            <DateFilter label="To" value={to} min={from || undefined} onChange={reset(setTo)} />
          </div>
          {(entityType !== ANY || actor || filtered) && (
            <div className="flex flex-wrap items-center gap-2">
              {entityType !== ANY && (
                <Input aria-label="Record ID" placeholder={`${ENTITY_TYPES[entityType] ?? 'Record'} ID`} value={entityId} onChange={(event) => reset(setEntityId)(event.target.value)} className="h-8 w-40" />
              )}
              {actor && (
                <span className="inline-flex h-8 items-center gap-1 rounded-md bg-accent-soft pr-1 pl-2.5 text-sm text-accent-soft-text">
                  Actor: {actor.label}
                  <button type="button" aria-label="Remove actor filter" onClick={() => reset(setActor)(null)} className="inline-flex size-6 items-center justify-center rounded-sm hover:bg-hover">
                    <X aria-hidden="true" className="size-3.5" />
                  </button>
                </span>
              )}
              {filtered && (
                <Button variant="ghost" size="sm" onClick={clear}>
                  Clear filters
                </Button>
              )}
            </div>
          )}
        </div>
        {body}
      </div>
    </>
  );
}
