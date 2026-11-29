import { useState, type ComponentProps, type ReactNode } from 'react';
import { ArrowDown, ArrowUp, ChevronsUpDown, Download, Inbox, Search } from 'lucide-react';
import { cn } from '@/lib/utils';
import { Button } from './Button';
import { Skeleton } from './Card';
import { EmptyState, ErrorState } from './EmptyState';
import { Input } from './Input';
import { Pagination } from './Pagination';

export interface Column<T> {
  id: string;
  header: string;
  cell: (row: T) => ReactNode;
  /** Server-side sort key; columns without one are not sortable. */
  sortKey?: string;
  align?: 'left' | 'right';
  className?: string;
}

export interface SortState {
  key: string;
  direction: 'asc' | 'desc';
}

interface DataTableProps<T> {
  /** Accessible name of the table and its scroll region. */
  caption: string;
  columns: readonly Column<T>[];
  rows: readonly T[] | undefined;
  rowKey: (row: T) => string | number;
  loading?: boolean;
  error?: Error | null;
  onRetry?: () => void;
  sort?: SortState | null;
  onSortChange?: (sort: SortState) => void;
  pagination?: Omit<ComponentProps<typeof Pagination>, 'className'>;
  search?: { value: string; onChange: (value: string) => void; placeholder?: string };
  /** Filters and actions shown next to the search box. */
  toolbar?: ReactNode;
  onExportCsv?: () => unknown;
  empty?: { title: string; description?: ReactNode; action?: ReactNode };
  skeletonRows?: number;
}

const ariaSort = { asc: 'ascending', desc: 'descending' } as const;

function SortIcon({ direction }: { direction: SortState['direction'] | undefined }) {
  const Icon = direction === 'asc' ? ArrowUp : direction === 'desc' ? ArrowDown : ChevronsUpDown;
  return <Icon aria-hidden="true" className={cn('size-3.5', !direction && 'text-text-subtle')} />;
}

export function DataTable<T>({
  caption,
  columns,
  rows,
  rowKey,
  loading = false,
  error,
  onRetry,
  sort,
  onSortChange,
  pagination,
  search,
  toolbar,
  onExportCsv,
  empty = { title: 'No results', description: 'Try changing the search or filters.' },
  skeletonRows = 5,
}: DataTableProps<T>) {
  const [exporting, setExporting] = useState(false);
  const showSkeleton = loading && !rows;
  const showError = Boolean(error) && !showSkeleton;
  const isEmpty = !showSkeleton && !showError && rows?.length === 0;

  const toggleSort = (key: string) => {
    if (!onSortChange) return;
    const direction = sort?.key === key && sort.direction === 'asc' ? 'desc' : 'asc';
    onSortChange({ key, direction });
  };

  const exportCsv = async () => {
    if (!onExportCsv || exporting) return;
    setExporting(true);
    try {
      await onExportCsv();
    } finally {
      setExporting(false);
    }
  };

  const align = (column: Column<T>) => (column.align === 'right' ? 'text-right' : 'text-left');

  return (
    <div className="overflow-hidden rounded-lg border border-border bg-surface shadow-1">
      {(search || toolbar || onExportCsv) && (
        <div className="flex flex-wrap items-center gap-2 border-b border-border p-3">
          {search && (
            <div className="relative min-w-0 flex-1 basis-56 sm:max-w-xs">
              <Search
                aria-hidden="true"
                className="pointer-events-none absolute top-1/2 left-2.5 size-4 -translate-y-1/2 text-text-subtle"
              />
              <Input
                type="search"
                aria-label={search.placeholder ?? 'Search'}
                placeholder={search.placeholder ?? 'Search'}
                value={search.value}
                onChange={(event) => search.onChange(event.target.value)}
                className="pl-8"
              />
            </div>
          )}
          {toolbar}
          {onExportCsv && (
            <Button variant="secondary" size="md" className="ml-auto" loading={exporting} onClick={() => void exportCsv()}>
              {!exporting && <Download aria-hidden="true" />}
              Export CSV
            </Button>
          )}
        </div>
      )}

      {showError ? (
        <ErrorState message={error?.message} onRetry={onRetry} />
      ) : (
        <div role="region" aria-label={caption} tabIndex={0} className="relative overflow-x-auto">
          <table aria-busy={loading || undefined} className="w-full border-collapse text-base">
            <caption className="sr-only">{caption}</caption>
            <thead>
              <tr className="border-b border-border bg-subtle">
                {columns.map((column) => {
                  const active = column.sortKey && sort?.key === column.sortKey ? sort.direction : undefined;
                  return (
                    <th
                      key={column.id}
                      scope="col"
                      aria-sort={column.sortKey ? (active ? ariaSort[active] : 'none') : undefined}
                      className={cn(
                        'h-9 px-4 text-sm font-medium whitespace-nowrap text-text-muted',
                        align(column),
                        column.className,
                      )}
                    >
                      {column.sortKey && onSortChange ? (
                        <button
                          type="button"
                          onClick={() => toggleSort(column.sortKey ?? column.id)}
                          className={cn(
                            '-mx-1.5 inline-flex h-7 items-center gap-1 rounded-sm px-1.5 hover:bg-hover hover:text-text',
                            active && 'text-text',
                          )}
                        >
                          {column.header}
                          <SortIcon direction={active} />
                        </button>
                      ) : (
                        column.header
                      )}
                    </th>
                  );
                })}
              </tr>
            </thead>
            <tbody className={cn(loading && rows && 'opacity-60 transition-opacity')}>
              {showSkeleton &&
                Array.from({ length: skeletonRows }, (_, index) => (
                  <tr key={index} className="border-b border-border last:border-0">
                    {columns.map((column) => (
                      <td key={column.id} className="h-12 px-4">
                        <Skeleton className="h-3.5 w-3/4" />
                      </td>
                    ))}
                  </tr>
                ))}
              {!showSkeleton &&
                rows?.map((row) => (
                  <tr key={rowKey(row)} className="border-b border-border transition-colors last:border-0 hover:bg-subtle">
                    {columns.map((column) => (
                      <td key={column.id} className={cn('h-12 px-4 py-2 text-text', align(column), column.className)}>
                        {column.cell(row)}
                      </td>
                    ))}
                  </tr>
                ))}
            </tbody>
          </table>
          {showSkeleton && <span className="sr-only">Loading…</span>}
          {isEmpty && (
            <EmptyState icon={Inbox} title={empty.title} description={empty.description} action={empty.action} />
          )}
        </div>
      )}

      {pagination && !showError && (!isEmpty || pagination.page > 0) && (
        <Pagination {...pagination} className="border-t border-border px-4 py-2.5" />
      )}
    </div>
  );
}
