import { useState } from 'react';
import { Bell } from 'lucide-react';
import { Link, useNavigate } from 'react-router';
import { Button, IconButton } from '@/components/ui/Button';
import { Skeleton } from '@/components/ui/Card';
import { EmptyState, ErrorState } from '@/components/ui/EmptyState';
import { Popover, PopoverContent, PopoverTrigger } from '@/components/ui/Menu';
import { useMarkAllRead, useMarkRead, useNotifications, useUnreadCount, type AppNotification } from '@/features/notifications/api';
import { NotificationSummary } from '@/features/notifications/NotificationSummary';
import { safeInternalPath } from '@/lib/utils';

const PREVIEW_SIZE = 8;

export function NotificationPopover() {
  const [open, setOpen] = useState(false);
  const navigate = useNavigate();
  const unread = useUnreadCount().data ?? 0;
  const list = useNotifications({ page: 0, size: PREVIEW_SIZE }, open);
  const markRead = useMarkRead();
  const markAll = useMarkAllRead();

  const openNotification = (notification: AppNotification) => {
    if (!notification.read) markRead.mutate(notification.id);
    setOpen(false);
    const link = safeInternalPath(notification.link);
    if (link) void navigate(link);
  };

  const badge = unread > 99 ? '99+' : String(unread);
  let body;
  if (list.isPending) {
    body = (
      <div className="flex flex-col gap-3 p-4" aria-busy="true">
        <Skeleton className="h-10" />
        <Skeleton className="h-10" />
        <Skeleton className="h-10" />
      </div>
    );
  } else if (list.isError) {
    body = <ErrorState className="py-8" message={list.error.message} onRetry={() => void list.refetch()} />;
  } else if (list.data.items.length === 0) {
    body = <EmptyState className="py-10" icon={Bell} title="No notifications yet" description="Updates about your requests will appear here." />;
  } else {
    body = (
      <ul className="divide-y divide-border">
        {list.data.items.map((notification) => (
          <li key={notification.id}>
            <button
              type="button"
              onClick={() => openNotification(notification)}
              className="flex w-full px-4 py-3 text-left transition-colors hover:bg-hover"
            >
              <NotificationSummary notification={notification} compact />
            </button>
          </li>
        ))}
      </ul>
    );
  }

  return (
    <Popover open={open} onOpenChange={setOpen}>
      <PopoverTrigger asChild>
        <IconButton
          aria-label={unread ? `Notifications, ${unread} unread` : 'Notifications'}
          className="relative"
          icon={
            <>
              <Bell aria-hidden="true" />
              {unread > 0 && (
                <span
                  aria-hidden="true"
                  className="absolute -top-0.5 -right-0.5 flex h-4.5 min-w-4.5 items-center justify-center rounded-full bg-accent px-1 text-xs leading-none font-semibold text-accent-fg tabular-nums ring-2 ring-surface"
                >
                  {badge}
                </span>
              )}
            </>
          }
        />
      </PopoverTrigger>
      <PopoverContent aria-label="Notifications" className="flex w-96 max-w-[calc(100vw-1rem)] flex-col overflow-hidden">
        <div className="flex items-center justify-between gap-2 border-b border-border px-4 py-2.5">
          <h2 className="text-base font-semibold text-text">Notifications</h2>
          <Button
            variant="ghost"
            size="sm"
            disabled={unread === 0}
            loading={markAll.isPending}
            onClick={() => markAll.mutate()}
          >
            Mark all as read
          </Button>
        </div>
        <div className="max-h-[min(28rem,65dvh)] overflow-y-auto">{body}</div>
        <Link
          to="/notifications"
          onClick={() => setOpen(false)}
          className="border-t border-border px-4 py-2.5 text-center text-sm font-medium text-accent-text hover:bg-hover"
        >
          View all notifications
        </Link>
      </PopoverContent>
    </Popover>
  );
}
