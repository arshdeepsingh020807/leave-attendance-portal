import { useState } from 'react';
import { ArrowLeft, ArrowRight, Download, FileSearch } from 'lucide-react';
import { Link, useSearchParams } from 'react-router';
import { useCurrentUser } from '@/auth/AuthProvider';
import { Button } from '@/components/ui/Button';
import { Card, PageHeader, Skeleton } from '@/components/ui/Card';
import { DataTable, type Column } from '@/components/ui/DataTable';
import { Alert, EmptyState, ErrorState } from '@/components/ui/EmptyState';
import { useToast } from '@/components/ui/Toast';
import { formatNumber } from '@/features/dashboard/format';
import { KpiStrip } from '@/features/dashboard/widgets';
import { ApiError, download } from '@/lib/api';
import { formatDate, formatDateTime } from '@/lib/format';
import { useReportPreview, useReports, type Cell, type ColumnType, type ReportData, type ReportInfo } from './api';
import { describeReport, filterName, type ReportGroup } from './catalogue';
import { ReportChart } from './ReportChart';
import { ReportFilters, type FilterChanges } from './ReportFilters';
import { filterParams, pageParams, PAGE_SIZES, scopeOf, visibleFilters, type Scope } from './params';

const DASH = '–';

/** A cell as text: numbers in Indian grouping, ISO dates and date-times in the readable app format. */
function formatCell(value: Cell | undefined, type: ColumnType): string {
  if (value === null || value === undefined || value === '') return DASH;
  if (typeof value === 'number') return formatNumber(value);
  if (type === 'DATE' && /^\d{4}-\d{2}-\d{2}$/.test(value)) return formatDate(value);
  if (type === 'DATETIME' && /^\d{4}-\d{2}-\d{2} \d{2}:\d{2}$/.test(value)) {
    return `${formatDate(value.slice(0, 10))}, ${value.slice(11)}`;
  }
  return value;
}

const scopeHints: Record<Scope, string> = {
  organisation: 'Reports cover the whole organisation.',
  team: 'Reports cover you and your direct reports.',
  self: 'Reports cover your own records.',
};

/** Plain-language guidance for the errors a report request can return. */
function reportProblem(error: Error, scope: Scope): { title: string; message: string } | null {
  if (!(error instanceof ApiError)) return null;
  if (error.code === 'INVALID_DATE_RANGE') {
    return { title: 'Check the dates', message: 'Choose a start date on or before the end date, at most 366 days apart.' };
  }
  if (error.code === 'REPORT_TOO_LARGE') {
    return { title: 'This report is too large', message: `${error.message} Try a shorter period, or filter by department or employee.` };
  }
  if (error.status === 403) {
    return {
      title: 'Not available to you',
      message: `You do not have access to this report or to the selected employee or department. ${scopeHints[scope]}`,
    };
  }
  if (error.status === 400 || error.status === 404 || error.status === 422) return { title: 'This report could not run', message: error.message };
  return null;
}

function ReportPicker({ reports }: { reports: readonly ReportInfo[] }) {
  const groups: ReportGroup[] = ['Attendance', 'Leave'];
  return (
    <div className="flex flex-col gap-8">
      {groups.map((group) => {
        const items = reports.filter((report) => describeReport(report.key).group === group);
        if (items.length === 0) return null;
        return (
          <section key={group} aria-labelledby={`group-${group}`}>
            <h2 id={`group-${group}`} className="mb-3 text-sm font-medium text-text-muted">
              {group}
            </h2>
            <ul className="grid gap-3 sm:grid-cols-2 xl:grid-cols-3">
              {items.map((report) => {
                const { icon: Icon, description } = describeReport(report.key);
                return (
                  <li key={report.key}>
                    <Link
                      to={`/reports?type=${report.key}`}
                      className="group flex h-full flex-col rounded-lg border border-border bg-surface p-4 shadow-1 transition-colors hover:border-border-strong"
                    >
                      <span className="flex items-start gap-3">
                        <span className="flex size-8 shrink-0 items-center justify-center rounded-md bg-accent-soft text-accent-soft-text">
                          <Icon aria-hidden="true" className="size-4" />
                        </span>
                        <span className="min-w-0 flex-1">
                          <span className="flex items-center gap-1 text-base font-medium text-text">
                            {report.title}
                            <ArrowRight aria-hidden="true" className="size-3.5 text-text-subtle transition-transform group-hover:translate-x-0.5" />
                          </span>
                          <span className="mt-0.5 block text-sm text-text-muted">{description}</span>
                        </span>
                      </span>
                      <span className="mt-auto pt-3 pl-11 text-xs text-text-subtle">
                        Filter by {report.filters.map((filter) => filterName(filter).toLowerCase()).join(', ')}
                      </span>
                    </Link>
                  </li>
                );
              })}
            </ul>
          </section>
        );
      })}
    </div>
  );
}

function Downloads({ report, params, scope }: { report: ReportInfo; params: Record<string, string | number>; scope: Scope }) {
  const toast = useToast();
  const [busy, setBusy] = useState<'csv' | 'pdf' | null>(null);
  const run = async (format: 'csv' | 'pdf') => {
    if (busy) return;
    setBusy(format);
    try {
      await download(`/api/reports/${report.key}`, { ...params, format }, `leavedesk-${report.key}.${format}`);
    } catch (error) {
      const problem = reportProblem(error as Error, scope);
      toast.error(problem?.title ?? `The ${format.toUpperCase()} could not be downloaded`, problem?.message ?? (error as Error).message);
    } finally {
      setBusy(null);
    }
  };
  return (
    <>
      {(['csv', 'pdf'] as const).map((format) => (
        <Button key={format} variant="secondary" loading={busy === format} disabled={busy !== null && busy !== format} onClick={() => void run(format)}>
          {busy !== format && <Download aria-hidden="true" />}
          {busy === format ? `Preparing ${format.toUpperCase()}…` : `Download ${format.toUpperCase()}`}
        </Button>
      ))}
    </>
  );
}

function Summary({ data }: { data: ReportData }) {
  return (
    <KpiStrip
      label="Report summary"
      size="md"
      items={data.summary.map((metric) => ({ label: metric.label, value: formatCell(metric.value, 'NUMBER') }))}
    />
  );
}

function ReportView({ report, scope }: { report: ReportInfo; scope: Scope }) {
  const [search, setSearch] = useSearchParams();
  const filters = visibleFilters(report, scope);
  const params = filterParams(search, filters);
  const { page, size } = pageParams(search);
  const preview = useReportPreview(report.key, { ...params, page, size }, true);
  const data = preview.data?.type === report.key ? preview.data : undefined;
  const { icon: Icon, description } = describeReport(report.key);
  const problem = preview.error ? reportProblem(preview.error, scope) : null;

  const update = (changes: FilterChanges, keepPage = false) =>
    setSearch(
      (current) => {
        const next = new URLSearchParams(current);
        for (const [key, value] of Object.entries(changes)) {
          if (value === undefined) next.delete(key);
          else next.set(key, value);
        }
        if (!keepPage) next.delete('page');
        return next;
      },
      { replace: true },
    );

  const columns: Column<Record<string, Cell>>[] = (data?.columns ?? []).map((column) => ({
    id: column.key,
    header: column.label,
    align: column.type === 'NUMBER' ? 'right' : 'left',
    className: column.type === 'TEXT' ? 'whitespace-nowrap' : 'whitespace-nowrap tabular-nums',
    cell: (row) => formatCell(row[column.key], column.type),
  }));

  return (
    <>
      <PageHeader
        breadcrumbs={
          <Link to="/reports" className="inline-flex w-fit items-center gap-1 text-sm text-text-muted hover:text-text">
            <ArrowLeft aria-hidden="true" className="size-3.5" />
            All reports
          </Link>
        }
        title={
          <span className="flex items-center gap-2.5">
            <span className="flex size-8 items-center justify-center rounded-md bg-accent-soft text-accent-soft-text">
              <Icon aria-hidden="true" className="size-4" />
            </span>
            {report.title}
          </span>
        }
        description={description}
        actions={<Downloads report={report} params={params} scope={scope} />}
      />
      <div className="flex flex-col gap-5">
        <Card>
          <ReportFilters
            key={report.key}
            filters={filters}
            search={search}
            scope={scope}
            employeeName={data?.filters.find((filter) => filter.label === 'Employee')?.value}
            onChange={update}
          />
          <p className="mt-4 border-t border-border pt-3 text-sm text-text-muted">
            {data ? (
              <>
                {data.filters.map((filter) => `${filter.label}: ${filter.value}`).join(' · ')}
                <span className="text-text-subtle"> · Generated {formatDateTime(data.generatedAt)}</span>
              </>
            ) : (
              scopeHints[scope]
            )}
          </p>
        </Card>

        {problem ? (
          <Alert tone="warning">
            <p className="font-medium">{problem.title}</p>
            <p className="mt-0.5">{problem.message}</p>
          </Alert>
        ) : preview.isError ? (
          <Card>
            <ErrorState title="The report could not be loaded" message={preview.error.message} onRetry={() => void preview.refetch()} />
          </Card>
        ) : (
          <>
            {data ? data.summary.length > 0 && <Summary data={data} /> : <Skeleton className="h-20 rounded-lg" />}
            {data && <ReportChart data={data} />}
            <DataTable
              caption={`${report.title} preview`}
              columns={columns.length > 0 ? columns : [{ id: 'loading', header: '', cell: () => null }]}
              rows={data?.rows.items}
              rowKey={(row) => JSON.stringify(row)}
              loading={preview.isFetching}
              empty={{
                title: 'No rows for these filters',
                description: 'Nothing matches the selected period and filters. Try a different month or remove a filter.',
              }}
              pagination={
                data && {
                  page: data.rows.page,
                  size: data.rows.size,
                  totalItems: data.rows.totalItems,
                  totalPages: data.rows.totalPages,
                  onPageChange: (next) => update({ page: next > 0 ? String(next) : undefined }, true),
                  onSizeChange: (next) => update({ size: String(next) }),
                  sizeOptions: PAGE_SIZES,
                }
              }
            />
          </>
        )}
      </div>
    </>
  );
}

export function ReportsPage() {
  const user = useCurrentUser();
  const [search] = useSearchParams();
  const reports = useReports();
  const scope = scopeOf(user);
  const type = search.get('type');
  const header = <PageHeader title="Reports & analytics" description={`Preview reports and download them as CSV or PDF. ${scopeHints[scope]}`} />;

  if (reports.isPending) {
    return (
      <>
        {header}
        <div aria-busy="true" className="grid gap-3 sm:grid-cols-2 xl:grid-cols-3">
          {Array.from({ length: 6 }, (_, index) => (
            <Skeleton key={index} className="h-28 rounded-lg" />
          ))}
        </div>
      </>
    );
  }
  if (reports.isError) {
    return (
      <>
        {header}
        <ErrorState title="Reports could not be loaded" message={reports.error.message} onRetry={() => void reports.refetch()} />
      </>
    );
  }
  const report = reports.data.find((item) => item.key === type);
  if (report) return <ReportView key={report.key} report={report} scope={scope} />;
  return (
    <>
      {header}
      {type && (
        <Alert tone="warning" className="mb-5">
          That report does not exist or is not available to you. Choose one of the reports below.
        </Alert>
      )}
      {reports.data.length === 0 ? (
        <EmptyState icon={FileSearch} title="No reports available" description="Your role does not include any reports. Ask HR if you need one." />
      ) : (
        <ReportPicker reports={reports.data} />
      )}
    </>
  );
}
