package com.leavedesk.audit;

import java.time.LocalDate;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.format.annotation.DateTimeFormat.ISO;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.leavedesk.audit.AuditLogQuery.Entry;
import com.leavedesk.common.security.AuthenticatedUser;
import com.leavedesk.common.web.PageQuery;
import com.leavedesk.common.web.PageResponse;

@RestController
class AuditLogController {

    private final AuditLogQuery auditLog;

    AuditLogController(AuditLogQuery auditLog) {
        this.auditLog = auditLog;
    }

    /** Newest first. Dates are calendar days in the organisation's time zone, both inclusive. */
    @GetMapping("/api/audit-logs")
    @PreAuthorize("hasAnyAuthority('AUDIT_VIEW', 'AUDIT_VIEW_ALL')")
    PageResponse<Entry> search(@RequestParam(required = false) AuditCategory category,
            @RequestParam(required = false) Long actorId, @RequestParam(required = false) String entityType,
            @RequestParam(required = false) String entityId,
            @RequestParam(required = false) @DateTimeFormat(iso = ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = ISO.DATE) LocalDate to,
            @RequestParam(required = false) String q, PageQuery page,
            @AuthenticationPrincipal AuthenticatedUser viewer) {
        return auditLog.search(new AuditLogQuery.Filter(category, actorId, entityType, entityId, from, to, q), page,
                viewer);
    }
}
