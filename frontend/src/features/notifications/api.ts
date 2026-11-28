import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { api, type PageResponse } from '@/lib/api';
import { queryKeys, type NotificationListParams } from '@/lib/query';

export interface AppNotification {
  id: number;
  type: string;
  title: string;
  body: string;
  link: string | null;
  read: boolean;
  createdAt: string;
}

const UNREAD_POLL_MS = 60_000;

export function useUnreadCount() {
  return useQuery({
    queryKey: queryKeys.notifications.unreadCount,
    queryFn: () => api.get<{ count: number }>('/api/notifications/unread-count'),
    select: (data) => data.count,
    refetchInterval: UNREAD_POLL_MS,
    refetchOnWindowFocus: 'always',
    staleTime: 0,
  });
}

export function useNotifications(params: NotificationListParams, enabled = true) {
  return useQuery({
    queryKey: queryKeys.notifications.list(params),
    queryFn: () =>
      api.get<PageResponse<AppNotification>>('/api/notifications', {
        page: params.page,
        size: params.size,
        unreadOnly: params.unreadOnly || undefined,
      }),
    enabled,
    placeholderData: (previous) => previous,
  });
}

function useInvalidatingMutation<V>(request: (variables: V) => Promise<void>) {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: request,
    onSettled: () => queryClient.invalidateQueries({ queryKey: queryKeys.notifications.all }),
  });
}

export function useMarkRead() {
  return useInvalidatingMutation((id: number) => api.post(`/api/notifications/${id}/read`));
}

export function useMarkAllRead() {
  return useInvalidatingMutation(() => api.post('/api/notifications/read-all'));
}
