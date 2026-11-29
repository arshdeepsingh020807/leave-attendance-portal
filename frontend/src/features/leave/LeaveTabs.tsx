import { TabNav } from '@/components/ui/Tabs';
import { leavePaths } from './paths';

const tabs = [
  { to: leavePaths.mine, label: 'Requests', end: true },
  { to: leavePaths.balances, label: 'Balances' },
  { to: leavePaths.compOff, label: 'Comp-off' },
];

/** Sections of "My leave"; each has its own URL. */
export function LeaveTabs() {
  return <TabNav label="My leave" items={tabs} className="mb-6" />;
}
