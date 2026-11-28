import { cn } from '@/lib/utils';

/** Product mark; decorative, the product name is always shown next to it. */
export function Logo({ className }: { className?: string }) {
  return (
    <svg viewBox="0 0 32 32" aria-hidden="true" className={cn('size-8 shrink-0', className)}>
      <rect width="32" height="32" rx="7" className="fill-accent" />
      <path
        d="M10 8.5v15h12"
        fill="none"
        strokeWidth="3"
        strokeLinecap="round"
        strokeLinejoin="round"
        className="stroke-accent-fg"
      />
      <circle cx="21" cy="11.5" r="2.5" className="fill-accent-fg opacity-70" />
    </svg>
  );
}
