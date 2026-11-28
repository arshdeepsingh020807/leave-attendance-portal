package com.leavedesk.notification;

import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.leavedesk.common.security.AuthenticatedUser;
import com.leavedesk.common.web.PageQuery;
import com.leavedesk.common.web.PageResponse;
import com.leavedesk.notification.NotificationInbox.Item;

@RestController
@RequestMapping("/api/notifications")
class NotificationController {

    private final NotificationInbox inbox;

    NotificationController(NotificationInbox inbox) {
        this.inbox = inbox;
    }

    @GetMapping
    PageResponse<Item> list(@RequestParam(defaultValue = "false") boolean unreadOnly, PageQuery page,
            @AuthenticationPrincipal AuthenticatedUser user) {
        return inbox.list(user.userId(), unreadOnly, page);
    }

    @GetMapping("/unread-count")
    Map<String, Long> unreadCount(@AuthenticationPrincipal AuthenticatedUser user) {
        return Map.of("count", inbox.unreadCount(user.userId()));
    }

    @PostMapping("/{notificationId}/read")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void markRead(@PathVariable long notificationId, @AuthenticationPrincipal AuthenticatedUser user) {
        inbox.markRead(user.userId(), notificationId);
    }

    @PostMapping("/read-all")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void markAllRead(@AuthenticationPrincipal AuthenticatedUser user) {
        inbox.markAllRead(user.userId());
    }
}
