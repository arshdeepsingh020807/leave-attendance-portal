import type { ReactElement } from 'react';
import {
  Bar,
  BarChart,
  CartesianGrid,
  Line,
  LineChart,
  ResponsiveContainer,
  Tooltip,
  XAxis,
  YAxis,
  type TooltipContentProps,
} from 'recharts';
import type { ChartProps } from './types';

/** Recharts lives in this module only, so it loads in its own chunk when the first chart appears. */

const tick = { fill: 'var(--text-muted)', fontSize: 12 };
const axisProps = { tickLine: false, axisLine: false, tick } as const;

interface TooltipBodyProps extends Pick<TooltipContentProps, 'active' | 'payload' | 'label'> {
  series: ChartProps['series'];
  formatLabel: ChartProps['labelFormatter'];
}

function ChartTooltip({ active, payload, label, series, formatLabel }: TooltipBodyProps) {
  if (!active || payload.length === 0) return null;
  const row = payload[0]?.payload as Record<string, unknown> | undefined;
  return (
    <div className="min-w-36 rounded-md border border-border bg-surface px-3 py-2 text-sm shadow-2">
      <p className="mb-1 font-medium text-text">{formatLabel ? formatLabel(String(label)) : String(label)}</p>
      <ul className="flex flex-col gap-0.5">
        {series.map((item) => (
          <li key={item.key} className="flex items-center justify-between gap-4 text-text-muted">
            <span className="flex items-center gap-1.5">
              <span aria-hidden="true" className="size-2 rounded-full" style={{ background: item.color }} />
              {item.label}
            </span>
            <span className="font-medium text-text tabular-nums">{item.format(row?.[item.key] as number | null)}</span>
          </li>
        ))}
      </ul>
    </div>
  );
}

function Frame({ height, children }: { height: number; children: ReactElement }) {
  return (
    <ResponsiveContainer width="100%" height={height} initialDimension={{ width: 480, height }}>
      {children}
    </ResponsiveContainer>
  );
}

/** Columns for one or two series in the same unit, grouped per category. */
export function ColumnChart({ data, xKey, series, height = 220, tickFormatter, labelFormatter, yTickFormatter }: ChartProps) {
  return (
    <Frame height={height}>
      <BarChart data={data} margin={{ top: 8, right: 4, bottom: 0, left: -8 }} barGap={2} barCategoryGap="28%">
        <CartesianGrid vertical={false} stroke="var(--border)" />
        <XAxis dataKey={xKey} {...axisProps} tickFormatter={tickFormatter} interval="preserveStartEnd" minTickGap={8} />
        <YAxis {...axisProps} allowDecimals={false} width={40} tickFormatter={yTickFormatter} />
        <Tooltip
          cursor={{ fill: 'var(--hover)' }}
          content={({ active, payload, label }) => <ChartTooltip active={active} payload={payload} label={label} series={series} formatLabel={labelFormatter} />}
        />
        {series.map((item) => (
          <Bar key={item.key} dataKey={item.key} name={item.label} fill={item.color} radius={[4, 4, 0, 0]} maxBarSize={24} isAnimationActive={false} />
        ))}
      </BarChart>
    </Frame>
  );
}

/** A single trend line; gaps where the value is null (for example weekends). */
export function LineTrend({ data, xKey, series, height = 220, tickFormatter, labelFormatter, yDomain, yTickFormatter }: ChartProps) {
  return (
    <Frame height={height}>
      <LineChart data={data} margin={{ top: 8, right: 12, bottom: 0, left: 0 }}>
        <CartesianGrid vertical={false} stroke="var(--border)" />
        <XAxis dataKey={xKey} {...axisProps} tickFormatter={tickFormatter} interval="preserveStartEnd" minTickGap={24} />
        <YAxis {...axisProps} width={44} domain={yDomain ?? ['auto', 'auto']} tickFormatter={yTickFormatter} allowDecimals={false} />
        <Tooltip
          cursor={{ stroke: 'var(--border-strong)', strokeWidth: 1 }}
          content={({ active, payload, label }) => <ChartTooltip active={active} payload={payload} label={label} series={series} formatLabel={labelFormatter} />}
        />
        {series.map((item) => (
          <Line
            key={item.key}
            dataKey={item.key}
            name={item.label}
            stroke={item.color}
            strokeWidth={2}
            dot={false}
            activeDot={{ r: 4, stroke: 'var(--surface)', strokeWidth: 2, fill: item.color }}
            connectNulls={false}
            isAnimationActive={false}
          />
        ))}
      </LineChart>
    </Frame>
  );
}
