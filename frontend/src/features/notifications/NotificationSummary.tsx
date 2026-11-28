import { formatDateTime, formatRelative } from '@/lib/format';
import { cn } from '@/lib/utils';
import type { AppNotification } from './api';

/** Title, body and time of a notification, with an unread marker that does not rely on colour alone. */
export function NotificationSummary({ notification, compact = false }: { notification: AppNotification; compact?: boolean }) {
  return (
    <span className="flex min-w-0 flex-1 items-start gap-3">
      <span
        aria-hidden="true"
        className={cn('mt-2 size-2 shrink-0 rounded-full', notification.read ? 'bg-transparent' : 'bg-accent')}
      />
      <span className="min-w-0 flex-1">
        <span className={cn('block text-base text-text group-hover:underline', !notification.read && 'font-semibold')}>
          {!notification.read && <span className="sr-only">Unread: </span>}
          {notification.title}
        </span>
        <span className={cn('mt-0.5 block text-sm text-text-muted', compact && 'line-clamp-2')}>{notification.body}</span>
        <time
          dateTime={notification.createdAt}
          title={formatDateTime(notification.createdAt)}
          className="mt-1 block text-xs text-text-subtle"
        >
          {formatRelative(notification.createdAt)}
        </time>
      </span>
    </span>
  );
}
