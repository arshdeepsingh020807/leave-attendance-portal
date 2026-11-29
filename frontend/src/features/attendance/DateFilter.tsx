import { DateInput } from '@/components/ui/Input';

interface DateFilterProps {
  label: 'From' | 'To';
  value: string;
  onChange: (value: string) => void;
  min?: string;
  max?: string;
}

/** A date input for filter bars, with its label inside the field so it lines up with the selects beside it. */
export function DateFilter({ label, value, onChange, min, max }: DateFilterProps) {
  return (
    <div className="relative min-w-0">
      <span aria-hidden="true" className="pointer-events-none absolute top-1/2 left-3 -translate-y-1/2 text-sm text-text-muted">
        {label}
      </span>
      <DateInput
        aria-label={`${label} date`}
        value={value}
        min={min}
        max={max}
        onChange={(event) => onChange(event.target.value)}
        className="pl-12 sm:max-w-none"
      />
    </div>
  );
}
