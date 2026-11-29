export interface ChartSeries {
  key: string;
  label: string;
  /** A CSS colour, normally a design token such as var(--accent). */
  color: string;
  format: (value: number | null) => string;
}

export interface ChartProps {
  data: readonly object[];
  xKey: string;
  series: readonly ChartSeries[];
  height?: number;
  tickFormatter?: (value: string) => string;
  labelFormatter?: (value: string) => string;
  yTickFormatter?: (value: number) => string;
  yDomain?: [number, number];
}
