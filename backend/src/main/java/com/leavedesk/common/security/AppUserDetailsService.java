package com.leavedesk.common.security;

import java.util.EnumSet;
import java.util.Set;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;

import com.leavedesk.user.Role;

/** Loads a principal by email (at sign-in) together with its roles and the permissions those roles grant. */
@Service
public class AppUserDetailsService implements UserDetailsService {

    private final JdbcClient jdbc;

    public AppUserDetailsService(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public AuthenticatedUser loadUserByUsername(String email) {
        return jdbc.sql("""
                        SELECT u.id, e.id AS employee_id, u.email, e.first_name || ' ' || e.last_name AS name,
                               u.active, u.password_hash
                        FROM app_user u JOIN employee e ON e.user_id = u.id
                        WHERE u.email = ?""")
                .param(email)
                .query((rs, n) -> {
                    long userId = rs.getLong("id");
                    Set<Role> roles = roles(userId);
                    return new AuthenticatedUser(userId, rs.getLong("employee_id"), rs.getString("email"),
                            rs.getString("name"), roles, permissions(userId), rs.getBoolean("active"),
                            rs.getString("password_hash"));
                })
                .optional()
                .orElseThrow(() -> new UsernameNotFoundException("Unknown user"));
    }

    private Set<Role> roles(long userId) {
        Set<Role> roles = EnumSet.noneOf(Role.class);
        jdbc.sql("SELECT role_code FROM user_role WHERE user_id = ?").param(userId)
                .query(String.class).list().forEach(code -> roles.add(Role.valueOf(code)));
        return roles;
    }

    private Set<Permission> permissions(long userId) {
        Set<Permission> permissions = EnumSet.noneOf(Permission.class);
        jdbc.sql("""
                        SELECT DISTINCT rp.permission_code FROM user_role ur
                        JOIN role_permission rp ON rp.role_code = ur.role_code WHERE ur.user_id = ?""")
                .param(userId).query(String.class).list()
                .forEach(code -> permissions.add(Permission.valueOf(code)));
        return permissions;
    }
}
