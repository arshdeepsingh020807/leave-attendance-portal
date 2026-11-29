import type { ComponentType } from 'react';
import { CalendarDays, CalendarPlus, ClockAlert } from 'lucide-react';
import { Link, useSearchParams } from 'react-router';
import { useCurrentUser } from '@/auth/AuthProvider';
import { hasPermission, type MeResponse } from '@/auth/types';
import { Button } from '@/components/ui/Button';
import { PageHeader } from '@/components/ui/Card';
import { Tabs, TabsContent, TabsList, TabsTrigger } from '@/components/ui/Tabs';
import { AdminView } from './AdminView';
import { useDashboard } from './api';
import { MyDayView } from './MyDayView';
import { OrganisationView } from './OrganisationView';
import { TeamView } from './TeamView';
import { orgHour } from '@/lib/time';

export type DashboardView = 'me' | 'team' | 'organisation' | 'admin';

interface ViewDefinition {
  id: DashboardView;
  label: string;
  allowed: (user: MeResponse) => boolean;
  Component: ComponentType;
}

/** In order of increasing scope; the last one the user may see is their default. */
const VIEWS: readonly ViewDefinition[] = [
  { id: 'me', label: 'My day', allowed: () => true, Component: MyDayView },
  { id: 'team', label: 'Team', allowed: (user) => hasPermission(user, 'TEAM_VIEW'), Component: TeamView },
  {
    id: 'organisation',
    label: 'Organisation',
    allowed: (user) => hasPermission(user, 'REPORT_ORG') && hasPermission(user, ['LEAVE_APPROVE_HR', 'ATTENDANCE_MANAGE']),
    Component: OrganisationView,
  },
  { id: 'admin', label: 'Administration', allowed: (user) => hasPermission(user, 'USER_MANAGE'), Component: AdminView },
];

export function availableViews(user: MeResponse): ViewDefinition[] {
  return VIEWS.filter((view) => view.allowed(user));
}

/** Hour of the day in the organisation's zone: the wall-clock hour of the server's offset time, else the organisation clock. */
function greeting(name: string, serverTime: string | undefined): string {
  const hour = serverTime ? Number(serverTime.slice(11, 13)) : orgHour();
  const part = hour < 12 ? 'morning' : hour < 17 ? 'afternoon' : 'evening';
  return `Good ${part}, ${name}`;
}

export function DashboardPage() {
  const user = useCurrentUser();
  const [params, setParams] = useSearchParams();
  const views = availableViews(user);
  const fallback = views.at(-1)?.id ?? 'me';
  const requested = params.get('view');
  const active = views.find((view) => view.id === requested)?.id ?? fallback;
  // Only "My day" fetches the personal dashboard; other views reuse its server time when it is already cached.
  const serverTime = useDashboard('employee', active === 'me').data?.today.serverTime;
  const firstName = user.displayName.split(' ')[0] ?? user.displayName;

  const select = (view: string) =>
    setParams(
      (current) => {
        const next = new URLSearchParams(current);
        next.set('view', view);
        return next;
      },
      { replace: true },
    );

  return (
    <>
      <PageHeader
        title={greeting(firstName, serverTime)}
        description={`${user.designation} · ${user.department}`}
        actions={
          <>
            <Button asChild variant="secondary" className="max-sm:hidden">
              <Link to="/calendar">
                <CalendarDays aria-hidden="true" />
                Calendar
              </Link>
            </Button>
            <Button asChild variant="secondary">
              <Link to="/attendance/corrections">
                <ClockAlert aria-hidden="true" />
                Request correction
              </Link>
            </Button>
            <Button asChild>
              <Link to="/leave/apply">
                <CalendarPlus aria-hidden="true" />
                Apply for leave
              </Link>
            </Button>
          </>
        }
      />
      {views.length > 1 ? (
        <Tabs value={active} onValueChange={select}>
          <TabsList aria-label="Dashboard view" className="mb-1">
            {views.map((view) => (
              <TabsTrigger key={view.id} value={view.id}>
                {view.label}
              </TabsTrigger>
            ))}
          </TabsList>
          {views.map(({ id, Component }) => (
            <TabsContent key={id} value={id}>
              <Component />
            </TabsContent>
          ))}
        </Tabs>
      ) : (
        <MyDayView />
      )}
    </>
  );
}
