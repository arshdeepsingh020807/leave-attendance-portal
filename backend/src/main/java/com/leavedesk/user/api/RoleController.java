package com.leavedesk.user.api;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** The seeded role → permission matrix (REQ-RBAC-01), for the role assignment screen. */
@RestController
class RoleController {

    private final JdbcClient jdbc;

    RoleController(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    record PermissionView(String code, String description) {
    }

    record RoleView(String code, String name, String description, List<PermissionView> permissions, long userCount) {
    }

    record RolesResponse(List<RoleView> roles, List<PermissionView> permissions) {
    }

    @GetMapping("/api/roles")
    @PreAuthorize("hasAnyAuthority('USER_MANAGE', 'ROLE_ASSIGN')")
    RolesResponse roles() {
        List<PermissionView> permissions = jdbc.sql("SELECT code, description FROM permission ORDER BY code")
                .query((rs, n) -> new PermissionView(rs.getString("code"), rs.getString("description"))).list();
        Map<String, PermissionView> byCode = permissions.stream()
                .collect(Collectors.toMap(PermissionView::code, permission -> permission));
        List<RoleView> roles = jdbc.sql("""
                        SELECT r.code, r.name, r.description,
                               ARRAY(SELECT rp.permission_code FROM role_permission rp
                                     WHERE rp.role_code = r.code ORDER BY rp.permission_code) AS permissions,
                               (SELECT count(*) FROM user_role ur JOIN app_user u ON u.id = ur.user_id
                                WHERE ur.role_code = r.code AND u.active) AS user_count
                        FROM role r ORDER BY r.rank""")
                .query((rs, n) -> new RoleView(rs.getString("code"), rs.getString("name"),
                        rs.getString("description"),
                        Arrays.stream((String[]) rs.getArray("permissions").getArray()).map(byCode::get).toList(),
                        rs.getLong("user_count")))
                .list();
        return new RolesResponse(roles, permissions);
    }
}
