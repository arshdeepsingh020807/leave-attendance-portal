import type { ComponentProps } from 'react';
import { NavLink } from 'react-router';
import { Tabs as RadixTabs } from 'radix-ui';
import { cn } from '@/lib/utils';

const listClass = 'flex gap-1 overflow-x-auto border-b border-border';
const tabClass =
  'relative -mb-px inline-flex h-9 shrink-0 items-center gap-2 border-b-2 border-transparent px-3 text-base font-medium ' +
  'text-text-muted transition-colors hover:text-text';
const activeTab = 'border-accent text-text';

export const Tabs = RadixTabs.Root;

export function TabsList({ className, ...props }: ComponentProps<typeof RadixTabs.List>) {
  return <RadixTabs.List className={cn(listClass, className)} {...props} />;
}

export function TabsTrigger({ className, ...props }: ComponentProps<typeof RadixTabs.Trigger>) {
  return (
    <RadixTabs.Trigger
      className={cn(tabClass, 'data-[state=active]:border-accent data-[state=active]:text-text', className)}
      {...props}
    />
  );
}

export function TabsContent({ className, ...props }: ComponentProps<typeof RadixTabs.Content>) {
  return <RadixTabs.Content className={cn('pt-5', className)} {...props} />;
}

interface TabNavProps {
  label: string;
  items: readonly { to: string; label: string; end?: boolean }[];
  className?: string;
}

/** Tab-styled navigation for sections that each have their own URL. The current link has aria-current="page". */
export function TabNav({ label, items, className }: TabNavProps) {
  return (
    <nav aria-label={label} className={cn(listClass, className)}>
      {items.map((item) => (
        <NavLink
          key={item.to}
          to={item.to}
          end={item.end}
          className={({ isActive }) => cn(tabClass, isActive && activeTab)}
        >
          {item.label}
        </NavLink>
      ))}
    </nav>
  );
}
