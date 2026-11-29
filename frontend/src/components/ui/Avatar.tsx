import { cn } from '@/lib/utils';

/** Token pairs that pass 4.5:1 in both themes (checked by scripts/check-contrast.mjs). */
const palette = [
  'bg-accent-soft text-accent-soft-text',
  'bg-info-soft text-info-text',
  'bg-success-soft text-success-text',
  'bg-warning-soft text-warning-text',
  'bg-status-leave-bg text-status-leave-fg',
  'bg-status-holiday-bg text-status-holiday-fg',
  'bg-status-absent-bg text-status-absent-fg',
];

const sizes = { sm: 'size-6 text-xs', md: 'size-8 text-sm', lg: 'size-10 text-base' };

function initials(name: string): string {
  const words = name.trim().split(/\s+/).filter(Boolean);
  const first = words[0]?.[0] ?? '?';
  const last = words.length > 1 ? (words.at(-1)?.[0] ?? '') : '';
  return (first + last).toUpperCase();
}

function colourFor(name: string): string {
  let hash = 0;
  for (const char of name) hash = (hash * 31 + char.charCodeAt(0)) >>> 0;
  return palette[hash % palette.length] ?? '';
}

interface AvatarProps {
  name: string;
  size?: keyof typeof sizes;
  /** Set when the avatar is not next to the visible name, so screen readers still get it. */
  labelled?: boolean;
  className?: string;
}

export function Avatar({ name, size = 'md', labelled = false, className }: AvatarProps) {
  const classes = cn(
    'inline-flex shrink-0 items-center justify-center rounded-full font-semibold select-none',
    sizes[size],
    colourFor(name),
    className,
  );
  if (labelled) {
    return (
      <span role="img" aria-label={name} className={classes}>
        {initials(name)}
      </span>
    );
  }
  // Decorative initials are drawn by CSS rather than text, so they never count towards the visible label of the
  // control around them (WCAG 2.5.3): "Account menu for Priya Sharma" need not contain "PS".
  return <span aria-hidden="true" data-initials={initials(name)} className={cn(classes, 'before:content-[attr(data-initials)]')} />;
}
