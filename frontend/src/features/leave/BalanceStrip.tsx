import { Card, Skeleton } from '@/components/ui/Card';
import { ErrorState } from '@/components/ui/EmptyState';
import type { Balance } from './api';
import { formatNumber, TypeDot } from './display';

/** Used, pending and available as one bar; the numbers beside it carry the meaning, not the colours. */
function UsageBar({ balance }: { balance: Balance }) {
  const total = balance.used + balance.pending + Math.max(balance.available ?? 0, 0);
  if (total <= 0 || balance.available === null) return <div aria-hidden="true" className="h-1.5 rounded-full bg-subtle" />;
  const share = (value: number) => `${(value / total) * 100}%`;
  return (
    <div aria-hidden="true" className="flex h-1.5 overflow-hidden rounded-full bg-subtle">
      <span style={{ width: share(balance.used), backgroundColor: balance.leaveType.color }} />
      <span
        style={{ width: share(balance.pending), backgroundColor: balance.leaveType.color }}
        className="opacity-45"
      />
    </div>
  );
}

function BalanceCard({ balance }: { balance: Balance }) {
  const entitled = balance.allocated + balance.carried + balance.adjusted;
  return (
    <li className="flex min-w-0 flex-col gap-3 rounded-lg border border-border bg-surface p-3 shadow-1 sm:p-4">
      <p className="flex min-w-0 items-center gap-2 text-sm font-medium text-text">
        <TypeDot color={balance.leaveType.color} />
        <span className="truncate">{balance.leaveType.name}</span>
      </p>
      {balance.available === null ? (
        <div>
          <p className="text-xl font-semibold tracking-tight text-text tabular-nums">{formatNumber(balance.used)}</p>
          <p className="text-sm text-text-muted">{balance.used === 1 ? 'day' : 'days'} taken this year</p>
        </div>
      ) : (
        <div>
          <p className="text-xl font-semibold tracking-tight text-text tabular-nums">
            {formatNumber(balance.available)}
            <span className="ml-1 text-base font-normal text-text-muted">of {formatNumber(entitled)}</span>
          </p>
          <p className="text-sm text-text-muted">days available</p>
        </div>
      )}
      <UsageBar balance={balance} />
      <p className="text-sm text-text-muted tabular-nums">
        {balance.available === null
          ? 'No balance needed'
          : `${formatNumber(balance.used)} used · ${formatNumber(balance.pending)} pending`}
      </p>
    </li>
  );
}

interface BalanceStripProps {
  balances: Balance[] | undefined;
  loading: boolean;
  error: Error | null;
  onRetry: () => void;
}

export function BalanceStrip({ balances, loading, error, onRetry }: BalanceStripProps) {
  if (loading) {
    return (
      <div className="grid grid-cols-2 gap-3 lg:grid-cols-4" aria-busy="true">
        {Array.from({ length: 4 }, (_, index) => (
          <Skeleton key={index} className="h-36" />
        ))}
      </div>
    );
  }
  if (error) {
    return (
      <Card>
        <ErrorState title="Balances could not be loaded" message={error.message} onRetry={onRetry} />
      </Card>
    );
  }
  return (
    <ul aria-label="Leave balances" className="grid grid-cols-2 gap-3 lg:grid-cols-[repeat(auto-fit,minmax(13rem,1fr))]">
      {balances?.map((balance) => (
        <BalanceCard key={balance.balanceId} balance={balance} />
      ))}
    </ul>
  );
}
