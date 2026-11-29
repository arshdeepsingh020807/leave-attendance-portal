import { lazy, Suspense, useState, type ReactNode } from 'react';
import { ChartColumn, Table2 } from 'lucide-react';
import { Button } from '@/components/ui/Button';
import { Skeleton } from '@/components/ui/Card';
import type { ChartProps, ChartSeries } from './types';

const ColumnChart = lazy(() => import('./charts').then((module) => ({ default: module.ColumnChart })));
const LineTrend = lazy(() => import('./charts').then((module) => ({ default: module.LineTrend })));

export function Legend({ items }: { items: readonly Pick<ChartSeries, 'label' | 'color'>[] }) {
  return (
    <ul className="flex flex-wrap gap-x-4 gap-y-1 text-sm text-text-muted">
      {items.map((item) => (
        <li key={item.label} className="flex items-center gap-1.5">
          <span aria-hidden="true" className="size-2.5 rounded-sm" style={{ background: item.color }} />
          {item.label}
        </li>
      ))}
    </ul>
  );
}

interface TableView {
  caption: string;
  columns: readonly string[];
  rows: readonly (readonly ReactNode[])[];
}

/** Rows of a chart as a plain table: the equivalent for screen readers and for anyone who prefers numbers. */
function DataView({ caption, columns, rows }: TableView) {
  return (
    <div role="region" aria-label={caption} tabIndex={0} className="max-h-72 overflow-auto rounded-md border border-border">
      <table className="w-full text-sm">
        <caption className="sr-only">{caption}</caption>
        <thead className="sticky top-0 bg-subtle">
          <tr>
            {columns.map((column, index) => (
              <th key={column} scope="col" className={`h-8 px-3 font-medium text-text-muted ${index === 0 ? 'text-left' : 'text-right'}`}>
                {column}
              </th>
            ))}
          </tr>
        </thead>
        <tbody>
          {rows.map((row, rowIndex) => (
            <tr key={rowIndex} className="border-t border-border">
              {row.map((cell, index) =>
                index === 0 ? (
                  <th key={index} scope="row" className="h-8 px-3 text-left font-normal text-text">
                    {cell}
                  </th>
                ) : (
                  <td key={index} className="h-8 px-3 text-right text-text tabular-nums">
                    {cell}
                  </td>
                ),
              )}
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  );
}

interface ChartFrameProps extends ChartProps {
  kind: 'columns' | 'line';
  /** Accessible summary of what the chart shows, read instead of the graphic. */
  summary: string;
  table: TableView;
  /** Extra content beside the table toggle, such as a headline figure. */
  aside?: ReactNode;
}

/**
 * A chart with its accessible summary, a legend for two or more series and a "View as table" toggle. The chart
 * library is loaded on demand.
 */
export function ChartFrame({ kind, summary, table, aside, ...chart }: ChartFrameProps) {
  const [asTable, setAsTable] = useState(false);
  const height = chart.height ?? 220;
  const Chart = kind === 'columns' ? ColumnChart : LineTrend;
  return (
    <div className="flex min-w-0 flex-col gap-3">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <div className="flex flex-wrap items-center gap-x-4 gap-y-1">
          {aside}
          {chart.series.length > 1 && <Legend items={chart.series} />}
        </div>
        <Button variant="ghost" size="sm" aria-pressed={asTable} onClick={() => setAsTable(!asTable)} className="-mr-2">
          {asTable ? <ChartColumn aria-hidden="true" /> : <Table2 aria-hidden="true" />}
          {asTable ? 'View as chart' : 'View as table'}
        </Button>
      </div>
      {asTable ? (
        <DataView {...table} />
      ) : (
        <div role="img" aria-label={summary} style={{ height }}>
          <Suspense fallback={<Skeleton className="size-full" />}>
            <Chart {...chart} height={height} />
          </Suspense>
        </div>
      )}
    </div>
  );
}
