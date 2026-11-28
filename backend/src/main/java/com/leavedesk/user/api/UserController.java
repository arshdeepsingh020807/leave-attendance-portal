package com.leavedesk.user.api;

import java.time.Instant;
import java.util.Set;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.leavedesk.auth.ResetTokens;
import com.leavedesk.common.security.AuthenticatedUser;
import com.leavedesk.common.web.PageQuery;
import com.leavedesk.common.web.PageResponse;
import com.leavedesk.user.Role;
import com.leavedesk.user.service.UserAdminService;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;

@RestController
@RequestMapping("/api/users")
class UserController {

    private final UserAdminService users;

    UserController(UserAdminService users) {
        this.users = users;
    }

    record RolesRequest(
            @NotNull(message = "Choose the roles to assign.") Set<@NotNull(message = "Choose a valid role.") Role> roles) {
    }

    record StatusRequest(@NotNull(message = "Choose whether the account is active.") Boolean active) {
    }

    record ResetLinkResponse(String resetUrl, Instant expiresAt) {
    }

    @GetMapping
    @PreAuthorize("hasAuthority('USER_MANAGE')")
    PageResponse<UserSummary> list(@RequestParam(required = false) String q, @RequestParam(required = false) Role role,
            @RequestParam(required = false) Boolean active, PageQuery page) {
        return users.list(q, role, active, page);
    }

    @PutMapping("/{userId}/roles")
    @PreAuthorize("hasAuthority('ROLE_ASSIGN')")
    UserSummary assignRoles(@PathVariable long userId, @Valid @RequestBody RolesRequest body) {
        return users.assignRoles(userId, body.roles());
    }

    @PatchMapping("/{userId}/status")
    @PreAuthorize("hasAuthority('USER_MANAGE')")
    UserSummary setStatus(@PathVariable long userId, @Valid @RequestBody StatusRequest body,
            @AuthenticationPrincipal AuthenticatedUser actor) {
        return users.setActive(userId, body.active(), actor.userId());
    }

    @PostMapping("/{userId}/reset-link")
    @PreAuthorize("hasAuthority('USER_MANAGE')")
    ResetLinkResponse resetLink(@PathVariable long userId, @AuthenticationPrincipal AuthenticatedUser actor) {
        ResetTokens.Link link = users.issueResetLink(userId, actor.userId());
        return new ResetLinkResponse(link.url(), link.expiresAt());
    }
}
