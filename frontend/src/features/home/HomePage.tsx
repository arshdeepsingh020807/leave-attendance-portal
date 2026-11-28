import { ArrowRight, Bell, Palette, UserRound, type LucideIcon } from 'lucide-react';
import { Link } from 'react-router';
import { useCurrentUser } from '@/auth/AuthProvider';
import { PageHeader } from '@/components/ui/Card';

const links: { to: string; title: string; description: string; icon: LucideIcon }[] = [
  { to: '/notifications', title: 'Notifications', description: 'Updates about your requests and approvals.', icon: Bell },
  { to: '/account', title: 'Your profile', description: 'Check your details and update your contact information.', icon: UserRound },
  { to: '/account/appearance', title: 'Appearance', description: 'Switch between light, dark and system themes.', icon: Palette },
];

export function HomePage() {
  const user = useCurrentUser();
  const firstName = user.displayName.split(' ')[0] ?? user.displayName;
  return (
    <>
      <PageHeader title={`Welcome, ${firstName}`} description={`${user.designation} · ${user.department}`} />
      <ul className="grid gap-3 sm:grid-cols-2 lg:grid-cols-3">
        {links.map(({ to, title, description, icon: Icon }) => (
          <li key={to}>
            <Link
              to={to}
              className="group flex h-full items-start gap-3 rounded-lg border border-border bg-surface p-4 shadow-1 transition-colors hover:border-border-strong"
            >
              <span className="flex size-8 shrink-0 items-center justify-center rounded-md bg-accent-soft text-accent-soft-text">
                <Icon aria-hidden="true" className="size-4" />
              </span>
              <span className="min-w-0 flex-1">
                <span className="flex items-center gap-1 text-base font-medium text-text">
                  {title}
                  <ArrowRight
                    aria-hidden="true"
                    className="size-3.5 text-text-subtle transition-transform group-hover:translate-x-0.5"
                  />
                </span>
                <span className="mt-0.5 block text-sm text-text-muted">{description}</span>
              </span>
            </Link>
          </li>
        ))}
      </ul>
    </>
  );
}
