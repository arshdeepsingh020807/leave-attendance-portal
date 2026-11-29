import { Plus } from 'lucide-react';
import { Link } from 'react-router';
import { useCurrentUser } from '@/auth/AuthProvider';
import { Button } from '@/components/ui/Button';
import { PageHeader } from '@/components/ui/Card';
import { orgYear } from '@/lib/time';
import { useBalances } from './api';
import { BalanceStrip } from './BalanceStrip';
import { LeaveRequestTable } from './LeaveRequestTable';
import { LeaveTabs } from './LeaveTabs';
import { leavePaths } from './paths';

function ApplyButton() {
  return (
    <Button asChild>
      <Link to={leavePaths.apply}>
        <Plus aria-hidden="true" />
        Apply for leave
      </Link>
    </Button>
  );
}

export function MyLeavePage() {
  const user = useCurrentUser();
  const year = orgYear();
  const balances = useBalances(user.employeeId, year, true);
  return (
    <>
      <PageHeader title="My leave" description="Your balances and every leave request you have made." actions={<ApplyButton />} />
      <LeaveTabs />
      <section aria-labelledby="balances-heading" className="mb-8">
        <h2 id="balances-heading" className="mb-3 text-md font-semibold text-text">
          Balances for {year}
        </h2>
        <BalanceStrip
          balances={balances.data}
          loading={balances.isPending}
          error={balances.error}
          onRetry={() => void balances.refetch()}
        />
      </section>
      <section aria-labelledby="requests-heading">
        <h2 id="requests-heading" className="mb-3 text-md font-semibold text-text">
          Requests
        </h2>
        <LeaveRequestTable
          scope="mine"
          caption="My leave requests"
          empty={{
            title: 'No leave requests yet',
            description: 'When you apply for leave, the request and its approval progress appear here.',
            action: <ApplyButton />,
          }}
        />
      </section>
    </>
  );
}
