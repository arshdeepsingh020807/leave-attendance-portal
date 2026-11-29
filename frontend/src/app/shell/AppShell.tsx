import { useEffect, useMemo, useState } from 'react';
import { Menu as MenuIcon, Search } from 'lucide-react';
import { Outlet } from 'react-router';
import { useCurrentUser } from '@/auth/AuthProvider';
import { IconButton } from '@/components/ui/Button';
import { Kbd } from '@/components/ui/Card';
import { Drawer } from '@/components/ui/Dialog';
import { storage } from '@/lib/utils';
import { visibleNav, visibleShortcuts } from '../navigation';
import { features } from '../registry';
import { Breadcrumbs, useCrumbs } from './Breadcrumbs';
import { CommandPalette } from './CommandPalette';
import { NotificationPopover } from './NotificationPopover';
import { ProfileMenu } from './ProfileMenu';
import { Brand, NavList, Sidebar } from './Sidebar';

const SIDEBAR_KEY = 'leavedesk.sidebar';
const isMac = typeof navigator !== 'undefined' && /Mac|iPhone|iPad/.test(navigator.userAgent);

export function AppShell() {
  const user = useCurrentUser();
  const sections = useMemo(() => visibleNav(features, user), [user]);
  const shortcuts = useMemo(() => visibleShortcuts(features, user), [user]);
  const crumbs = useCrumbs();
  const [collapsed, setCollapsed] = useState(() => storage.get(SIDEBAR_KEY) === 'collapsed');
  const [mobileNav, setMobileNav] = useState(false);
  const [palette, setPalette] = useState(false);

  useEffect(() => {
    const onKeyDown = (event: KeyboardEvent) => {
      if ((event.metaKey || event.ctrlKey) && event.key.toLowerCase() === 'k') {
        event.preventDefault();
        setPalette((open) => !open);
      }
    };
    window.addEventListener('keydown', onKeyDown);
    return () => window.removeEventListener('keydown', onKeyDown);
  }, []);

  const toggleSidebar = () => {
    storage.set(SIDEBAR_KEY, collapsed ? 'expanded' : 'collapsed');
    setCollapsed(!collapsed);
  };

  return (
    <div className="flex min-h-dvh">
      <title>{`${crumbs.at(-1)?.label ?? 'Home'} · LeaveDesk`}</title>
      <a
        href="#main"
        className="sr-only z-50 rounded-md bg-surface px-3 py-2 text-base font-medium text-text shadow-2 focus:not-sr-only focus:fixed focus:top-2 focus:left-2"
      >
        Skip to content
      </a>
      <Sidebar sections={sections} collapsed={collapsed} onToggle={toggleSidebar} />
      <Drawer open={mobileNav} onOpenChange={setMobileNav} side="left" title="Navigation" hideHeader className="max-w-72">
        <Brand />
        <NavList sections={sections} onNavigate={() => setMobileNav(false)} />
      </Drawer>

      <div className="flex min-w-0 flex-1 flex-col">
        <header className="sticky top-0 z-30 flex h-14 shrink-0 items-center gap-2 border-b border-border bg-surface/90 px-3 backdrop-blur-sm sm:px-6">
          <IconButton
            aria-label="Open navigation"
            className="lg:hidden"
            icon={<MenuIcon aria-hidden="true" />}
            onClick={() => setMobileNav(true)}
          />
          <div className="min-w-0 flex-1">
            <Breadcrumbs crumbs={crumbs} />
          </div>
          {/* Named by its text, so the visible label and shortcut are part of the accessible name (WCAG 2.5.3). */}
          <button
            type="button"
            aria-keyshortcuts={isMac ? 'Meta+K' : 'Control+K'}
            onClick={() => setPalette(true)}
            className="flex size-9 items-center justify-center gap-2 rounded-md text-text-muted transition-colors hover:bg-hover hover:text-text md:w-60 md:justify-start md:border md:border-border md:bg-canvas md:px-2.5 md:hover:bg-subtle"
          >
            <Search aria-hidden="true" className="size-4 shrink-0" />
            <span className="sr-only text-left text-base md:not-sr-only md:flex-1">Search…</span>
            <Kbd className="hidden md:inline-flex">{isMac ? '⌘K' : 'Ctrl K'}</Kbd>
          </button>
          <NotificationPopover />
          <ProfileMenu />
        </header>
        <main id="main" tabIndex={-1} className="mx-auto w-full max-w-7xl flex-1 px-4 py-6 outline-none sm:px-6 lg:px-8 lg:py-8">
          <Outlet />
        </main>
      </div>
      <CommandPalette open={palette} onOpenChange={setPalette} shortcuts={shortcuts} />
    </div>
  );
}
