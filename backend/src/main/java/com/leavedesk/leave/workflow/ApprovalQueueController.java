package com.leavedesk.leave.workflow;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import com.leavedesk.common.security.AuthenticatedUser;
import com.leavedesk.leave.workflow.ApprovalQueueService.Queue;

@RestController
class ApprovalQueueController {

    private final ApprovalQueueService queue;

    ApprovalQueueController(ApprovalQueueService queue) {
        this.queue = queue;
    }

    @GetMapping("/api/approvals/queue")
    Queue queue(@AuthenticationPrincipal AuthenticatedUser user) {
        return queue.queue(user);
    }
}
