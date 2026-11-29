import { useId } from 'react';
import { PanelLeftClose, PanelLeftOpen } from 'lucide-react';
import { NavLink } from 'react-router';
import { useAuthConfig } from '@/auth/useAuthConfig';
import { Logo } from '@/components/Logo';
import { IconButton } from '@/components/ui/Button';
import { Tooltip } from '@/components/ui/Menu';
import { cn } from '@/lib/utils';
import type { NavSection } from '../navigation';

interface NavListProps {
  sections: readonly NavSection[];
  collapsed?: boolean;
  onNavigate?: () => void;
}

function NavGroupList({ section, collapsed, onNavigate }: { section: NavSection } & Omit<NavListProps, 'sections'>) {
  const headingId = useId();
  return (
    <div className="mt-4 first:mt-0">
      <p id={headingId} className={cn('mb-1 px-2.5 text-xs font-medium text-text-subtle', collapsed && 'sr-only')}>
        {section.group}
      </p>
      <ul aria-labelledby={headingId} className="flex flex-col gap-0.5">
        {section.items.map((item) => {
          const link = (
            <NavLink
              to={item.to}
              end={item.end}
              onClick={onNavigate}
              className={({ isActive }) =>
                cn(
                  'relative flex h-8 items-center gap-2.5 rounded-md px-2.5 text-base transition-colors',
                  collapsed && 'justify-center px-0',
                  isActive
                    ? 'bg-accent-soft font-medium text-accent-soft-text before:absolute before:inset-y-1.5 before:left-0 before:w-0.5 before:rounded-full before:bg-accent'
                    : 'text-text-muted hover:bg-hover hover:text-text',
                )
              }
            >
              <item.icon aria-hidden="true" className="size-4 shrink-0" />
              <span className={collapsed ? 'sr-only' : 'truncate'}>{item.label}</span>
            </NavLink>
          );
          return (
            <li key={item.to}>
              {collapsed ? (
                <Tooltip content={item.label} side="right">
                  {link}
                </Tooltip>
              ) : (
                link
              )}
            </li>
          );
        })}
      </ul>
    </div>
  );
}

/** Role-filtered navigation, shared by the desktop sidebar and the mobile drawer. */
export function NavList({ sections, collapsed = false, onNavigate }: NavListProps) {
  return (
    <nav aria-label="Main" className="flex flex-col p-3">
      {sections.map((section) => (
        <NavGroupList key={section.group} section={section} collapsed={collapsed} onNavigate={onNavigate} />
      ))}
    </nav>
  );
}

export function Brand({ collapsed = false }: { collapsed?: boolean }) {
  const organisation = useAuthConfig().data?.organizationName;
  return (
    <div className={cn('flex h-14 shrink-0 items-center gap-2.5 border-b border-border px-4', collapsed && 'justify-center px-0')}>
      <Logo className="size-7" />
      <div className={cn('min-w-0', collapsed && 'sr-only')}>
        <p className="text-base leading-tight font-semibold tracking-tight text-text">LeaveDesk</p>
        {organisation && <p className="truncate text-xs text-text-muted">{organisation}</p>}
      </div>
    </div>
  );
}

interface SidebarProps {
  sections: readonly NavSection[];
  collapsed: boolean;
  onToggle: () => void;
}

export function Sidebar({ sections, collapsed, onToggle }: SidebarProps) {
  return (
    // The column spans the whole page so its background and border reach the bottom of long pages.
    <aside
      className={cn(
        'hidden shrink-0 border-r border-border bg-surface transition-[width] duration-200 lg:block',
        collapsed ? 'w-17' : 'w-60',
      )}
    >
      <div className="sticky top-0 flex h-dvh flex-col">
        <Brand collapsed={collapsed} />
        <div className="flex-1 overflow-y-auto">
          <NavList sections={sections} collapsed={collapsed} />
        </div>
        <div className={cn('flex border-t border-border p-3', collapsed ? 'justify-center' : 'justify-end')}>
          <IconButton
            aria-label={collapsed ? 'Expand sidebar' : 'Collapse sidebar'}
            aria-expanded={!collapsed}
            size="sm"
            icon={collapsed ? <PanelLeftOpen aria-hidden="true" /> : <PanelLeftClose aria-hidden="true" />}
            onClick={onToggle}
          />
        </div>
      </div>
    </aside>
  );
}
