package com.leavedesk.common.security;

import java.io.Serial;
import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

import org.springframework.security.core.CredentialsContainer;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;

import com.leavedesk.user.Role;

/**
 * The signed-in principal stored in the session. {@link #getUsername()} is the user id, not the email, so session
 * lookups by principal name keep working after an email change.
 */
public final class AuthenticatedUser implements UserDetails, CredentialsContainer {

    @Serial
    private static final long serialVersionUID = 1L;

    private final long userId;
    private final long employeeId;
    private final String email;
    private final String displayName;
    private final Set<Role> roles;
    private final Set<Permission> permissions;
    private final boolean active;
    private String passwordHash;

    public AuthenticatedUser(long userId, long employeeId, String email, String displayName, Set<Role> roles,
            Set<Permission> permissions, boolean active, String passwordHash) {
        this.userId = userId;
        this.employeeId = employeeId;
        this.email = email;
        this.displayName = displayName;
        this.roles = roles.isEmpty() ? EnumSet.noneOf(Role.class) : EnumSet.copyOf(roles);
        this.permissions = permissions.isEmpty() ? EnumSet.noneOf(Permission.class) : EnumSet.copyOf(permissions);
        this.active = active;
        this.passwordHash = passwordHash;
    }

    public long userId() { return userId; }
    public long employeeId() { return employeeId; }
    public String email() { return email; }
    public String displayName() { return displayName; }
    public Set<Role> roles() { return Set.copyOf(roles); }
    public Set<Permission> permissions() { return Set.copyOf(permissions); }

    public boolean has(Permission permission) {
        return permissions.contains(permission);
    }

    public boolean hasRole(Role role) {
        return roles.contains(role);
    }

    @Override
    public Collection<? extends GrantedAuthority> getAuthorities() {
        List<GrantedAuthority> authorities = new ArrayList<>();
        roles.forEach(role -> authorities.add(new SimpleGrantedAuthority("ROLE_" + role.name())));
        permissions.forEach(permission -> authorities.add(new SimpleGrantedAuthority(permission.name())));
        return authorities;
    }

    @Override
    public String getPassword() {
        return passwordHash;
    }

    @Override
    public String getUsername() {
        return Long.toString(userId);
    }

    @Override
    public boolean isEnabled() {
        return active;
    }

    @Override
    public void eraseCredentials() {
        passwordHash = null;
    }
}
