import { useState } from 'react';
import { Bell, CheckCheck } from 'lucide-react';
import { Link } from 'react-router';
import { Button } from '@/components/ui/Button';
import { PageHeader, Skeleton } from '@/components/ui/Card';
import { EmptyState, ErrorState } from '@/components/ui/EmptyState';
import { Pagination } from '@/components/ui/Pagination';
import { Tabs, TabsContent, TabsList, TabsTrigger } from '@/components/ui/Tabs';
import { useToast } from '@/components/ui/Toast';
import { safeInternalPath } from '@/lib/utils';
import { useMarkAllRead, useMarkRead, useNotifications, useUnreadCount, type AppNotification } from './api';
import { NotificationSummary } from './NotificationSummary';

type Filter = 'all' | 'unread';
const PAGE_SIZE = 20;

function Row({ notification }: { notification: AppNotification }) {
  const markRead = useMarkRead();
  const link = safeInternalPath(notification.link);
  const open = () => !notification.read && markRead.mutate(notification.id);
  return (
    <li className={notification.read ? undefined : 'bg-accent-soft/40'}>
      <div className="flex flex-col gap-2 px-5 py-4 sm:flex-row sm:items-start sm:justify-between sm:gap-4">
        {link ? (
          <Link to={link} onClick={open} className="group flex min-w-0 flex-1 rounded-md">
            <NotificationSummary notification={notification} />
          </Link>
        ) : (
          <NotificationSummary notification={notification} />
        )}
        {!notification.read && (
          <Button
            variant="ghost"
            size="sm"
            className="self-start max-sm:ml-5"
            loading={markRead.isPending}
            onClick={() => markRead.mutate(notification.id)}
          >
            Mark as read
          </Button>
        )}
      </div>
    </li>
  );
}

export function NotificationsPage() {
  const [filter, setFilter] = useState<Filter>('all');
  const [page, setPage] = useState(0);
  const toast = useToast();
  const unread = useUnreadCount();
  const list = useNotifications({ page, size: PAGE_SIZE, unreadOnly: filter === 'unread' });
  const markAll = useMarkAllRead();

  const changeFilter = (value: string) => {
    setFilter(value === 'unread' ? 'unread' : 'all');
    setPage(0);
  };

  const markAllRead = () =>
    markAll.mutate(undefined, {
      onSuccess: () => toast.success('All notifications marked as read'),
      onError: (error) => toast.error('Could not mark notifications as read', error.message),
    });

  const data = list.data;
  let body;
  if (list.isPending) {
    body = (
      <div className="flex flex-col gap-4 p-5" aria-busy="true">
        {Array.from({ length: 4 }, (_, index) => (
          <Skeleton key={index} className="h-12" />
        ))}
      </div>
    );
  } else if (list.isError) {
    body = <ErrorState message={list.error.message} onRetry={() => void list.refetch()} />;
  } else if (!data || data.items.length === 0) {
    body =
      filter === 'unread' ? (
        <EmptyState icon={CheckCheck} title="You are all caught up" description="There are no unread notifications." />
      ) : (
        <EmptyState
          icon={Bell}
          title="No notifications yet"
          description="Updates about your leave requests, approvals and attendance will appear here."
        />
      );
  } else {
    body = (
      <>
        <ul className="divide-y divide-border">
          {data.items.map((notification) => (
            <Row key={notification.id} notification={notification} />
          ))}
        </ul>
        <Pagination
          page={data.page}
          size={data.size}
          totalItems={data.totalItems}
          totalPages={data.totalPages}
          onPageChange={setPage}
          className="border-t border-border px-5 py-3"
        />
      </>
    );
  }

  return (
    <>
      <PageHeader
        title="Notifications"
        description="Updates about your requests, approvals and attendance."
        actions={
          <Button variant="secondary" loading={markAll.isPending} disabled={!unread.data} onClick={markAllRead}>
            <CheckCheck aria-hidden="true" />
            Mark all as read
          </Button>
        }
      />
      <Tabs value={filter} onValueChange={changeFilter}>
        <TabsList aria-label="Filter notifications" className="mb-4">
          <TabsTrigger value="all">All</TabsTrigger>
          <TabsTrigger value="unread">
            Unread
            {Boolean(unread.data) && (
              <span className="rounded-sm bg-subtle px-1.5 text-xs tabular-nums text-text-muted">{unread.data}</span>
            )}
          </TabsTrigger>
        </TabsList>
        <TabsContent value={filter} className="overflow-hidden rounded-lg border border-border bg-surface pt-0 shadow-1">
          {body}
        </TabsContent>
      </Tabs>
    </>
  );
}
