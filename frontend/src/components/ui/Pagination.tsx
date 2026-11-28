import { ChevronLeft, ChevronRight } from 'lucide-react';
import { cn } from '@/lib/utils';
import { IconButton } from './Button';
import { Select } from './Select';

interface PaginationProps {
  /** Zero-based, as in the API's PageResponse. */
  page: number;
  size: number;
  totalItems: number;
  totalPages: number;
  onPageChange: (page: number) => void;
  onSizeChange?: (size: number) => void;
  sizeOptions?: readonly number[];
  className?: string;
}

const numberFormat = new Intl.NumberFormat('en-IN');

export function Pagination({
  page,
  size,
  totalItems,
  totalPages,
  onPageChange,
  onSizeChange,
  sizeOptions = [10, 20, 50, 100],
  className,
}: PaginationProps) {
  const first = totalItems === 0 ? 0 : page * size + 1;
  const last = Math.min(totalItems, (page + 1) * size);
  const pages = Math.max(totalPages, 1);

  return (
    <nav
      aria-label="Pagination"
      className={cn('flex flex-wrap items-center justify-between gap-x-4 gap-y-2 text-sm text-text-muted', className)}
    >
      <p aria-live="polite">
        {totalItems === 0
          ? 'No results'
          : `Showing ${numberFormat.format(first)}–${numberFormat.format(last)} of ${numberFormat.format(totalItems)}`}
      </p>
      <div className="flex items-center gap-3">
        {onSizeChange && (
          <div className="flex items-center gap-2">
            <span aria-hidden="true">Rows</span>
            <Select
              aria-label="Rows per page"
              className="h-8 w-18"
              value={String(size)}
              onValueChange={(value) => onSizeChange(Number(value))}
              options={sizeOptions.map((option) => ({ value: String(option), label: String(option) }))}
            />
          </div>
        )}
        <span className="tabular-nums">
          Page {page + 1} of {pages}
        </span>
        <div className="flex gap-1">
          <IconButton
            aria-label="Previous page"
            variant="secondary"
            size="sm"
            icon={<ChevronLeft aria-hidden="true" />}
            disabled={page <= 0}
            onClick={() => onPageChange(page - 1)}
          />
          <IconButton
            aria-label="Next page"
            variant="secondary"
            size="sm"
            icon={<ChevronRight aria-hidden="true" />}
            disabled={page + 1 >= pages}
            onClick={() => onPageChange(page + 1)}
          />
        </div>
      </div>
    </nav>
  );
}
