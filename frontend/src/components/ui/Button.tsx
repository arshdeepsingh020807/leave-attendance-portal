import type { ComponentProps, ReactNode } from 'react';
import { LoaderCircle } from 'lucide-react';
import { Slot } from 'radix-ui';
import { cn } from '@/lib/utils';

type Variant = 'primary' | 'secondary' | 'ghost' | 'danger';
type Size = 'sm' | 'md' | 'lg';

const variants: Record<Variant, string> = {
  primary: 'bg-accent text-accent-fg shadow-1 hover:bg-accent-hover',
  secondary: 'border border-border bg-surface text-text shadow-1 hover:bg-hover',
  ghost: 'text-text-muted hover:bg-hover hover:text-text',
  danger: 'bg-danger text-danger-fg shadow-1 hover:bg-danger-hover',
};

const sizes: Record<Size, string> = {
  sm: 'h-8 gap-1.5 px-3 text-sm',
  md: 'h-9 gap-2 px-3.5 text-base',
  lg: 'h-10 gap-2 px-4 text-base',
};

const iconSizes: Record<Size, string> = { sm: 'size-8', md: 'size-9', lg: 'size-10' };

const base =
  'inline-flex shrink-0 select-none items-center justify-center rounded-md font-medium whitespace-nowrap ' +
  'transition-colors duration-150 disabled:pointer-events-none disabled:opacity-55 [&_svg]:size-4 [&_svg]:shrink-0';

interface ButtonProps extends ComponentProps<'button'> {
  variant?: Variant;
  size?: Size;
  /** Shows a spinner and disables the button, so a pending action cannot be sent twice. */
  loading?: boolean;
  /** Renders the child element (for example a router Link) with button styling. */
  asChild?: boolean;
}

export function Button({
  variant = 'primary',
  size = 'md',
  loading = false,
  asChild = false,
  disabled,
  className,
  children,
  type = 'button',
  ...props
}: ButtonProps) {
  const classes = cn(base, variants[variant], sizes[size], className);
  if (asChild) {
    return (
      <Slot.Root className={classes} {...props}>
        {children}
      </Slot.Root>
    );
  }
  return (
    <button
      type={type}
      className={classes}
      disabled={disabled || loading}
      aria-busy={loading || undefined}
      {...props}
    >
      {loading && <LoaderCircle aria-hidden="true" className="animate-spin" />}
      {children}
    </button>
  );
}

interface IconButtonProps extends Omit<ComponentProps<'button'>, 'aria-label' | 'children'> {
  /** Accessible name; icon-only buttons must always have one. */
  'aria-label': string;
  icon: ReactNode;
  variant?: Variant;
  size?: Size;
}

export function IconButton({ icon, variant = 'ghost', size = 'md', className, type = 'button', ...props }: IconButtonProps) {
  return (
    <button type={type} className={cn(base, variants[variant], iconSizes[size], className)} {...props}>
      {icon}
    </button>
  );
}
