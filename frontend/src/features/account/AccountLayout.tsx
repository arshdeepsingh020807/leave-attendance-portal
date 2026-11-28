import { Outlet } from 'react-router';
import { useCurrentUser } from '@/auth/AuthProvider';
import { PageHeader } from '@/components/ui/Card';
import { TabNav } from '@/components/ui/Tabs';

const tabs = [
  { to: '/account', label: 'Profile', end: true },
  { to: '/account/password', label: 'Password' },
  { to: '/account/appearance', label: 'Appearance' },
];

export function AccountLayout() {
  const user = useCurrentUser();
  return (
    <>
      <PageHeader title="Account settings" description="Manage your personal details, password and display preferences." />
      {!user.mustChangePassword && <TabNav label="Account settings" items={tabs} className="mb-6" />}
      <Outlet />
    </>
  );
}
