import { Card } from '@/components/ui/Card';
import { ChartFrame } from '@/features/dashboard/charts/ChartFrame';
import { formatNumber } from '@/features/dashboard/format';
import { BarList } from '@/features/dashboard/widgets';
import type { Cell, ReportData } from './api';

const numeric = (value: Cell | undefined): number | null => (typeof value === 'number' ? value : null);
const percent = (value: number) => `${formatNumber(value)}%`;

const HOUR_BANDS = [
  { label: 'Under 6h', test: (hours: number) => hours < 6 },
  { label: '6–7h', test: (hours: number) => hours >= 6 && hours < 7 },
  { label: '7–8h', test: (hours: number) => hours >= 7 && hours < 8 },
  { label: '8–9h', test: (hours: number) => hours >= 8 && hours < 9 },
  { label: '9h or more', test: (hours: number) => hours >= 9 },
];

/**
 * A small chart for the reports where a picture adds something to the table. Charts are drawn only from complete
 * data (every row on one page, or the top of a ranking), so they never describe a partial page.
 */
export function ReportChart({ data }: { data: ReportData }) {
  const { rows } = data;
  const complete = rows.page === 0 && rows.totalPages <= 1;

  if (data.type === 'department-summary' && complete) {
    const items = rows.items
      .map((row) => ({ name: String(row.department ?? ''), rate: numeric(row.attendanceRate) }))
      .filter((item): item is { name: string; rate: number } => item.rate !== null)
      .sort((a, b) => b.rate - a.rate);
    if (items.length < 2) return null;
    return (
      <Card title="Attendance rate by department" description="Days attended as a share of days expected">
        <BarList
          label="Attendance rate by department"
          inline
          max={100}
          items={items.map((item) => ({ key: item.name, label: item.name, value: item.rate, display: percent(item.rate) }))}
        />
      </Card>
    );
  }

  if (data.type === 'absenteeism' && rows.page === 0) {
    const top = rows.items
      .map((row) => ({ name: String(row.employee ?? ''), department: String(row.department ?? ''), rate: numeric(row.absenceRate) }))
      .filter((item): item is { name: string; department: string; rate: number } => item.rate !== null && item.rate > 0)
      .slice(0, 10);
    if (top.length === 0) return null;
    return (
      <Card title="Highest absence rates" description={`Top ${top.length} for the period`}>
        <BarList
          label="Highest absence rates"
          items={top.map((item, index) => ({
            key: `${index}-${item.name}`,
            label: (
              <>
                {item.name} <span className="text-text-muted">· {item.department}</span>
              </>
            ),
            value: item.rate,
            display: percent(item.rate),
            color: 'var(--danger)',
          }))}
        />
      </Card>
    );
  }

  if (data.type === 'working-hours' && complete) {
    const hours = rows.items.map((row) => numeric(row.averageHours)).filter((value): value is number => value !== null && value > 0);
    if (hours.length < 2) return null;
    const bands = HOUR_BANDS.map((band) => ({ band: band.label, people: hours.filter(band.test).length }));
    return (
      <Card title="Average hours per day" description="How many people fall into each band">
        <ChartFrame
          kind="columns"
          data={bands}
          xKey="band"
          height={200}
          series={[{ key: 'people', label: 'People', color: 'var(--accent)', format: (value) => formatNumber(value ?? 0) }]}
          summary={`Distribution of average daily hours for ${hours.length} people: ${bands.map((band) => `${band.band} ${band.people}`).join(', ')}.`}
          table={{ caption: 'People by average hours per day', columns: ['Average hours', 'People'], rows: bands.map((band) => [band.band, band.people]) }}
        />
      </Card>
    );
  }

  return null;
}
